import { Worker, Job } from "bullmq";
import { spawn } from "node:child_process";
import { mkdir, rm, readdir, copyFile } from "node:fs/promises";
import path from "node:path";
import type { AppEnv } from "../config/env.js";
import {
  BUILD_QUEUE_NAME,
  type BuildJobPayload,
  createRedisConnection,
  logChannelFor,
} from "../queue/buildQueue.js";

const TASK_MAP: Record<BuildJobPayload["buildType"], string> = {
  DEBUG_APK: ":app:assembleDebug",
  RELEASE_APK: ":app:assembleRelease",
  RELEASE_AAB: ":app:bundleRelease",
};

export function startDockerBuildWorker(env: AppEnv) {
  const pub = createRedisConnection(env.REDIS_URL);

  const worker = new Worker<BuildJobPayload>(
    BUILD_QUEUE_NAME,
    async (job: Job<BuildJobPayload>) => {
      const { buildId, uploadZipPath, buildType, artifactDir } = job.data;
      const channel = logChannelFor(buildId);
      const workspaceDir = path.join("/tmp/uds-workspaces", buildId);
      const outputDir = path.join(workspaceDir, "out");
      const containerName = `uds-build-${buildId.replace(/[^a-zA-Z0-9_-]/g, "")}`;

      const emit = async (line: string) => {
        const redacted = line.replace(
          /(storePassword|keyPassword|token|secret)\s*[=:]\s*\S+/gi,
          "$1=***REDACTED***"
        );
        await pub.publish(channel, redacted);
      };

      try {
        await mkdir(workspaceDir, { recursive: true });
        await mkdir(outputDir, { recursive: true });
        await mkdir(artifactDir, { recursive: true });

        await emit(`[worker] Starting isolated container ${containerName} (${env.BUILDER_IMAGE})`);

        const gradleTask = TASK_MAP[buildType];
        const buildCmd = [
          "set -euo pipefail",
          "unzip -q /input/project.zip -d /workspace/src",
          "PROJECT_DIR=$(find /workspace/src -maxdepth 2 -name 'settings.gradle*' -printf '%h\\n' | head -n 1)",
          "if [ -z \"$PROJECT_DIR\" ]; then echo 'ERROR: No settings.gradle(.kts) found in uploaded ZIP'; exit 1; fi",
          "cd \"$PROJECT_DIR\"",
          "if [ -f ./gradlew ]; then chmod +x ./gradlew && ./gradlew " + gradleTask + " --no-daemon --stacktrace; else gradle " + gradleTask + " --no-daemon --stacktrace; fi",
          "find . -path '*/build/outputs/*' \\( -name '*.apk' -o -name '*.aab' \\) -exec cp {} /output/ \\;",
          "echo 'BUILD SUCCESSFUL'",
        ].join(" && ");

        const dockerArgs = [
          "run",
          "--rm",
          "--name", containerName,
          "--cap-drop=ALL",
          "--security-opt=no-new-privileges",
          `--memory=${env.WORKER_MEMORY_LIMIT}`,
          `--cpus=${env.WORKER_CPU_LIMIT}`,
          "--pids-limit=256",
          "-v", `${uploadZipPath}:/input/project.zip:ro`,
          "-v", `${outputDir}:/output:rw`,
          env.BUILDER_IMAGE,
          buildCmd,
        ];

        const exitCode = await new Promise<number>((resolve, reject) => {
          const child = spawn("docker", dockerArgs, { stdio: ["ignore", "pipe", "pipe"] });
          const timer = setTimeout(() => {
            emit(`[worker] Timeout (${env.BUILD_TIMEOUT_SECONDS}s) reached; terminating container.`);
            spawn("docker", ["rm", "-f", containerName]);
            child.kill("SIGKILL");
          }, env.BUILD_TIMEOUT_SECONDS * 1000);

          child.stdout.on("data", (buf: Buffer) => {
            buf.toString("utf8").split(/\r?\n/).filter(Boolean).forEach((l) => { void emit(l); });
          });
          child.stderr.on("data", (buf: Buffer) => {
            buf.toString("utf8").split(/\r?\n/).filter(Boolean).forEach((l) => { void emit(l); });
          });
          child.on("error", (err) => {
            clearTimeout(timer);
            reject(err);
          });
          child.on("close", (code) => {
            clearTimeout(timer);
            resolve(code ?? 1);
          });
        });

        if (exitCode !== 0) {
          await emit(`[worker] Build failed with exit code ${exitCode}`);
          await pub.publish(channel, "__DONE__:FAILED");
          throw new Error(`Container exited with code ${exitCode}`);
        }

        const artifacts = await readdir(outputDir);
        const primary = artifacts.find((f) => f.endsWith(".apk") || f.endsWith(".aab"));
        if (primary) {
          await copyFile(path.join(outputDir, primary), path.join(artifactDir, primary));
          await emit(`[worker] Saved artifact: ${primary}`);
        }
        await pub.publish(channel, "__DONE__:SUCCESS");
        return { artifactName: primary ?? null };
      } finally {
        await rm(workspaceDir, { recursive: true, force: true }).catch(() => {});
        await rm(uploadZipPath, { force: true }).catch(() => {});
      }
    },
    {
      connection: createRedisConnection(env.REDIS_URL),
      concurrency: 2,
    }
  );

  return worker;
}

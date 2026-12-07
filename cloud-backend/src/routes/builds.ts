import type { FastifyInstance } from "fastify";
import { createReadStream, createWriteStream } from "node:fs";
import { mkdir, readdir } from "node:fs/promises";
import path from "node:path";
import { pipeline } from "node:stream/promises";
import crypto from "node:crypto";
import { z } from "zod";
import type { AppEnv } from "../config/env.js";
import {
  createBuildQueue,
  createRedisConnection,
  logChannelFor,
} from "../queue/buildQueue.js";

const buildTypeSchema = z.enum(["DEBUG_APK", "RELEASE_APK", "RELEASE_AAB"]).default("DEBUG_APK");

export async function registerBuildRoutes(app: FastifyInstance, env: AppEnv) {
  const queue = createBuildQueue(env.REDIS_URL);
  const uploadsRoot = path.resolve("/tmp/uds-uploads");
  const artifactsRoot = path.resolve("/tmp/uds-artifacts");
  await mkdir(uploadsRoot, { recursive: true });
  await mkdir(artifactsRoot, { recursive: true });

  app.post("/api/v1/builds", async (request, reply) => {
    const filePart = await request.file();
    if (!filePart) {
      return reply.code(400).send({ error: "Missing multipart field 'project' (ZIP file)." });
    }

    const rawBuildType =
      typeof (filePart.fields?.buildType as { value?: string } | undefined)?.value === "string"
        ? (filePart.fields.buildType as { value: string }).value
        : "DEBUG_APK";
    const buildType = buildTypeSchema.parse(rawBuildType);

    const buildId = crypto.randomUUID();
    const uploadZipPath = path.join(uploadsRoot, `${buildId}.zip`);
    const artifactDir = path.join(artifactsRoot, buildId);

    await pipeline(filePart.file, createWriteStream(uploadZipPath));

    await queue.add(
      "android-build",
      { buildId, uploadZipPath, buildType, artifactDir },
      { jobId: buildId }
    );

    return reply.code(202).send({ buildId, status: "QUEUED" });
  });

  app.get<{ Params: { id: string } }>("/api/v1/builds/:id/logs", async (request, reply) => {
    const { id } = request.params;
    reply.raw.writeHead(200, {
      "Content-Type": "text/event-stream",
      "Cache-Control": "no-cache",
      Connection: "keep-alive",
    });

    const sub = createRedisConnection(env.REDIS_URL);
    const channel = logChannelFor(id);

    await sub.subscribe(channel);
    sub.on("message", (_ch, message) => {
      if (message.startsWith("__DONE__:")) {
        reply.raw.write(`event: done\ndata: ${message}\n\n`);
        void sub.quit();
        reply.raw.end();
      } else {
        reply.raw.write(`data: ${message}\n\n`);
      }
    });

    request.raw.on("close", () => {
      void sub.quit();
    });
  });

  app.post<{ Params: { id: string } }>("/api/v1/builds/:id/cancel", async (request, reply) => {
    const job = await queue.getJob(request.params.id);
    if (job) {
      await job.remove().catch(() => {});
    }
    return reply.send({ buildId: request.params.id, status: "CANCELLED" });
  });

  app.get<{ Params: { id: string } }>("/api/v1/builds/:id/artifact", async (request, reply) => {
    const dir = path.join(artifactsRoot, request.params.id);
    const files = await readdir(dir).catch(() => []);
    const primary = files.find((f) => f.endsWith(".apk") || f.endsWith(".aab"));
    if (!primary) {
      return reply.code(404).send({ error: "Build artifact not found or expired." });
    }
    reply.header("Content-Disposition", `attachment; filename="${primary}"`);
    return reply.send(createReadStream(path.join(dir, primary)));
  });
}

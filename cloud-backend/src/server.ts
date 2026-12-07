import Fastify from "fastify";
import cors from "@fastify/cors";
import multipart from "@fastify/multipart";
import rateLimit from "@fastify/rate-limit";
import { loadEnv } from "./config/env.js";
import { registerBuildRoutes } from "./routes/builds.js";
import { startDockerBuildWorker } from "./worker/dockerBuildWorker.js";

export async function buildServer() {
  const env = loadEnv();
  const app = Fastify({
    logger: {
      level: env.NODE_ENV === "production" ? "info" : "debug",
      redact: ["req.headers.authorization", "req.headers['x-api-key']"],
    },
  });

  await app.register(cors, { origin: false });
  await app.register(rateLimit, {
    max: 60,
    timeWindow: "1 minute",
  });
  await app.register(multipart, {
    limits: {
      fileSize: env.MAX_UPLOAD_MB * 1024 * 1024,
      files: 1,
    },
  });

  app.get("/health", async () => {
    return {
      status: "ok",
      service: "ultimate-dev-studio-cloud-backend",
      phase: 4,
      builderImage: env.BUILDER_IMAGE,
      maxUploadMb: env.MAX_UPLOAD_MB,
      buildTimeoutSeconds: env.BUILD_TIMEOUT_SECONDS,
    };
  });

  await registerBuildRoutes(app, env);

  return { app, env };
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const { app, env } = await buildServer();
  startDockerBuildWorker(env);
  try {
    await app.listen({ port: env.PORT, host: env.HOST });
  } catch (error) {
    app.log.error(error);
    process.exit(1);
  }
}

import { z } from "zod";

const envSchema = z.object({
  NODE_ENV: z.enum(["development", "test", "production"]).default("development"),
  PORT: z.coerce.number().int().positive().default(8080),
  HOST: z.string().default("0.0.0.0"),
  API_JWT_SECRET: z.string().min(32, "API_JWT_SECRET must be at least 32 characters"),
  REDIS_URL: z.string().url().default("redis://localhost:6379"),
  S3_ENDPOINT: z.string().url().default("http://localhost:9000"),
  S3_REGION: z.string().default("us-east-1"),
  S3_BUCKET: z.string().min(1).default("uds-build-artifacts"),
  S3_ACCESS_KEY: z.string().min(1),
  S3_SECRET_KEY: z.string().min(1),
  ARTIFACT_RETENTION_HOURS: z.coerce.number().int().positive().default(24),
  BUILDER_IMAGE: z.string().default("uds-android-builder:1.0.0"),
  MAX_UPLOAD_MB: z.coerce.number().int().positive().default(100),
  MAX_UNZIPPED_MB: z.coerce.number().int().positive().default(400),
  BUILD_TIMEOUT_SECONDS: z.coerce.number().int().positive().default(900),
  WORKER_MEMORY_LIMIT: z.string().default("4g"),
  WORKER_CPU_LIMIT: z.coerce.number().positive().default(2),
});

export type AppEnv = z.infer<typeof envSchema>;

export function loadEnv(raw: NodeJS.ProcessEnv = process.env): AppEnv {
  return envSchema.parse(raw);
}

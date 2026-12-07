import { Queue } from "bullmq";
import { Redis } from "ioredis";

export interface BuildJobPayload {
  buildId: string;
  uploadZipPath: string;
  buildType: "DEBUG_APK" | "RELEASE_APK" | "RELEASE_AAB";
  artifactDir: string;
}

export const BUILD_QUEUE_NAME = "android-cloud-builds";

export function logChannelFor(buildId: string): string {
  return `uds:build:logs:${buildId}`;
}

export function createRedisConnection(redisUrl: string): Redis {
  return new Redis(redisUrl, { maxRetriesPerRequest: null });
}

export function createBuildQueue(redisUrl: string): Queue<BuildJobPayload> {
  return new Queue<BuildJobPayload>(BUILD_QUEUE_NAME, {
    connection: createRedisConnection(redisUrl),
    defaultJobOptions: {
      attempts: 1,
      removeOnComplete: { age: 3600 * 24, count: 200 },
      removeOnFail: { age: 3600 * 24, count: 200 },
    },
  });
}

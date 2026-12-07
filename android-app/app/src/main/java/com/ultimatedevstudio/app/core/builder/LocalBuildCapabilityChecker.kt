package com.ultimatedevstudio.app.core.builder

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Honestly checks whether this Android smartphone can run a local Gradle/JDK 17 build
 * and returns exact hardware or toolchain blockers when Cloud Build is required.
 */
@Singleton
class LocalBuildCapabilityChecker @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun evaluate(customJdkPath: String? = null, customSdkPath: String? = null): LocalCapabilityReport {
        val isArm64 = Build.SUPPORTED_64_BIT_ABIS.any { it.contains("arm64", ignoreCase = true) }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)

        val stat = StatFs(context.filesDir.absolutePath)
        val freeStorageMb = stat.availableBytes / (1024L * 1024L)

        val jdkDir = customJdkPath?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(context.filesDir, "toolchains/jdk17")
        val sdkDir = customSdkPath?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(context.filesDir, "toolchains/android-sdk")

        val hasJdk = File(jdkDir, "bin/java").let { it.exists() && it.canExecute() }
        val hasSdk = File(sdkDir, "platforms").exists() && File(sdkDir, "build-tools").exists()

        val blockers = mutableListOf<String>()
        if (!isArm64) blockers += "Device is not 64-bit ARM64 (required by JDK 17 / Gradle daemon)."
        if (totalRamMb in 1..4095) blockers += "Device has ${totalRamMb} MB RAM; >= 6 GB recommended for local Gradle builds."
        if (freeStorageMb < 2500) blockers += "Low storage (${freeStorageMb} MB free); >= 2.5 GB required for Gradle caches."
        if (!hasJdk) blockers += "Local ARM64 JDK 17 toolchain is not installed in ${jdkDir.absolutePath}."
        if (!hasSdk) blockers += "Local Android SDK (platforms + build-tools) is not installed in ${sdkDir.absolutePath}."

        return LocalCapabilityReport(
            isArm64 = isArm64,
            totalRamMb = totalRamMb,
            freeStorageMb = freeStorageMb,
            hasLocalJdk = hasJdk,
            hasLocalAndroidSdk = hasSdk,
            blockers = blockers
        )
    }
}

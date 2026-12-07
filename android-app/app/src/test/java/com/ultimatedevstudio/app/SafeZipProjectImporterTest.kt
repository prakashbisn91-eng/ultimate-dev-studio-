package com.ultimatedevstudio.app

import com.ultimatedevstudio.app.core.importer.DetectedProjectType
import com.ultimatedevstudio.app.core.importer.SafeZipProjectImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SafeZipProjectImporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val importer = SafeZipProjectImporter()

    private fun buildZip(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (path, content) ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun `valid Android Kotlin DSL zip is detected and buildable`() {
        val zipBytes = buildZip(
            mapOf(
                "MyApp/settings.gradle.kts" to "rootProject.name = \"MyApp\"\ninclude(\":app\")",
                "MyApp/build.gradle.kts" to "plugins {}",
                "MyApp/gradle.properties" to "android.useAndroidX=true",
                "MyApp/app/build.gradle.kts" to "android { applicationId = \"com.demo.myapp\" }",
                "MyApp/app/src/main/AndroidManifest.xml" to "<manifest/>",
                "MyApp/app/src/main/java/com/demo/myapp/MainActivity.kt" to "class MainActivity"
            )
        )

        val dest = tempFolder.newFolder("valid_extract")
        val report = importer.extractAndInspect(ByteArrayInputStream(zipBytes), dest, "MyApp")

        assertEquals(DetectedProjectType.ANDROID_GRADLE_KOTLIN_DSL, report.detectedType)
        assertEquals("com.demo.myapp", report.applicationId)
        assertTrue(report.isBuildableAndroidProject)
        assertEquals(1, report.kotlinFileCount)
        assertTrue(report.missingItems.isEmpty())
    }

    @Test(expected = SecurityException::class)
    fun `zip slip traversal entry is blocked`() {
        val evilZip = buildZip(mapOf("../../outside.txt" to "pwned"))
        val dest = tempFolder.newFolder("evil_extract")
        importer.extractAndInspect(ByteArrayInputStream(evilZip), dest, "Evil")
    }

    @Test
    fun `compiled apk archive is rejected as non-source`() {
        val fakeApkZip = buildZip(
            mapOf(
                "classes.dex" to "dex",
                "resources.arsc" to "arsc",
                "AndroidManifest.xml" to "binary-xml"
            )
        )
        val dest = tempFolder.newFolder("apk_extract")
        val report = importer.extractAndInspect(ByteArrayInputStream(fakeApkZip), dest, "SomeApk")

        assertEquals(DetectedProjectType.APK_BINARY_NOT_SOURCE, report.detectedType)
        assertFalse(report.isBuildableAndroidProject)
    }
}

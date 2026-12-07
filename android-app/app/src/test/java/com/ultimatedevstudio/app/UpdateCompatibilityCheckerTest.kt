package com.ultimatedevstudio.app

import com.ultimatedevstudio.app.core.updater.AppReleaseMetadata
import com.ultimatedevstudio.app.core.updater.UpdateCompatibilityChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UpdateCompatibilityCheckerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val checker = UpdateCompatibilityChecker()

    @Test
    fun `detects versionCode regression and applicationId mismatch as blockers`() {
        val root = tempFolder.newFolder("update_proj")
        File(root, "app/build.gradle.kts").apply {
            parentFile?.mkdirs()
            writeText(
                """
                android {
                    defaultConfig {
                        applicationId = "com.example.newid"
                        versionCode = 2
                        versionName = "1.1.0"
                    }
                }
                """.trimIndent()
            )
        }
        val prev = AppReleaseMetadata("com.example.oldid", versionCode = 3, versionName = "1.2.0", permissions = emptySet())
        val report = checker.checkCompatibility(root, prev)

        assertFalse(report.isCompatible)
        assertTrue(report.issues.any { it.title.contains("Application ID") && it.severity == "BLOCKER" })
        assertTrue(report.issues.any { it.title.contains("Version Code") && it.severity == "BLOCKER" })
    }

    @Test
    fun `passes compatibility check when applicationId matches and versionCode increases`() {
        val root = tempFolder.newFolder("update_ok")
        File(root, "app/build.gradle.kts").apply {
            parentFile?.mkdirs()
            writeText(
                """
                android {
                    defaultConfig {
                        applicationId = "com.example.app"
                        versionCode = 5
                        versionName = "2.0.0"
                    }
                }
                """.trimIndent()
            )
        }
        val prev = AppReleaseMetadata("com.example.app", versionCode = 4, versionName = "1.9.0", permissions = emptySet())
        val report = checker.checkCompatibility(root, prev)
        assertTrue(report.isCompatible)
    }
}

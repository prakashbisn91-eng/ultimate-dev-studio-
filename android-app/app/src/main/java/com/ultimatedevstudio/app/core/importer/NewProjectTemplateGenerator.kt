package com.ultimatedevstudio.app.core.importer

import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Generates a real, minimal, valid Jetpack Compose Android Studio project on disk.
 */
@Singleton
class NewProjectTemplateGenerator @Inject constructor() {

    fun generateComposeAndroidProject(
        targetDir: File,
        appName: String,
        applicationId: String
    ): File {
        val packagePath = applicationId.replace('.', '/')
        targetDir.mkdirs()

        File(targetDir, "settings.gradle.kts").writeText(
            """
            pluginManagement {
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "${appName.replace("\"", "")}"
            include(":app")
            """.trimIndent()
        )

        File(targetDir, "gradle.properties").writeText(
            """
            org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
            android.useAndroidX=true
            kotlin.code.style=official
            android.nonTransitiveRClass=true
            """.trimIndent()
        )

        File(targetDir, "build.gradle.kts").writeText(
            """
            plugins {
                id("com.android.application") version "9.5.0" apply false
                id("org.jetbrains.kotlin.android") version "2.4.10" apply false
                id("org.jetbrains.kotlin.plugin.compose") version "2.4.10" apply false
            }
            """.trimIndent()
        )

        val appDir = File(targetDir, "app").apply { mkdirs() }
        File(appDir, "build.gradle.kts").writeText(
            """
            plugins {
                id("com.android.application")
                id("org.jetbrains.kotlin.android")
                id("org.jetbrains.kotlin.plugin.compose")
            }

            android {
                namespace = "$applicationId"
                compileSdk = 36

                defaultConfig {
                    applicationId = "$applicationId"
                    minSdk = 26
                    targetSdk = 36
                    versionCode = 1
                    versionName = "1.0.0"
                }

                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                kotlinOptions { jvmTarget = "17" }
                buildFeatures { compose = true }
            }

            dependencies {
                implementation(platform("androidx.compose:compose-bom:2026.11.01"))
                implementation("androidx.activity:activity-compose:1.11.0")
                implementation("androidx.compose.ui:ui")
                implementation("androidx.compose.material3:material3")
            }
            """.trimIndent()
        )

        val mainDir = File(appDir, "src/main").apply { mkdirs() }
        File(mainDir, "AndroidManifest.xml").writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application
                    android:label="$appName"
                    android:supportsRtl="true">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
            """.trimIndent()
        )

        val srcDir = File(mainDir, "java/$packagePath").apply { mkdirs() }
        File(srcDir, "MainActivity.kt").writeText(
            """
            package $applicationId

            import android.os.Bundle
            import androidx.activity.ComponentActivity
            import androidx.activity.compose.setContent
            import androidx.compose.foundation.layout.Box
            import androidx.compose.foundation.layout.fillMaxSize
            import androidx.compose.material3.MaterialTheme
            import androidx.compose.material3.Surface
            import androidx.compose.material3.Text
            import androidx.compose.ui.Alignment
            import androidx.compose.ui.Modifier

            class MainActivity : ComponentActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    setContent {
                        MaterialTheme {
                            Surface(modifier = Modifier.fillMaxSize()) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(text = "Hello from $appName!")
                                }
                            }
                        }
                    }
                }
            }
            """.trimIndent()
        )

        return targetDir
    }
}

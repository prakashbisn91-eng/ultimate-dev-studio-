package com.ultimatedevstudio.app

import com.ultimatedevstudio.app.core.builder.BuildErrorParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildErrorParserTest {

    private val parser = BuildErrorParser()

    @Test
    fun `parses Kotlin and Gradle errors into structured diagnostics`() {
        val logs = listOf(
            "e: file:///workspace/app/src/main/java/com/demo/MainActivity.kt:24:15 Unresolved reference: MyWidget",
            "Could not resolve com.example:missing-lib:9.9.9"
        )
        val errors = parser.parseLogs(logs)
        assertEquals(2, errors.size)
        assertEquals("MainActivity.kt", errors[0].fileName)
        assertEquals(24, errors[0].lineNumber)
        assertTrue(errors[0].likelyCause.contains("Missing import"))
        assertEquals("build.gradle.kts", errors[1].fileName)
    }
}

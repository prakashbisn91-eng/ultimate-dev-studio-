package com.ultimatedevstudio.app

import com.ultimatedevstudio.app.core.designer.ComponentType
import com.ultimatedevstudio.app.core.designer.ComposeAndXmlCodeGenerator
import com.ultimatedevstudio.app.core.designer.OutputFormat
import com.ultimatedevstudio.app.core.designer.UiComponentNode
import com.ultimatedevstudio.app.core.designer.UiScreenDesign
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ComposeAndXmlCodeGeneratorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val generator = ComposeAndXmlCodeGenerator()

    @Test
    fun `generates valid Compose screen and syncs to project source tree`() {
        val design = UiScreenDesign(
            screenName = "LoginScreen",
            components = listOf(
                UiComponentNode("n1", ComponentType.TEXT, "Welcome Back"),
                UiComponentNode("n2", ComponentType.BUTTON, "Sign In", backgroundColorHex = "#2563EB")
            )
        )
        val projectRoot = tempFolder.newFolder("sample_project")
        val result = generator.syncToProject(projectRoot, "com.demo.app", design, OutputFormat.COMPOSE_KOTLIN)

        val generatedFile = File(result.generatedFilePath)
        assertTrue(generatedFile.exists())
        assertTrue(result.generatedCode.contains("package com.demo.app"))
        assertTrue(result.generatedCode.contains("fun LoginScreen()"))
        assertTrue(result.generatedCode.contains("Welcome Back"))
        assertTrue(result.generatedCode.contains("Sign In"))
        assertTrue(File(projectRoot, ".uds-design.json").exists())
    }

    @Test
    fun `generates valid Android XML layout`() {
        val design = UiScreenDesign(
            screenName = "Home",
            components = listOf(
                UiComponentNode("b1", ComponentType.BUTTON, "Launch")
            )
        )
        val xml = generator.generateAndroidXml(design)
        assertTrue(xml.contains("<LinearLayout"))
        assertTrue(xml.contains("<Button"))
        assertTrue(xml.contains("android:text=\"Launch\""))
    }
}

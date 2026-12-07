package com.ultimatedevstudio.app.core.designer

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class SyncDesignResult(
    val generatedFilePath: String,
    val generatedCode: String
)

/**
 * Generates valid Jetpack Compose Kotlin or Android XML source code from a UiScreenDesign
 * and synchronizes it directly into the project's source tree.
 */
@Singleton
class ComposeAndXmlCodeGenerator @Inject constructor() {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun generateComposeKotlin(packageName: String, design: UiScreenDesign): String {
        val safeScreen = sanitizeIdentifier(design.screenName, "DesignedScreen")
        val bgColor = hexToComposeColor(design.backgroundHex)
        val body = buildString {
            design.components.forEach { node ->
                val widthMod = if (node.fillMaxWidth) ".fillMaxWidth()" else ""
                val pad = node.paddingDp.coerceIn(0, 64)
                val escapedText = escapeKotlinString(node.text)
                val fg = hexToComposeColor(node.textColorHex)
                val bg = hexToComposeColor(node.backgroundColorHex)
                when (node.type) {
                    ComponentType.TEXT -> {
                        appendLine("        Text(")
                        appendLine("            text = \"$escapedText\",")
                        appendLine("            color = $fg,")
                        appendLine("            fontSize = ${node.fontSizeSp}.sp,")
                        appendLine("            modifier = Modifier$widthMod.padding(${pad}.dp)")
                        appendLine("        )")
                    }
                    ComponentType.BUTTON -> {
                        appendLine("        Button(")
                        appendLine("            onClick = { /* Handle click */ },")
                        appendLine("            colors = ButtonDefaults.buttonColors(containerColor = $bg),")
                        appendLine("            modifier = Modifier$widthMod.padding(${pad}.dp)")
                        appendLine("        ) {")
                        appendLine("            Text(\"$escapedText\", color = $fg, fontSize = ${node.fontSizeSp}.sp)")
                        appendLine("        }")
                    }
                    ComponentType.TEXT_FIELD -> {
                        val stateVar = "field_${sanitizeIdentifier(node.id, "input")}"
                        appendLine("        var $stateVar by remember { mutableStateOf(\"\") }")
                        appendLine("        OutlinedTextField(")
                        appendLine("            value = $stateVar,")
                        appendLine("            onValueChange = { $stateVar = it },")
                        appendLine("            label = { Text(\"$escapedText\") },")
                        appendLine("            modifier = Modifier$widthMod.padding(${pad}.dp)")
                        appendLine("        )")
                    }
                    ComponentType.CARD -> {
                        appendLine("        Card(")
                        appendLine("            colors = CardDefaults.cardColors(containerColor = $bg),")
                        appendLine("            modifier = Modifier$widthMod.padding(${pad}.dp)")
                        appendLine("        ) {")
                        appendLine("            Text(")
                        appendLine("                text = \"$escapedText\",")
                        appendLine("                color = $fg,")
                        appendLine("                fontSize = ${node.fontSizeSp}.sp,")
                        appendLine("                modifier = Modifier.padding(16.dp)")
                        appendLine("            )")
                        appendLine("        }")
                    }
                    ComponentType.IMAGE -> {
                        appendLine("        Box(")
                        appendLine("            modifier = Modifier$widthMod.height(140.dp).padding(${pad}.dp).background($bg),")
                        appendLine("            contentAlignment = Alignment.Center")
                        appendLine("        ) {")
                        appendLine("            Text(\"Image: $escapedText\", color = $fg)")
                        appendLine("        }")
                    }
                    ComponentType.ICON -> {
                        appendLine("        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier$widthMod.padding(${pad}.dp)) {")
                        appendLine("            Icon(Icons.Default.Star, contentDescription = \"$escapedText\", tint = $fg)")
                        appendLine("            Spacer(modifier = Modifier.width(8.dp))")
                        appendLine("            Text(\"$escapedText\", color = $fg, fontSize = ${node.fontSizeSp}.sp)")
                        appendLine("        }")
                    }
                    ComponentType.LIST -> {
                        appendLine("        Column(modifier = Modifier$widthMod.padding(${pad}.dp)) {")
                        appendLine("            listOf(\"Item 1\", \"Item 2\", \"Item 3\").forEach { item ->")
                        appendLine("                Text(\"$escapedText • \$item\", color = $fg, modifier = Modifier.padding(vertical = 4.dp))")
                        appendLine("            }")
                        appendLine("        }")
                    }
                    ComponentType.NAV_BAR -> {
                        appendLine("        NavigationBar(containerColor = $bg) {")
                        appendLine("            NavigationBarItem(selected = true, onClick = {}, icon = { Icon(Icons.Default.Home, null) }, label = { Text(\"$escapedText\") })")
                        appendLine("            NavigationBarItem(selected = false, onClick = {}, icon = { Icon(Icons.Default.Settings, null) }, label = { Text(\"Settings\") })")
                        appendLine("        }")
                    }
                }
            }
        }

        return buildString {
            appendLine("package $packageName")
            appendLine()
            appendLine("import androidx.compose.foundation.background")
            appendLine("import androidx.compose.foundation.layout.*")
            appendLine("import androidx.compose.foundation.rememberScrollState")
            appendLine("import androidx.compose.foundation.verticalScroll")
            appendLine("import androidx.compose.material.icons.Icons")
            appendLine("import androidx.compose.material.icons.filled.Home")
            appendLine("import androidx.compose.material.icons.filled.Settings")
            appendLine("import androidx.compose.material.icons.filled.Star")
            appendLine("import androidx.compose.material3.*")
            appendLine("import androidx.compose.runtime.*")
            appendLine("import androidx.compose.ui.Alignment")
            appendLine("import androidx.compose.ui.Modifier")
            appendLine("import androidx.compose.ui.graphics.Color")
            appendLine("import androidx.compose.ui.unit.dp")
            appendLine("import androidx.compose.ui.unit.sp")
            appendLine()
            appendLine("@Composable")
            appendLine("fun $safeScreen() {")
            appendLine("    Column(")
            appendLine("        modifier = Modifier")
            appendLine("            .fillMaxSize()")
            appendLine("            .background($bgColor)")
            appendLine("            .verticalScroll(rememberScrollState())")
            appendLine("            .padding(16.dp)")
            appendLine("    ) {")
            append(body)
            appendLine("    }")
            appendLine("}")
        }
    }

    fun generateAndroidXml(design: UiScreenDesign): String {
        val bg = sanitizeHex(design.backgroundHex)
        val inner = buildString {
            design.components.forEach { node ->
                val widthAttr = if (node.fillMaxWidth) "match_parent" else "wrap_content"
                val pad = "${node.paddingDp.coerceIn(0, 64)}dp"
                val text = escapeXml(node.text)
                val fg = sanitizeHex(node.textColorHex)
                val itemBg = sanitizeHex(node.backgroundColorHex)
                when (node.type) {
                    ComponentType.TEXT, ComponentType.ICON, ComponentType.LIST -> {
                        appendLine("    <TextView")
                        appendLine("        android:layout_width=\"$widthAttr\"")
                        appendLine("        android:layout_height=\"wrap_content\"")
                        appendLine("        android:text=\"$text\"")
                        appendLine("        android:textColor=\"$fg\"")
                        appendLine("        android:textSize=\"${node.fontSizeSp}sp\"")
                        appendLine("        android:padding=\"$pad\" />")
                    }
                    ComponentType.BUTTON -> {
                        appendLine("    <Button")
                        appendLine("        android:layout_width=\"$widthAttr\"")
                        appendLine("        android:layout_height=\"wrap_content\"")
                        appendLine("        android:text=\"$text\"")
                        appendLine("        android:textColor=\"$fg\"")
                        appendLine("        android:backgroundTint=\"$itemBg\"")
                        appendLine("        android:padding=\"$pad\" />")
                    }
                    ComponentType.TEXT_FIELD -> {
                        appendLine("    <EditText")
                        appendLine("        android:layout_width=\"$widthAttr\"")
                        appendLine("        android:layout_height=\"wrap_content\"")
                        appendLine("        android:hint=\"$text\"")
                        appendLine("        android:textColor=\"$fg\"")
                        appendLine("        android:padding=\"$pad\" />")
                    }
                    ComponentType.CARD -> {
                        appendLine("    <LinearLayout")
                        appendLine("        android:layout_width=\"$widthAttr\"")
                        appendLine("        android:layout_height=\"wrap_content\"")
                        appendLine("        android:background=\"$itemBg\"")
                        appendLine("        android:padding=\"$pad\">")
                        appendLine("        <TextView")
                        appendLine("            android:layout_width=\"wrap_content\"")
                        appendLine("            android:layout_height=\"wrap_content\"")
                        appendLine("            android:text=\"$text\"")
                        appendLine("            android:textColor=\"$fg\" />")
                        appendLine("    </LinearLayout>")
                    }
                    ComponentType.IMAGE -> {
                        appendLine("    <ImageView")
                        appendLine("        android:layout_width=\"$widthAttr\"")
                        appendLine("        android:layout_height=\"140dp\"")
                        appendLine("        android:background=\"$itemBg\"")
                        appendLine("        android:contentDescription=\"$text\" />")
                    }
                    ComponentType.NAV_BAR -> {
                        appendLine("    <LinearLayout")
                        appendLine("        android:layout_width=\"match_parent\"")
                        appendLine("        android:layout_height=\"56dp\"")
                        appendLine("        android:background=\"$itemBg\"")
                        appendLine("        android:gravity=\"center\">")
                        appendLine("        <TextView")
                        appendLine("            android:layout_width=\"wrap_content\"")
                        appendLine("            android:layout_height=\"wrap_content\"")
                        appendLine("            android:text=\"$text\"")
                        appendLine("            android:textColor=\"$fg\" />")
                        appendLine("    </LinearLayout>")
                    }
                }
            }
        }

        return buildString {
            appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
            appendLine("""<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"""")
            appendLine("""    android:layout_width="match_parent"""")
            appendLine("""    android:layout_height="match_parent"""")
            appendLine("""    android:orientation="vertical"""")
            appendLine("""    android:background="$bg"""")
            appendLine("""    android:padding="16dp">""")
            append(inner)
            appendLine("</LinearLayout>")
        }
    }

    fun syncToProject(
        projectRoot: File,
        packageName: String,
        design: UiScreenDesign,
        format: OutputFormat
    ): SyncDesignResult {
        val stateFile = File(projectRoot, ".uds-design.json")
        stateFile.writeText(json.encodeToString(design), Charsets.UTF_8)

        return when (format) {
            OutputFormat.COMPOSE_KOTLIN -> {
                val safeName = sanitizeIdentifier(design.screenName, "DesignedScreen")
                val pkgPath = packageName.replace('.', '/')
                val outFile = File(projectRoot, "app/src/main/java/$pkgPath/$safeName.kt")
                outFile.parentFile?.mkdirs()
                val code = generateComposeKotlin(packageName, design)
                outFile.writeText(code, Charsets.UTF_8)
                SyncDesignResult(outFile.absolutePath, code)
            }
            OutputFormat.XML_LAYOUT -> {
                val xmlName = sanitizeIdentifier(design.screenName, "designed_screen").lowercase()
                val outFile = File(projectRoot, "app/src/main/res/layout/layout_$xmlName.xml")
                outFile.parentFile?.mkdirs()
                val code = generateAndroidXml(design)
                outFile.writeText(code, Charsets.UTF_8)
                SyncDesignResult(outFile.absolutePath, code)
            }
        }
    }

    fun loadSavedDesign(projectRoot: File): UiScreenDesign {
        val stateFile = File(projectRoot, ".uds-design.json")
        if (!stateFile.exists()) return UiScreenDesign()
        return runCatching { json.decodeFromString<UiScreenDesign>(stateFile.readText()) }
            .getOrDefault(UiScreenDesign())
    }

    private fun sanitizeIdentifier(raw: String, fallback: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9_]"), "")
        return if (cleaned.isEmpty() || cleaned.first().isDigit()) fallback else cleaned
    }

    private fun sanitizeHex(raw: String): String {
        val clean = raw.trim().removePrefix("#")
        return if (clean.matches(Regex("^[0-9A-Fa-f]{6}$"))) "#$clean" else "#1E293B"
    }

    private fun hexToComposeColor(raw: String): String {
        val clean = sanitizeHex(raw).removePrefix("#")
        return "Color(0xFF$clean)"
    }

    private fun escapeKotlinString(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")

    private fun escapeXml(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

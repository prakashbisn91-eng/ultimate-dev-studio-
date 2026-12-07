package com.ultimatedevstudio.app.ui.editor

import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import io.github.rosemoe.sora.widget.schemes.SchemeDarcula

class SoraEditorController {
    internal var editor: CodeEditor? = null

    fun undo() {
        editor?.undo()
    }

    fun redo() {
        editor?.redo()
    }

    fun goToLine(oneBasedLine: Int) {
        val target = editor ?: return
        val maxLine = (target.lineCount - 1).coerceAtLeast(0)
        val zeroBased = (oneBasedLine - 1).coerceIn(0, maxLine)
        target.jumpToLine(zeroBased)
    }

    fun replaceAll(find: String, replacement: String): Int {
        val target = editor ?: return 0
        if (find.isEmpty() || !target.isEditable) return 0
        val current = target.text.toString()
        val count = current.split(find).size - 1
        if (count > 0) {
            target.setText(current.replace(find, replacement))
        }
        return count
    }
}

@Composable
fun SoraEditorHost(
    filePath: String,
    text: String,
    fontSizeSp: Float,
    darkTheme: Boolean,
    wordWrap: Boolean,
    readOnly: Boolean,
    controller: SoraEditorController,
    onTextChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val editor = remember {
        CodeEditor(context).apply {
            typefaceText = Typeface.MONOSPACE
            isLineNumberEnabled = true
            setPinLineNumber(true)
            isAutoIndentEnabled = true
            isSymbolCompletionEnabled = true
            props.symbolPairAutoCompletion = true
        }
    }

    DisposableEffect(editor) {
        controller.editor = editor
        val subscription = editor.subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
            onTextChanged(editor.text.toString())
        }
        onDispose {
            subscription.unsubscribe()
            controller.editor = null
            editor.release()
        }
    }

    LaunchedEffect(filePath) {
        if (editor.text.toString() != text) {
            editor.setText(text)
        }
    }

    LaunchedEffect(fontSizeSp, darkTheme, wordWrap, readOnly) {
        editor.setTextSize(fontSizeSp)
        editor.isWordwrap = wordWrap
        editor.isEditable = !readOnly
        editor.colorScheme = if (darkTheme) SchemeDarcula() else EditorColorScheme()
    }

    AndroidView(
        factory = { editor },
        modifier = modifier
    )
}

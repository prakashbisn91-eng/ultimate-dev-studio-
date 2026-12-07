package com.ultimatedevstudio.app

import com.ultimatedevstudio.app.core.ai.DiffLineType
import com.ultimatedevstudio.app.core.ai.ProposedFileChange
import com.ultimatedevstudio.app.core.ai.SafeCodePatchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SafeCodePatchEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine = SafeCodePatchEngine()

    @Test
    fun `applies change with backup checkpoint and rolls back cleanly`() {
        val projectRoot = tempFolder.newFolder("proj")
        val checkpointsDir = tempFolder.newFolder("checkpoints")
        val target = File(projectRoot, "app/Main.kt").apply {
            parentFile?.mkdirs()
            writeText("val version = 1\n")
        }

        val change = ProposedFileChange(
            relativePath = "app/Main.kt",
            purpose = "Bump version to 2",
            proposedContent = "val version = 2\n"
        )

        val review = engine.buildReview(projectRoot, change)
        assertTrue(review.diffLines.any { it.type == DiffLineType.REMOVED })
        assertTrue(review.diffLines.any { it.type == DiffLineType.ADDED })

        val checkpoint = engine.applyWithCheckpoint(projectRoot, checkpointsDir, change)
        assertEquals("val version = 2\n", target.readText())

        val rollback = engine.rollbackCheckpoint(projectRoot, checkpointsDir, checkpoint.checkpointId)
        assertTrue(rollback.isSuccess)
        assertEquals("val version = 1\n", target.readText())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `blocks path traversal in proposed AI edit`() {
        val projectRoot = tempFolder.newFolder("proj_sec")
        engine.buildReview(
            projectRoot,
            ProposedFileChange("../escape.kt", "bad", "oops")
        )
    }
}

package com.glassous.betterhrbust.feature.dashboard

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.ArrayDeque
import kotlin.coroutines.CoroutineContext

class CoverDraftOwnershipTest {
    private class QueuedDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { queue.addLast(block) }
        fun runAll() {
            while (queue.isNotEmpty()) queue.removeFirst().run()
        }
    }

    private fun temporaryFiles(block: (File, File) -> Unit) {
        val directory = Files.createTempDirectory("cover-draft-test").toFile()
        try {
            val previous = File(directory, "cover-pick-old.gif").apply { writeText("old draft") }
            val replacement = File(directory, "cover-pick-new.gif").apply { writeText("new draft") }
            block(previous, replacement)
        } finally { directory.deleteRecursively() }
    }

    @Test fun failedReselectionKeepsOldDraftAvailableForSave() = temporaryFiles { old, _ ->
        runBlocking {
            var displayed: File? = old
            val failure = runCatching {
                replaceCoverDraft(old, load = { throw IllegalStateException("bad media") },
                    discard = { it?.delete() }, publish = { displayed = it })
            }
            assertTrue(failure.isFailure)
            assertEquals(old, displayed)
            assertEquals("old draft", old.readText())
        }
    }

    @Test fun replacementPublishedBeforePreviousDraftIsDiscarded() = temporaryFiles { old, replacement ->
        runBlocking {
            var displayed: File? = old
            replaceCoverDraft(old, load = { replacement },
                discard = { it?.delete() }, publish = {
                    assertTrue(old.isFile)
                    displayed = it
                })
            assertEquals(replacement, displayed)
            assertFalse(old.exists())
            assertTrue(replacement.isFile)
        }
    }

    @Test fun failedPublishDiscardsNewTemporaryFileAndKeepsOld() = temporaryFiles { old, replacement ->
        runBlocking {
            val failure = runCatching {
                replaceCoverDraft(old, load = { replacement }, discard = { it?.delete() },
                    publish = { throw IllegalStateException("editor disposed") })
            }
            assertTrue(failure.isFailure)
            assertTrue(old.isFile)
            assertFalse(replacement.exists())
        }
    }

    @Test fun replacedScreenRejectsLateDraftWithoutRestoringOldMedia() = temporaryFiles { old, replacement ->
        runBlocking {
            var active = true
            var displayed: File? = old
            replaceCoverDraft(old, load = {
                // Navigating away clears the previous editor while decoding is in progress.
                old.delete()
                displayed = null
                active = false
                replacement
            }, discard = { it?.delete() }, canPublish = { active }, publish = { displayed = it })
            assertNull(displayed)
            assertFalse(old.exists())
            assertFalse(replacement.exists())
        }
    }

    @Test fun cancelledIoToUiHandoffDeletesUndeliveredTemporaryFile() = temporaryFiles { old, replacement ->
        val ui = QueuedDispatcher()
        val io = QueuedDispatcher()
        val scope = CoroutineScope(Job() + ui)
        var received = false
        val job = scope.launch {
            loadOwnedCover(io, discard = { it.delete() }, load = { replacement })
            received = true
        }
        ui.runAll()
        io.runAll() // File is ready, but the caller's continuation has not run.
        job.cancel()
        ui.runAll()
        assertFalse(received)
        assertFalse(replacement.exists())
        assertTrue(old.exists())
    }

    @Test fun successfulIoToUiHandoffTransfersOwnership() = temporaryFiles { _, replacement ->
        val ui = QueuedDispatcher()
        val io = QueuedDispatcher()
        var received: File? = null
        CoroutineScope(Job() + ui).launch {
            received = loadOwnedCover(io, discard = { it.delete() }, load = { replacement })
        }
        ui.runAll()
        io.runAll()
        ui.runAll()
        assertEquals(replacement, received)
        assertTrue(replacement.exists())
    }
}

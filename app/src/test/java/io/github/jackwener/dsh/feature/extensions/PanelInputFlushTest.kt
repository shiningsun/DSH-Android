package io.github.jackwener.dsh.feature.extensions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The typing-pause timer runs inside `inputJob` and ends in `flushInputs()`. If flushInputs cancels `inputJob` it
 * cancels the very coroutine it is running in, the first suspending `send()` throws, and the typed text is lost.
 * Callers that are not the timer (act, flushInputsNow) cancel the timer themselves before flushing.
 */
class PanelInputFlushTest {
    private val src = File("src/main/java/io/github/jackwener/dsh/feature/extensions/PanelScreen.kt").also {
        assertTrue("run from the app module: ${it.absolutePath}", it.isFile)
    }.readText()

    @Test fun `flushInputs does not cancel the job it runs in`() {
        val body = Regex("""private suspend fun flushInputs\(\)\s*\{(.*?)\n    }""", RegexOption.DOT_MATCHES_ALL).find(src)?.groupValues?.get(1)
        assertTrue("flushInputs() not found", body != null)
        assertFalse("flushInputs must not cancel inputJob (the pause timer calls it from inside inputJob)", body!!.contains("inputJob?.cancel()"))
    }

    @Test fun `act and flushInputsNow cancel the pause timer before flushing`() {
        assertTrue(Regex("""fun act\([^)]*\)\s*\{[^}]*?launch\s*\{\s*inputJob\?\.cancel\(\)\s*flushInputs\(\)""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(src))
        assertTrue(Regex("""fun flushInputsNow\(\)\s*\{\s*inputJob\?\.cancel\(\);\s*viewModelScope\.launch\s*\{\s*flushInputs\(\)""").containsMatchIn(src))
    }
}

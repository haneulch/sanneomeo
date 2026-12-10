package today.devlab.sanneomeo

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class StampOutboxTest {
    @Test
    fun retryRestoresOriginalProofAndKeepsAccountsSeparate() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val records = context.getSharedPreferences("test-confirmed", 0)
        val encrypted = context.getSharedPreferences("test-pending", 0)
        records.edit().clear().commit()
        encrypted.edit().clear().commit()
        val outbox = StampOutbox(records, encrypted)
        val mountain = "북한산"
        val proof = JSONObject().put("mountain", mountain).put("photo", "sample").put("time", 1234L)
        outbox.enqueue("A", proof, "2026-12-09")
        outbox.enqueue("B", proof, "2026-12-10")
        try {
            outbox.deliver("A", mountain) { throw IOException("offline") }
            fail("Network failure should leave a retryable record")
        } catch (_: IOException) {}
        val restored = StampOutbox(records, encrypted)
        val saved = JSONObject().put("mountain", mountain).put("date", "2026-12-09")
        restored.deliver("A", mountain) { assertEquals(proof.toString(), it.toString()); saved }
        restored.deliver("A", mountain) { error("already delivered") }
        assertEquals(saved.toString(), restored.confirmed("A").single().toString())
        assertTrue(restored.pending("A").isEmpty())
        assertNull(restored.proof("A", mountain))
        assertTrue(restored.confirmed("B").isEmpty())
        restored.deliver("B", mountain) { throw VisitRejected() }
        assertTrue(restored.pending("B").single().getBoolean("rejected"))
        assertEquals("sample", restored.proof("B", mountain)?.s("photo"))
        restored.deliver("B", mountain) { error("rejected record should not be retried") }
        restored.clear("B")
        assertNull(restored.proof("B", mountain))
    }

    @Test
    fun twoOfflineVisitsToOneMountainSurviveReverseDeliveryAndRetry() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val records = context.getSharedPreferences("revisit-confirmed", 0)
        val encrypted = context.getSharedPreferences("revisit-pending", 0)
        records.edit().clear().commit()
        encrypted.edit().clear().commit()
        val queue = StampOutbox(records, encrypted)
        val first = JSONObject().put("mountain", "북한산").put("visitId", "first").put("note", "봄").put("photo", "one")
        val second = JSONObject().put("mountain", "북한산").put("visitId", "second").put("note", "겨울")
        queue.enqueue("A", first, "2026-04-10")
        queue.enqueue("A", second, "2026-12-10")
        val restored = StampOutbox(records, encrypted)
        assertEquals(2, restored.pending("A").size)
        for (entry in restored.pending("A").reversed()) {
            restored.deliver("A", entry.visitKey()) { proof ->
                assertEquals(entry.s("note"), proof.s("note"))
                JSONObject(entry.toString())
            }
        }
        restored.deliver("A", "first") { error("duplicate upload") }
        assertEquals(setOf("봄", "겨울"), restored.confirmed("A").map { it.s("note") }.toSet())
        assertEquals(1, restored.confirmed("A").distinctBy { it.s("mountain") }.size)
        assertTrue(restored.pending("A").isEmpty())
    }
}

package com.blackblast.agent.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogStoreTest {

    private fun store() = LogStore(capacity = 10)

    private fun add(
        s: LogStore,
        level: LogLevel = LogLevel.INFO,
        category: LogCategory = LogCategory.ENGINE,
        operation: String = "start",
        status: String = "SUCCESS",
        message: String = "test",
        component: String = "comp",
        error: String? = null,
    ): LogEntry {
        val lv = level; val cat = category; val comp = component
        val op = operation; val st = status; val msg = message; val err = error
        return s.add {
            this.sessionId = "s1"
            this.level = lv
            this.category = cat
            this.component = comp
            this.operation = op
            this.status = st
            this.message = msg
            this.error = err
        }
    }

    @Test
    fun `entries get monotonically increasing ids`() {
        val s = store()
        val a = add(s)
        val b = add(s)
        assertTrue(b.id > a.id)
    }

    @Test
    fun `filter by level and category and free text search`() {
        val s = store()
        add(s, level = LogLevel.ERROR, message = "خطای اتصال")
        add(s, level = LogLevel.INFO, category = LogCategory.DRAG, message = "drag ok")
        add(s, level = LogLevel.INFO, message = "خطای دیگری نیست")
        assertEquals(1, s.search("", LogLevel.ERROR, null).size)
        assertEquals(1, s.search("", null, LogCategory.DRAG).size)
        assertEquals(2, s.search("", LogLevel.INFO, null).size)
        assertEquals(2, s.search("خطا", null, null).size)
        assertEquals(1, s.search("drag", null, null).size)
        // Error text is searchable too.
        add(s, level = LogLevel.WARNING, message = "خطای ارتباط", error = "ECONNREFUSED timeout")
        assertEquals(1, s.search("ECONNREFUSED", null, null).size)
        assertEquals(1, s.search("", LogLevel.WARNING, null).size)
    }

    @Test
    fun `last engine start tracked only on success`() {
        val s = store()
        add(s, operation = "start", status = "FAILED", message = "blocked")
        assertEquals(-1L, s.lastEngineStartMs)
        add(s, operation = "start", status = "SUCCESS", message = "موتور اصلی فعال شد")
        assertTrue(s.lastEngineStartMs > 0)
        add(s, operation = "stop", status = "SUCCESS", message = "stopped")
        // stop must not overwrite the start timestamp
        assertTrue(s.lastEngineStartMs > 0)
    }

    @Test
    fun `capacity is bounded`() {
        val s = store()
        repeat(25) { add(s, message = "m$it") }
        assertEquals(10, s.all().size)
        assertEquals("m24", s.all().last().message)
    }

    @Test
    fun `report format contains header and every entry`() {
        val s = store()
        add(s, message = "first")
        add(s, level = LogLevel.ERROR, message = "boom", error = "E1")
        val report = LogStore.formatReport("sess-1", "1.3.0", s.all())
        assertTrue(report.contains("sess-1"))
        assertTrue(report.contains("تعداد رکوردها: 2"))
        assertTrue(report.contains("خطاها (ERROR+CRITICAL): 1"))
        assertTrue(report.contains("first"))
        assertTrue(report.contains("boom"))
        assertTrue(report.contains("E1"))
    }

    @Test
    fun `sanitize strips tokens and auth headers`() {
        val dirty = "token github_pat_ABC123XYZ and Authorization: Bearer abc123 end"
        val clean = AppLogger.sanitize(dirty)
        assertTrue(!clean.contains("github_pat_ABC123XYZ"))
        assertTrue(!clean.contains("Bearer abc123"))
        assertTrue(clean.contains("[REDACTED-TOKEN]"))
    }
}

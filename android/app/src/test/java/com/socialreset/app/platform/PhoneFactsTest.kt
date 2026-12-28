package com.socialreset.app.platform

import com.socialreset.app.core.logging.CrashLog
import com.socialreset.app.ui.kit.minuteOfDayText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneFactsTest {
    @Test
    fun `the emergency number follows the country, and is 112 where nothing else is known`() {
        assertEquals(
            listOf("112", "112", "911", "999", "000", "112", "112"),
            listOf("in", "de", "US", "gb", "au", "", null).map(EmergencyNumber::of),
        )
    }

    @Test
    fun `makers are known by all their names`() {
        assertEquals(PhoneMaker.XIAOMI, PhoneMaker.of("POCO"))
        assertEquals(PhoneMaker.OPPO, PhoneMaker.of("realme"))
        assertNull(PhoneMaker.of("Nothing"))
    }

    @Test
    fun `times have twelve hours`() {
        assertEquals(
            listOf("12:00 AM", "12:05 PM", "1:16 PM", "11:59 PM", "12:00 AM"),
            listOf(0, 725, 796, 1439, 1440).map { minuteOfDayText(it).replace('\u00A0', ' ') },
        )
    }

    @Test
    fun `a crash is kept without its message`() {
        val text = CrashLog.describe(IllegalStateException("com.bank.app", RuntimeException("typed words")))
        assertTrue("java.lang.IllegalStateException" in text && "java.lang.RuntimeException" in text)
        assertFalse("com.bank.app" in text || "typed words" in text)
    }
}

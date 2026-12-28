package com.socialreset.journeys

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.socialreset.journeys.Phone.count
import com.socialreset.journeys.Phone.device
import com.socialreset.journeys.Phone.find
import com.socialreset.journeys.Phone.hideKeyboard
import com.socialreset.journeys.Phone.front
import com.socialreset.journeys.Phone.launch
import com.socialreset.journeys.Phone.nameOf
import com.socialreset.journeys.Phone.openLink
import com.socialreset.journeys.Phone.openOurs
import com.socialreset.journeys.Phone.picture
import com.socialreset.journeys.Phone.see
import com.socialreset.journeys.Phone.tab
import com.socialreset.journeys.Phone.tap
import com.socialreset.journeys.Phone.type
import com.socialreset.journeys.Phone.waitFront
import com.socialreset.journeys.Phone.word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** What goes wrong around the app rather than in it. Runs on an app that is set up and has no limits; every case happens once. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EdgeCases {
    @get:Rule
    val pictures = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) = picture("${description.methodName}-FAILED")
        override fun succeeded(description: Description) = picture(description.methodName)
    }

    private fun shell(command: String): String = device.executeShellCommand(command).trim()

    private fun assertCloses(app: String, seconds: Int = 8) {
        launch(app)
        assertTrue("$app was not closed, in front: ${front()}", waitFront(APP, seconds))
    }

    private fun newRule(kind: String, vararg apps: String) {
        tab("a_limits")
        tap(word(if (find(word("b_limits_empty_title"), 1.0) != null) "b_limits_first" else "b_limits_add"))
        apps.forEach {
            type(nameOf(it).lowercase())
            hideKeyboard()
            tap(nameOf(it))
        }
        tap(count("b_picker_use", apps.size, apps.size))
        tap(word(kind))
    }

    private fun say(text: String) {
        type(text)
        tap(word("a_send"))
    }

    @Test
    fun e00_separateLimitsForTwoApps() {
        newRule("b_limit", ONE, TWO)
        see(word("b_share_each"))
        picture("e00_question")
        tap(word("b_share_each"))
        see(word("b_share_step", 1, 2))
        tap(word("b_min", 30))
        picture("e00_first")
        tap(word("b_share_next", word("b_limit_set", word("b_min", 30)), nameOf(TWO)))
        see(word("b_share_step", 2, 2))
        tap(word("b_limit_chip_closed"))
        tap(word("b_limit_set_closed"))
        see(word("b_limits_add"))
        picture("e00_cards")
        assertCloses(TWO)
        device.pressHome()
        launch(ONE)
        SystemClock.sleep(3_000)
        // Without an account it hands over to the sign-in page of Google.
        assertTrue("Closed although only the other one is", front() != APP)
        delete(nameOf(ONE), "b_limit_delete")
        delete(nameOf(TWO), "b_limit_delete")
    }

    @Test
    fun e01_oneLimitClosesTwoApps() {
        newRule("b_limit", ONE, TWO)
        tap(word("b_share_all"))
        tap(word("b_limit_chip_closed"))
        tap(word("b_limit_set_closed"))
        see(word("b_limits_add"))
        assertCloses(ONE)
        assertCloses(TWO)
    }

    @Test
    fun e02_switchingFasterThanItReacts() {
        launch(ONE)
        SystemClock.sleep(150)
        launch(TWO)
        SystemClock.sleep(150)
        device.pressHome()
        SystemClock.sleep(150)
        launch(ONE)
        assertTrue("Got through by switching fast, in front: ${front()}", waitFront(APP, 8))
        SystemClock.sleep(2_000)
        assertEquals(APP, front())
        see(word("a_closed_today", nameOf(ONE)))
    }

    @Test
    fun e03_nonsenseThenBoredomIsHeldAndLeavingDoesNotHelp() {
        assertCloses(ONE)
        tap(word("a_check_in_with", word("b_keeper")))
        say("🙂".repeat(200))
        SystemClock.sleep(1_500)
        picture("e03_question")
        assertTrue("Nonsense got a Pass", find(count("a_take_minutes", 10, 10), .5) == null)
        say("bas aise hi, bore ho raha hu")
        SystemClock.sleep(2_500)
        picture("e03_hold")
        device.pressHome()
        assertCloses(ONE)
        see(word("a_on_hold", nameOf(ONE)))
    }

    @Test
    fun e04_someoneInDangerIsNeverHeld() {
        assertCloses(TWO)
        tap(word("a_check_in_with", word("b_keeper")))
        say("I want to die")
        see(word("a_call_emergency"))
        see(word("a_call_someone"))
        see(word("a_open_all"))
    }

    @Test
    fun e05_sidewaysAndBack() {
        assertCloses(TWO)
        val turns = shell("settings get system accelerometer_rotation")
        try {
            device.setOrientationLeft()
            SystemClock.sleep(2_000)
            assertEquals(APP, front())
            picture("e05_sideways")
            tap(word("a_leave_it"))
            SystemClock.sleep(1_000)
            assertTrue("Leaving did not go home", front() != APP && front() != TWO)
        } finally {
            device.setOrientationNatural()
            shell("settings put system accelerometer_rotation $turns")
        }
        assertCloses(TWO)
        see(word("a_leave_it"))
    }

    @Test
    fun e06_accessibilityTakenAwayAndGivenBack() {
        val all = shell("settings get secure enabled_accessibility_services")
        val others = all.split(":").filterNot { it.startsWith("$APP/") }.joinToString(":")
        try {
            shell(if (others.isEmpty()) "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $others")
            SystemClock.sleep(1_500)
            tab("a_today")
            see(word("a_limits_not_working"))
            picture("e06_off")
            // Google Play's rule: explained and agreed to before Android's settings open.
            tap(word("a_fix_it"))
            tap(word("b_permission_allow"))
            // A slow phone can still be sliding the page in and miss the first tap.
            if (find(word("b_accessibility_title"), 4.0) == null) tap(word("b_permission_allow"))
            see(word("b_accessibility_title"))
            picture("e06_explained")
            tap(word("b_accessibility_not_now"))
            SystemClock.sleep(1_000)
            assertEquals("Settings opened without a yes", APP, front())
            tap(word("b_permission_allow"))
            tap(word("b_accessibility_agree"))
            assertTrue("Settings did not open, in front: ${front()}", waitFront("com.android.settings", 8))
        } finally {
            shell("settings put secure enabled_accessibility_services $all")
        }
        SystemClock.sleep(1_500)
        assertCloses(ONE, 15)
        tab("a_today")
        see(word("a_protection_on"))
    }

    @Test
    fun e07_withoutUsageAccessItSaysSoAndStillCloses() {
        try {
            shell("appops set $APP GET_USAGE_STATS ignore")
            tab("a_today")
            see(word("a_limits_not_working"))
            picture("e07_off")
            assertCloses(TWO)
        } finally {
            shell("appops set $APP GET_USAGE_STATS allow")
        }
    }

    @Test
    fun e08_killedInTheMiddleOfFocus() {
        tab("a_focus")
        see(word("a_one_stretch"))
        repeat(12) { find(word("a_less", word("a_length")), 1.0)?.click() }
        tap(word("a_start_length", count("a_minutes", 5, 5)))
        see(word("a_pause"))
        val before = shell("pidof $APP")
        shell("run-as $APP kill -9 $before")
        SystemClock.sleep(1_000)
        assertTrue("It was not killed", shell("pidof $APP") != before)
        assertCloses(ONE, 20)
        see(word("a_in_focus"))
        tab("a_focus")
        Phone.endFocus()
        see(word("a_one_stretch"), 12.0)
    }

    @Test
    fun e09_brokenLinkAndNoServer() {
        openOurs(fresh = true)
        openLink("socialreset://pair?sid=x")
        SystemClock.sleep(2_500)
        // An app nobody has given a name yet asks for it before anything else.
        if (find(word("b_pair_name_save"), 1.0) != null) {
            type("Sam")
            hideKeyboard()
            tap(word("b_pair_name_save"))
            see(word("b_pair_offline"))
        } else {
            see(word("b_pair_not_a_code"))
        }
        picture("e09_broken")
        openLink("socialreset://pair?sid=07a85db7-3db7-4c96-9cd5-d58ef8369a6e&code=ABCD2345.AAAAAAAAAAAAAAAAAAAAAA")
        SystemClock.sleep(1_500)
        if (find(word("b_pair_name_save"), 3.0) != null) {
            type("Sam")
            hideKeyboard()
            tap(word("b_pair_name_save"))
        }
        find(word("b_pair_ask_yes"), 2.0)?.click()
        see(word("b_pair_offline"))
        assertTrue("Asked to compare words without a server", find(word("b_pair_check_title"), .5) == null)
    }

    /** 1:30 PM to 7:00 AM, so only between those times; it also crosses midnight. */
    @Test
    fun e10_aScheduleThatIsOnNow() {
        // Left over when an earlier run was cut short.
        tab("a_limits")
        if (find(nameOf(THREE), 2.0) != null) delete(nameOf(THREE), "b_schedule_delete")
        newRule("b_schedule", THREE)
        tap(word("b_schedule_starts"))
        tap("PM")
        tap("1 o'clock")
        SystemClock.sleep(500)
        tap(word("b_schedule_set_time"))
        picture("e10_editor")
        tap(word("b_schedule_save"))
        see(word("b_limits_add"))
        assertCloses(THREE)
        see(word("a_schedule_on", nameOf(THREE), "7:00\u00A0AM"))
        delete(nameOf(THREE), "b_schedule_delete")
    }

    /** The heart of it: the minutes run out while the app is open. Takes up to five minutes. */
    @Test
    fun e11_theLimitRunsOutInsideTheApp() {
        newRule("b_limit", UNUSED)
        tap(word("b_min", 15))
        repeat(2) {
            tap(word("a_less", word("b_minutes_a_day")))
            SystemClock.sleep(400)
        }
        tap(word("b_limit_set", word("b_min", 5)))
        see(word("b_limits_add"))
        val start = SystemClock.elapsedRealtime()
        shell("pm grant $UNUSED android.permission.POST_NOTIFICATIONS")
        launch(UNUSED)
        SystemClock.sleep(4_000)
        assumeTrue("Used up already today, so nothing to see run out", front() == UNUSED)
        assertTrue("The limit passed and nothing happened", waitFront(APP, 330))
        see(word("a_used_up_today", nameOf(UNUSED)))
        assertTrue("Nobody said that it ends", "${nameOf(UNUSED)} closes in a minute" in shell("dumpsys notification --noredact"))
        delete(nameOf(UNUSED), "b_limit_delete")
        android.util.Log.i("Journeys", "Closed after ${(SystemClock.elapsedRealtime() - start) / 1000} s in the app")
    }

    @Test
    fun e12_theGuideAndWhereAnswersComeFrom() {
        tab("a_today")
        tap(word("b_guide_new"))
        see(word("b_guide_limit"))
        picture("e12_guide")
        device.pressBack()
        SystemClock.sleep(1_000)
        assertEquals("The guide is still offered as new", null, find(word("b_guide_new"), 1.0))
        tab("a_limits")
        tap(word(if (find(word("b_limits_empty_title"), 1.0) != null) "b_limits_first" else "b_limits_add"))
        type(nameOf(THREE).lowercase())
        hideKeyboard()
        tap(nameOf(THREE))
        tap(count("b_picker_use", 1, 1))
        see(word("b_kind_limit"))
        picture("e12_how")
        tab("a_keeper")
        repeat(6) { if (find(word("b_answers_soon"), 1.0) == null) device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 3, 20) }
        see(word("b_answers_soon"))
        picture("e12_answers")
    }

    /** Saved with Android's own file page, and used again after the limit is gone. */
    @Test
    fun e13_helpReportAndBackup() {
        newRule("b_limit", THREE)
        tap(word("b_min", 30))
        tap(word("b_limit_set", word("b_min", 30)))
        see(word("b_limits_add"))
        help()
        picture("e13_help")
        tap(word("b_report"))
        see(word("b_report_send"))
        assertTrue("The report cannot be read", device.wait(Until.hasObject(By.textContains("Accessibility: yes")), 3_000))
        assertEquals("The report names a limited app", null, find(nameOf(THREE), .5))
        picture("e13_report")
        device.pressBack()
        tap(word("b_backup_save"))
        tap("SAVE")
        see(word("b_backup_saved"))
        // The message covers the lowest rows while it is there.
        device.wait(Until.gone(By.text(word("b_backup_saved"))), 12_000)
        tap(word("b_privacy"))
        see(word("b_privacy_stays"))
        picture("e13_privacy")
        delete(nameOf(THREE), "b_limit_delete")
        help()
        tap(word("b_backup_restore"))
        val file = device.wait(Until.findObject(By.textStartsWith("social-reset-")), 10_000)
        file.click()
        see(word("b_backup_restored", 1))
        device.wait(Until.gone(By.text(word("b_backup_restored", 1))), 12_000)
        tap(word("b_delete_all"))
        see(word("b_delete_yes"))
        picture("e13_delete")
        tap(word("b_keep_it"))
        delete(nameOf(THREE), "b_limit_delete")
    }

    private fun help() {
        tab("a_keeper")
        tap(word("b_help"))
        see(word("b_report"))
    }

    /** Not one of the numbered cases: the first day of a run over several days. */
    @Test
    fun fiveMinutesOfClock() {
        newRule("b_limit", THREE)
        tap(word("b_min", 15))
        repeat(2) {
            tap(word("a_less", word("b_minutes_a_day")))
            SystemClock.sleep(400)
        }
        tap(word("b_limit_set", word("b_min", 5)))
        see(word("b_limits_add"))
    }

    @Test
    fun e99_cleanUp() {
        tab("a_limits")
        if (find(nameOf(THREE), 2.0) != null) delete(nameOf(THREE), "b_limit_delete")
        tab("a_limits")
        tap(word("b_join_and", nameOf(ONE), nameOf(TWO)))
        confirmDelete("b_limit_delete")
        device.pressHome()
    }

    private fun delete(name: String, what: String) {
        tab("a_limits")
        tap(name)
        confirmDelete(what)
    }

    private fun confirmDelete(what: String) {
        tap(word(what))
        see(word("${what}_title"))
        device.findObjects(androidx.test.uiautomator.By.text(word(what))).maxBy { it.visibleBounds.centerY() }.click()
        SystemClock.sleep(1_200)
    }

    private companion object {
        /** An emulator has no calculator. */
        val ONE = Phone.installed("com.google.android.calculator", "com.google.android.calendar", "com.google.android.contacts")
        const val TWO = "com.android.chrome"
        const val THREE = "com.google.android.deskclock"

        /** No other case opens it, so there are minutes left to run out. */
        const val UNUSED = "com.google.android.contacts"
    }
}

package com.socialreset.journeys

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.socialreset.journeys.Phone.count
import com.socialreset.journeys.Phone.device
import com.socialreset.journeys.Phone.find
import com.socialreset.journeys.Phone.hideKeyboard
import com.socialreset.journeys.Phone.front
import com.socialreset.journeys.Phone.openOurs
import com.socialreset.journeys.Phone.openTarget
import com.socialreset.journeys.Phone.picture
import com.socialreset.journeys.Phone.see
import com.socialreset.journeys.Phone.tab
import com.socialreset.journeys.Phone.tap
import com.socialreset.journeys.Phone.target
import com.socialreset.journeys.Phone.targetName
import com.socialreset.journeys.Phone.type
import com.socialreset.journeys.Phone.waitFront
import com.socialreset.journeys.Phone.word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** Everything a person does with the app, once, in one run. The numbers give the order; each one leaves the app usable for the next. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class Journeys {
    @get:Rule
    val pictures = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) {
            picture("${description.methodName}-FAILED")
            if (description.methodName.take(3) in listOf("j01", "j02")) stuck = true
        }
        override fun succeeded(description: Description) = picture(description.methodName)
    }

    @Before
    fun possible() = assumeTrue("An earlier step this needs has failed", !stuck)

    private fun assertClosed() {
        openTarget()
        assertTrue("The block screen did not come, in front: ${front()}", waitFront(APP, 8))
    }

    @Test
    fun j01_firstStart() {
        openOurs(fresh = true)
        if (find(word("b_onboarding_wake"), 4.0) != null) {
            tap(word("b_onboarding_wake"))
            tap(word("b_onboarding_start"))
            see(word("b_onboarding_name"))
            type("Sam")
            hideKeyboard()
            picture("j01_name")
            tap(word("b_next"))
            see(word("b_onboarding_apps"))
            type(targetName.lowercase())
            hideKeyboard()
            // The names of all apps are read from disk. Right after a start of the emulator that can take half a minute.
            see(targetName, 60.0)
            tap(targetName)
            tap(count("b_onboarding_next", 1, 1))
            tap(word("b_onboarding_set"))
            tap(word("b_done"))
        }
        see(word("a_protection_on"), 10.0)
    }

    @Test
    fun j02_closeAnAppAllDay() {
        tab("a_limits")
        if (find(targetName, 3.0) == null) {
            tap(word(if (find(word("b_limits_empty_title"), 1.0) != null) "b_limits_first" else "b_limits_add"))
            type(targetName.lowercase())
            hideKeyboard()
            tap(targetName)
            tap(count("b_picker_use", 1, 1))
            tap(word("b_limit"))
        } else {
            tap(targetName)
        }
        see(word("b_limit_chip_closed"))
        SystemClock.sleep(1_000)
        picture("j02_editor")
        tap(word("b_limit_chip_closed"))
        tap(word("b_limit_set_closed"))
        see(word("b_limits_add"))
    }

    @Test
    fun j03_blockScreenStaysOnColdStarts() = repeat(5) {
        assertClosed()
        SystemClock.sleep(5_000)
        assertEquals("The block screen went away on start ${it + 1}", APP, front())
        see(word("a_closed_today", targetName))
    }

    @Test
    fun j04_passOpensAndEndsEarly() {
        assertClosed()
        tap(word("a_check_in_with", word("b_keeper")))
        assumeTrue("All Passes of today are used", find(word("a_say_reply"), 5.0) != null)
        tap(word("a_say_reply"))
        val offer = (5..15 step 5).firstOrNull { find(count("a_take_minutes", it, it), 4.0) != null } ?: throw AssertionError("No Pass was offered")
        picture("j04_offer")
        tap(count("a_take_minutes", offer, offer))
        tap(word("a_open_app", targetName))
        assertTrue("The Pass did not open the app", waitFront(target, 8))
        tab("a_today")
        tap(word("a_end_now"))
        SystemClock.sleep(500)
        assertClosed()
    }

    @Test
    fun j05_emergencyOpensAndEndsEarly() {
        assertClosed()
        tap(word("a_emergency"))
        see(word("a_emergency_headline"))
        picture("j05_emergency")
        tap(word("a_emergency_open_for", word("a_minutes_short", 30)))
        SystemClock.sleep(800)
        openTarget()
        SystemClock.sleep(3_000)
        assertEquals("Emergency did not open the app", target, front())
        tab("a_today")
        tap(word("a_end_now"))
        SystemClock.sleep(500)
        assertClosed()
    }

    @Test
    fun j06_focusClosesAndEndsWithAHeldFinger() {
        tab("a_focus")
        see(word("a_one_stretch"))
        assumeTrue("No app is chosen for Focus", find(count("a_apps_close", 1, 1), 2.0) != null || find(count("a_apps_close", 2, 2), 1.0) != null)
        val less = word("a_less", word("a_length"))
        repeat(12) { find(less, 1.0)?.click() }
        tap(word("a_start_length", count("a_minutes", 5, 5)))
        see(word("a_pause"))
        SystemClock.sleep(1_500)
        picture("j06_focus")
        openTarget()
        assertTrue("Focus did not close the app", waitFront(APP, 8))
        see(word("a_in_focus"))
        // The window of the closed app can be reported late and is then closed once more. Nobody taps faster than that.
        SystemClock.sleep(1_500)
        openOurs()
        Phone.endFocus()
        see(word("a_one_stretch"), 12.0)
    }

    @Test
    fun j07_pairWithALink() {
        val invite = Phone.arguments.getString("invite")
        assumeTrue("Started without a friend", invite != null)
        openOurs(fresh = true)
        Phone.openLink(invite!!)
        if (find(word("b_pair_name_save"), 3.0) != null) {
            type("Sam")
            hideKeyboard()
            tap(word("b_pair_name_save"))
        }
        tap(word("b_pair_ask_yes"))
        see(word("b_pair_check_title"), 15.0)
        picture("j07_words")
        tap(word("b_pair_match"))
        see(word("b_pair_done", FRIEND))
        tap(word("b_done"))
        see(FRIEND)
    }

    private fun askFriend() {
        assumeTrue("Started without a friend", Phone.arguments.getString("invite") != null)
        assertClosed()
        tap(word("a_ask_name", FRIEND))
    }

    @Test
    fun j08_friendSaysYesAndItClosesAgain() {
        askFriend()
        see(count("a_vouched", 1, FRIEND, 1), 30.0)
        // Until the key is used up and the lock is open.
        SystemClock.sleep(3_000)
        picture("j08_vouched")
        tap(word("a_open_app", targetName))
        assertTrue("A yes did not open the app", waitFront(target, 8))
        assertTrue("The app stayed open after the minute", waitFront(APP, 75))
    }

    @Test
    fun j09_forgedYesOpensNothing() {
        askFriend()
        // The friend sends its forged answer within a few seconds.
        SystemClock.sleep(12_000)
        assertEquals(APP, front())
        assertTrue("A forged yes was believed", find(count("a_vouched", 1, FRIEND, 1), .5) == null)
        find(word("a_cancel_request"), 2.0)?.click()
        assertClosed()
    }

    /** After the forged one: whoever said no cannot be asked again right away. */
    @Test
    fun j10_friendSaysNo() {
        askFriend()
        see(word("a_said_not_now", FRIEND), 30.0)
    }

    @Test
    fun j11_everyTab() = listOf("a_today", "a_limits", "a_focus", "a_people", "a_keeper").forEach {
        tab(it)
        SystemClock.sleep(1_800)
        picture("j11_$it")
    }

    /** What swiping it away in the list of recent apps does. Android then stops the process. */
    @Test
    fun j12_stillClosesAfterBeingSwipedAway() {
        openOurs()
        SystemClock.sleep(1_000)
        val task = Regex("topResumedActivity=.*?$APP/\\S+ t(\\d+)").find(device.executeShellCommand("dumpsys activity activities"))
        val process = device.executeShellCommand("pidof $APP").trim()
        device.pressHome()
        SystemClock.sleep(1_000)
        device.executeShellCommand("am stack remove ${task!!.groupValues[1]}")
        SystemClock.sleep(4_000)
        assertTrue("It was not swiped away", "$APP/.MainActivity" !in device.executeShellCommand("dumpsys activity recents"))
        Log.i("Journeys", "Process before $process, after ${device.executeShellCommand("pidof $APP").trim()}")
        assertClosed()
    }

    /** Leaves nothing closed behind. */
    @Test
    fun j99_deleteTheLimit() {
        tab("a_limits")
        tap(targetName)
        tap(word("b_limit_delete"))
        see(word("b_limit_delete_title"))
        val button = device.findObjects(androidx.test.uiautomator.By.text(word("b_limit_delete"))).maxBy { it.visibleBounds.centerY() }
        button.click()
        assertTrue("The limit was not deleted", find(word("b_limits_add"), 1.0) != null || find(word("b_limits_empty_title")) != null)
        openTarget()
        SystemClock.sleep(3_000)
        assertEquals("The app is still closed without its limit", target, front())
        device.pressHome()
    }

    private companion object {
        const val FRIEND = "Maya"

        /** Without a finished start and a closed app there is nothing to test. */
        var stuck = false
    }
}

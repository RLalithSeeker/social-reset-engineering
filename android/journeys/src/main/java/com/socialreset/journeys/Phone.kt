package com.socialreset.journeys

import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern

const val APP = "com.socialreset.app"

/** The phone, and the app's own words, so a changed sentence does not break a journey. */
object Phone {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.context
    private val words = context.createPackageContext(APP, 0).resources
    val arguments = InstrumentationRegistry.getArguments()!!

    init {
        // Our accessibility service has to stay on while the test looks at the screen.
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        // The Keeper never stands still, so "idle" never comes.
        Configurator.getInstance().waitForIdleTimeout = 0
    }

    val device: UiDevice = UiDevice.getInstance(instrumentation)

    /** The app that gets closed. A calculator if there is one: nobody misses an alarm because of it. */
    val target: String = arguments.getString("target") ?: listOf(
        "com.google.android.calculator", "com.nothing.calculator", "com.android.calculator2", "com.google.android.deskclock",
    ).let { installed(*it.toTypedArray()) }
    val targetName: String = nameOf(target)

    /** The first of these that this phone has. */
    fun installed(vararg apps: String): String = apps.first { context.packageManager.getLaunchIntentForPackage(it) != null }

    fun nameOf(app: String): String = context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() }

    private fun id(name: String, kind: String) = words.getIdentifier(name, kind, APP).also { check(it != 0) { "No $kind $name" } }
    fun word(name: String, vararg with: Any): String = words.getString(id(name, "string"), *with)
    fun count(name: String, n: Int, vararg with: Any): String = words.getQuantityString(id(name, "plurals"), n, *with)

    /** Alone first; a row reads its title and its details as one. */
    private fun labelled(text: String): List<BySelector> {
        val first = Pattern.compile("${Pattern.quote(text)}(?<=\\.) .*|${Pattern.quote(text)}[,.\\n].*", Pattern.DOTALL)
        return listOf(By.text(text), By.desc(text), By.text(first), By.desc(first))
    }

    fun find(text: String, seconds: Double = 8.0): UiObject2? {
        val end = SystemClock.uptimeMillis() + (seconds * 1000).toLong()
        do {
            labelled(text).firstNotNullOfOrNull { device.findObject(it) }?.let { return it }
            SystemClock.sleep(100)
        } while (SystemClock.uptimeMillis() < end)
        return null
    }

    fun see(text: String, seconds: Double = 8.0): UiObject2 = find(text, seconds) ?: throw AssertionError("Not on the screen: \"$text\"")

    /** Scrolls when it has to, and waits until the thing stands still. */
    fun tap(text: String, seconds: Double = 8.0) {
        if (find(text, 2.0) == null) scrollTo(text)
        see(text, seconds)
        var before: Rect? = null
        for (attempt in 1..20) {
            // Gone between finding and measuring while a page slides: look again.
            val now = try { see(text).visibleBounds } catch (_: StaleObjectException) { null }
            if (now != null && now == before) break
            before = now ?: before
            SystemClock.sleep(80)
        }
        before!!.let { device.click(it.centerX(), it.centerY()) }
        // No finger is faster, and the app drops the second of two quick taps on one button.
        SystemClock.sleep(600)
    }

    private fun scrollTo(text: String) = repeat(6) {
        if (find(text, .2) != null) return
        // Sideways, only the right half moves.
        val x = device.displayWidth * (if (device.displayWidth > device.displayHeight) 3 else 2) / 4
        device.swipe(x, device.displayHeight * 6 / 10, x, device.displayHeight * 3 / 10, 20)
        SystemClock.sleep(300)
    }

    fun type(text: String) {
        device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 5_000)
        // What is typed while the page still slides in gets lost.
        repeat(5) {
            SystemClock.sleep(400)
            val field = device.findObject(By.clazz("android.widget.EditText")) ?: throw AssertionError("No text field")
            field.click()
            field.text = text
            SystemClock.sleep(300)
            if (device.hasObject(By.clazz("android.widget.EditText").text(text))) return
        }
        throw AssertionError("The text field does not take \"$text\"")
    }

    /** Back closes the keyboard, but leaves the screen when no keyboard is open, as on an emulator. */
    fun hideKeyboard() {
        SystemClock.sleep(400)
        if (instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) device.pressBack()
    }

    fun openOurs(fresh: Boolean = false) {
        val intent = context.packageManager.getLaunchIntentForPackage(APP)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (fresh) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        check(device.wait(Until.hasObject(By.pkg(APP)), 10_000)) { "The app did not open" }
    }

    fun tab(name: String) {
        openOurs(fresh = true)
        // An app that is just being closed can slide over ours once more.
        if (find(word(name), 5.0) == null) openOurs(fresh = true)
        tap(word(name))
        // Two pages can show the same words while one slides out.
        SystemClock.sleep(1_000)
    }

    fun openLink(link: String) = context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(APP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    /**
     * A cold start, which is when window events arrive in the oddest order. An app named by hand is somebody's own:
     * it is only let go the way Android does it by itself, so nothing open in it is lost.
     */
    fun openTarget() {
        device.pressHome()
        device.executeShellCommand(if (arguments.getString("target") == null) "am force-stop $target" else "am kill $target")
        launch(target)
    }

    fun launch(app: String) =
        context.startActivity(context.packageManager.getLaunchIntentForPackage(app)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    /** From the running session: the button has to be held. */
    fun endFocus() {
        // The window may still be opening.
        SystemClock.sleep(1_000)
        tap(word("a_end_early"))
        see(word("a_end_now_question"))
        val button = device.findObjects(By.text(word("a_end_early"))).maxBy { it.visibleBounds.centerY() }.visibleBounds
        device.swipe(button.centerX(), button.centerY(), button.centerX(), button.centerY(), 500)
    }

    /** What the system says is in front. The tree on the screen can lag behind it. */
    fun front(): String {
        // The line is missing for a moment while one app gives way to another.
        repeat(5) {
            Regex("topResumedActivity=.*? u\\d+ ([\\w.]+)/").find(device.executeShellCommand("dumpsys activity activities"))
                ?.let { return it.groupValues[1] }
            SystemClock.sleep(200)
        }
        return device.currentPackageName.orEmpty()
    }

    fun waitFront(packageName: String, seconds: Int): Boolean {
        val end = SystemClock.uptimeMillis() + seconds * 1000L
        while (SystemClock.uptimeMillis() < end) {
            if (front() == packageName) return true
            SystemClock.sleep(250)
        }
        return false
    }

    /** Of our own app only, never of what somebody has open. */
    fun picture(name: String) {
        if (front() != APP) return
        val folder = File(context.getExternalFilesDir(null), "pictures").apply { mkdirs() }
        device.takeScreenshot(File(folder, "$name.png"), .4f, 90)
    }
}

package com.socialreset.app.enforcement

import android.content.Intent
import com.socialreset.app.SocialResetApp
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.shell.AppShellTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = SocialResetApp::class, qualifiers = "w360dp-h740dp")
class BlockOverlayActivityTest {
    private val app = AppRef("com.chat", "Chat")

    @Test
    fun `an empty screen left by an update shows the block that arrives next`() {
        val screen = Robolectric.buildActivity(BlockOverlayActivity::class.java, Intent()).create()
        assertFalse(screen.get().isFinishing)
        screen.newIntent(BlockOverlayActivity.intent(RuntimeEnvironment.getApplication(), app)).start().resume()
        assertFalse(screen.get().isFinishing)
        assertEquals(app.packageName, BlockOverlayActivity.showing)
        screen.pause()
    }

    @Test
    fun `an empty screen nobody needs goes home`() {
        val screen = Robolectric.buildActivity(BlockOverlayActivity::class.java, Intent()).create().start().resume()
        assertTrue(screen.get().isFinishing)
    }

    companion object {
        @BeforeClass
        @JvmStatic
        fun keystore() = AppShellTest.keystore()
    }
}

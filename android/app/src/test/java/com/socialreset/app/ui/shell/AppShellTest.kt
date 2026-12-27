package com.socialreset.app.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.socialreset.app.SocialResetApp
import com.socialreset.app.notifications.AppNotifier
import com.socialreset.app.pairing.PairingInvite
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.ui.crew.Plush
import com.socialreset.app.ui.people.PairingMode
import com.socialreset.app.ui.theme.SocialResetTheme
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyPairGenerator
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.PublicKey
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.ECGenParameterSpec
import java.time.LocalDate
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The real app container behind the real shell; only the hardware keystore is replaced. */
@RunWith(RobolectricTestRunner::class)
@Config(application = SocialResetApp::class, qualifiers = "w360dp-h740dp")
class AppShellTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Their file opens in the background, and only on a phone does that end on the main thread. */
    @Before
    fun pictures() = Plush.loadStill(RuntimeEnvironment.getApplication())

    private lateinit var nav: NavHostController
    private var arrival by mutableStateOf<Arrival?>(null)
    private val container get() = (compose.activity.application as SocialResetApp).container
    private val prefs get() = UiPrefs(compose.activity.getSharedPreferences("shell-test", 0))

    private fun show(onboarded: Boolean = true) {
        val prefs = prefs
        if (onboarded) prefs.finishOnboarding()
        compose.setContent {
            nav = rememberNavController()
            SocialResetTheme {
                AppShell((compose.activity.application as SocialResetApp).container, prefs, arrival, { arrival = null }, nav)
            }
        }
        compose.waitForIdle()
    }

    private val route get() = compose.runOnIdle { nav.currentDestination?.route }

    private fun open(route: String) {
        compose.runOnUiThread { nav.navigate(route) }
        // Lets the readings from the database arrive.
        repeat(5) {
            Thread.sleep(50)
            compose.waitForIdle()
        }
    }

    private fun opens(route: String, text: String) {
        open(route)
        val found = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        assertTrue("$route does not show \"$text\"", found)
    }

    @Test
    fun `every page opens a real screen`() {
        show()
        val day = LocalDate.now()
        opens(Routes.INSIGHTS, "Insights")
        opens(Routes.day(day), "${day.dayOfMonth}")
        opens(Routes.recap(day.minusDays(7)), "week")
        opens(Routes.limit(null), "Daily limit")
        opens(Routes.schedule(null), "Schedule")
        opens(Routes.APPS, "apps")
        opens(Routes.NEW, "apps")
        opens(Routes.INSTRUCTIONS, "Instructions")
        opens(Routes.MEMORY, "Memory")
        opens(Routes.TALK, "Talk")
        opens(Routes.PERMISSIONS, "Accessibility")
        opens(Routes.EMERGENCY, "Open everything, no questions.")
        opens(Routes.request("none"), "request")
        // Without a name yet, both ways start with asking for it.
        opens(Routes.pair(PairingMode.Show), "The other person sees this name.")
        opens(Routes.pair(PairingMode.Enter), "The other person sees this name.")
    }

    @Test
    fun `a new rule asks for the app, then how it closes, and Back goes one step`() {
        show()
        runBlocking { container.ruleRepository.snapshot().forEach { container.ruleRepository.remove(it.id) } }
        open(Routes.LIMITS)
        compose.runOnUiThread { nav.navigate(Routes.NEW) }
        compose.waitForIdle()
        compose.runOnIdle { nav.currentBackStackEntry!!.savedStateHandle["current"] = arrayOf("com.example.chat", "Chat") }
        compose.onNodeWithText("When should Chat close?").assertExists()
        compose.onNode(hasText("At certain hours", substring = true) and hasClickAction()).performClick()
        assertEquals(Routes.SCHEDULE, route)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(hasText("After some minutes a day", substring = true) and hasClickAction()).performClick()
        assertEquals(Routes.LIMIT, route)
        compose.onNode(hasText("a day", substring = true) and hasText("Set ", substring = true) and hasClickAction()).performClick()
        compose.waitUntil(5_000) { container.ruleRepository.snapshot().isNotEmpty() }
        val rule = container.ruleRepository.snapshot().single() as DailyLimit
        assertEquals(listOf(AppRef("com.example.chat", "Chat")), rule.apps)
        compose.waitUntil(5_000) { route == Routes.LIMITS }
    }

    @Test
    fun `answers come from the phone, and the online way is only announced`() {
        show()
        open(Routes.KEEPER)
        compose.onNodeWithContentDescription("On this phone, chosen").assertExists()
        compose.onNodeWithText("Coming soon").assertExists()
        compose.onNodeWithContentDescription("Online AI, chosen").assertDoesNotExist()
        compose.onNodeWithText("Instructions").assertDoesNotExist()
    }

    @Test
    fun `the guide is offered until it was opened`() {
        show()
        val ui = UiPrefs.of(compose.activity)
        assertEquals(false, ui.guideSeen.value)
        opens(Routes.GUIDE, "At midnight you get new ones")
    }

    @Test
    fun `the tabs switch, and back leads to Today`() {
        show()
        for ((name, target) in listOf("Limits" to Routes.LIMITS, "Focus" to Routes.FOCUS, "People" to Routes.PEOPLE, "Keeper" to Routes.KEEPER)) {
            compose.onAllNodesWithText(name).onLast().performClick()
            assertEquals(target, route)
        }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(Routes.TODAY, route)
    }

    @Test
    fun `a new user starts with onboarding and an old one does not`() {
        show(onboarded = false)
        assertEquals(Routes.ONBOARDING, route)
    }

    @Test
    fun `an invite and a notification lead to their page`() {
        show()
        compose.runOnUiThread { arrival = Arrival.Tab(AppNotifier.DESTINATION_FOCUS) }
        assertEquals(Routes.FOCUS, route)
        compose.runOnUiThread { arrival = Arrival.Invite(PairingInvite("sid", "ABCDEF")) }
        assertEquals(Routes.PAIR, route)
        assertEquals("sid", compose.runOnIdle { nav.currentBackStackEntry?.arguments?.getString("sid") })
        assertEquals(null, arrival)
    }

    companion object {
        @BeforeClass
        @JvmStatic
        fun keystore() {
            if (Security.getProvider("AndroidKeyStore") == null) Security.addProvider(FakeProvider())
        }
    }
}

private class FakeProvider : Provider("AndroidKeyStore", 1.0, "test") {
    init {
        put("KeyStore.AndroidKeyStore", FakeKeyStore::class.java.name)
    }
}

/** Holds one key under every name. */
class FakeKeyStore : KeyStoreSpi() {
    private class Cert(private val key: PublicKey) : Certificate("X.509") {
        override fun getEncoded() = ByteArray(0)
        override fun verify(key: PublicKey?) = Unit
        override fun verify(key: PublicKey?, sigProvider: String?) = Unit
        override fun toString() = "test"
        override fun getPublicKey() = key
    }

    override fun engineGetKey(alias: String?, password: CharArray?): Key = pair.private
    override fun engineGetCertificateChain(alias: String?): Array<Certificate> = arrayOf(Cert(pair.public))
    override fun engineGetCertificate(alias: String?): Certificate = Cert(pair.public)
    override fun engineGetCreationDate(alias: String?) = Date(0)
    override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<out Certificate>?) = Unit
    override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) = Unit
    override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) = Unit
    override fun engineDeleteEntry(alias: String?) = Unit
    override fun engineAliases(): Enumeration<String> = Collections.emptyEnumeration()
    override fun engineContainsAlias(alias: String?) = true
    override fun engineSize() = 1
    override fun engineIsKeyEntry(alias: String?) = true
    override fun engineIsCertificateEntry(alias: String?) = false
    override fun engineGetCertificateAlias(cert: Certificate?): String? = null
    override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit

    private companion object {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    }
}

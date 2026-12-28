package com.socialreset.app.ui.block

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.socialreset.app.keeper.ChatMessage
import com.socialreset.app.keeper.CheckInState
import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.passes.Pass
import com.socialreset.app.passes.PassSource
import com.socialreset.app.rules.BlockCause
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.social.NoAsking
import com.socialreset.app.testing.CHAT
import com.socialreset.app.ui.crew.Plush
import com.socialreset.app.ui.theme.SocialResetTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val NOW = 1_770_000_000L

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class BlockScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Their file opens in the background, and only on a phone does that end on the main thread. */
    @Before
    fun pictures() = Plush.loadStill(RuntimeEnvironment.getApplication())

    private val calls = mutableListOf<String>()
    private val cause = BlockCause.LimitReached(DailyLimit("Chat", listOf(CHAT), 45), 2700)
    private val closed = BlockUi(CHAT, NOW, Door.Closed(cause, null), passesLeft = 3)
    private val meera = Person("1", "Meera")

    private val cloud = mutableListOf<Boolean>()

    private fun show(ui: BlockUi) = compose.setContent {
        SocialResetTheme {
            BlockScreen(
                ui,
                BlockActions(
                    onHome = { calls += "home" }, onOpenApp = { calls += "app" }, onOpenPeople = { calls += "people" },
                    onCheckIn = { calls += "chat" }, onTakeOffer = { calls += "take" }, onAsk = { calls += "ask ${it.name}" },
                    onEmergency = { calls += "emergency" }, onCloseEmergency = { calls += "close emergency" },
                    onChangedMind = { calls += "changed mind" }, onCancelRequest = { calls += "cancel $it" },
                    onSend = { calls += "send $it" },
                ),
                onCloud = { cloud += it },
            )
        }
    }

    private fun chat(messages: List<ChatMessage> = emptyList(), offer: Int? = null, holdUntil: Long? = null) =
        CheckInState(CHAT, cause, messages, false, offer, holdUntil, null, false, null)

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    private fun expect(vararg expected: String) = compose.runOnIdle { assertEquals(expected.toList(), calls) }

    @Test
    fun `the door says why, and every way out is there`() {
        show(closed)
        compose.onNodeWithText("Chat is used up for today.").assertIsDisplayed()
        compose.onNodeWithText("45 of 45 min. It opens again at midnight.").assertIsDisplayed()
        tap("Check in with Keeper")
        tap("Pair with someone for next time")
        tap("Emergency")
        tap("Leave it")
        expect("chat", "people", "emergency", "home")
    }

    @Test
    fun `back at the door goes home`() {
        show(closed)
        back()
        expect("home")
    }

    @Test
    fun `back in the chat goes home, and so does leaving it`() {
        show(closed.copy(page = BlockPage.Chat, chat = chat()))
        back()
        tap("Leave it")
        expect("home", "home")
    }

    @Test
    fun `the AI question does not block a message, and takes a no`() {
        show(closed.copy(page = BlockPage.Chat, chat = chat()))
        tap("Bored")
        tap("Phone only")
        expect("send Bored")
        assertEquals(listOf(false), cloud)
    }

    @Test
    fun `an answered AI question is not asked again`() {
        show(closed.copy(page = BlockPage.Chat, chat = chat(), keeper = KeeperProfile(cloud = false)))
        compose.onNodeWithText("Use the AI").assertDoesNotExist()
    }

    @Test
    fun `back on the emergency page returns to the door`() {
        show(closed.copy(page = BlockPage.Emergency))
        back()
        expect("close emergency")
    }

    @Test
    fun `a double tap asks once`() {
        show(closed.copy(people = listOf(meera)))
        compose.mainClock.autoAdvance = false
        repeat(2) { compose.onNodeWithText("Ask Meera").performClick() }
        expect("ask Meera")
    }

    @Test
    fun `with several people the user picks one`() {
        show(closed.copy(people = listOf(meera, Person("2", "Kabir"))))
        tap("Ask a person")
        // Robolectric does not deliver touches to the sheet's own window; the click action is the same one.
        compose.onNodeWithText("Kabir").performSemanticsAction(SemanticsActions.OnClick)
        expect("ask Kabir")
    }

    @Test
    fun `waiting can be left or cancelled`() {
        show(closed.copy(people = listOf(meera), request = Request.Waiting("s", meera, NOW - 40, NOW + 860)))
        compose.onNodeWithText("The request ends in 14:20.").assertIsDisplayed()
        tap("Cancel request")
        tap("Leave it")
        expect("cancel s", "home")
    }

    @Test
    fun `declined goes home`() {
        show(closed.copy(people = listOf(meera), request = Request.Declined(meera)))
        compose.onNodeWithText("Meera said not now.").assertIsDisplayed()
        tap("Leave it")
        expect("home")
    }

    @Test
    fun `an offer names minutes and end, and is taken once`() {
        val chat = chat(listOf(ChatMessage(true, "my boss"), ChatMessage(false, "10 minutes.")), offer = 10)
        show(closed.copy(page = BlockPage.Chat, chat = chat))
        compose.onNodeWithText("10 minute Pass", useUnmergedTree = true).assertExists()
        compose.mainClock.autoAdvance = false
        repeat(2) { compose.onNodeWithText("Take 10 minutes").performClick() }
        expect("take")
    }

    @Test
    fun `a hold counts down, takes no messages and leads home or to a person`() {
        val chat = chat(listOf(ChatMessage(true, "bored"), ChatMessage(false, "Wait.")), holdUntil = NOW + 190)
        show(closed.copy(page = BlockPage.Chat, chat = chat, people = listOf(meera)))
        compose.onNodeWithContentDescription("You can check in again in 3:10.", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Reply to Keeper").assertDoesNotExist()
        tap("Ask Meera")
        tap("Leave it")
        expect("ask Meera", "home")
    }

    @Test
    fun `during a hold the door offers no check-in`() {
        show(closed.copy(door = Door.Closed(cause, NOW + 190)))
        compose.onNodeWithText("Chat is on hold.").assertIsDisplayed()
        compose.onNodeWithText("Check in with Keeper").assertDoesNotExist()
        compose.onNodeWithText("You can check in again at", substring = true).assertExists()
    }

    @Test
    fun `danger replaces the pass with help`() {
        val chat = chat(listOf(ChatMessage(true, "x"), ChatMessage(false, "I am here.")), offer = 10)
        show(closed.copy(page = BlockPage.Chat, chat = chat, crisis = true))
        compose.onNodeWithText("Take 10 minutes").assertDoesNotExist()
        compose.onNodeWithText("Call emergency services").assertExists()
        tap("Open all my apps, no questions")
        expect("emergency")
    }

    @Test
    fun `only a live pass opens the app, and it can be given back`() {
        val pass = Pass("p", CHAT.packageName, PassSource.KEEPER, NOW, NOW + 600)
        show(closed.copy(door = Door.Slipped(pass)))
        tap("Open Chat")
        tap("I changed my mind")
        back()
        expect("app", "changed mind", "home")
    }

    @Test
    fun `when nobody may be asked it says until when, and Emergency stays`() {
        show(closed.copy(people = listOf(meera), noAsking = NoAsking(NoAsking.Reason.SPENT, NOW + 3600)))
        compose.onNodeWithText("Ask Meera").assertDoesNotExist()
        compose.onNodeWithText("Your friends have opened enough for today. You can ask again after midnight.").performScrollTo().assertIsDisplayed()
        tap("Emergency")
        expect("emergency")
    }
}

// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.directory

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.directory.DirectoryGroup
import com.github.se.oncompanion.model.directory.DirectoryText
import com.github.se.oncompanion.model.directory.LigueDirectory
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoTextIsClipped
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** Tests of [HelpContactsScreen] and [HelpContactsContent]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HelpContactsScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val entries = LigueDirectory.entries

  /**
   * The clock the page writes times on, as chosen in Settings: 12-hour unless a test changes it.
   */
  private var clock by mutableStateOf(TimeFormatPreference.TWELVE_HOUR)

  private val formats
    get() = DateTimeFormats(Locale.ENGLISH, "d MMM uuuu", false, timeChoice = clock)

  private fun setContent(onBack: () -> Unit = {}, onCall: (String) -> Unit = {}) =
      compose.setContent {
        CompositionLocalProvider(LocalDateTimeFormats provides formats) {
          OncompanionTheme { HelpContactsContent(entries, onBack, onCall) }
        }
      }

  @Test
  fun everyEntryShows_inItsGroup_emergenciesFirst_withCallOnlyWhenItHasANumber() {
    setContent()
    // Offline from the first visit: nothing is loaded, the list is in the app
    val tops =
        DirectoryGroup.entries.map {
          compose
              .onNodeWithTag(C.Tag.helpContactsGroup(it.name))
              .fetchSemanticsNode()
              .positionInRoot
              .y
        }
    assertEquals(tops.sorted(), tops)
    for (entry in entries) {
      compose.onNodeWithTag(C.Tag.helpContactsEntry(entry.id)).performScrollTo().assertIsDisplayed()
      val calls = compose.onAllNodesWithTag(C.Tag.helpContactsCall(entry.id)).fetchSemanticsNodes()
      assertEquals(entry.id, if (entry.phone == null) 0 else 1, calls.size)
    }
    compose.onNodeWithText("In an emergency").assertExists()
    compose.onNodeWithText("Checked on", substring = true).performScrollTo().assertIsDisplayed()
  }

  @Test
  fun eachCard_showsExactlyItsEntrysDetails_inOrder_insideItsGroup() {
    setContent()
    val context = compose.activity
    for (entry in entries) {
      val tag = C.Tag.helpContactsEntry(entry.id)
      compose
          .onNode(
              hasTestTag(tag) and
                  hasAnyAncestor(hasTestTag(C.Tag.helpContactsGroup(entry.group.name)))
          )
          .assertExists()
      fun DirectoryText.shown() =
          context.getString(text, *times.map { formats.time(it) }.toTypedArray())
      // Every optional detail that is missing shows nothing, not an empty line
      val expected =
          listOfNotNull(
              context.getString(entry.name),
              context.getString(entry.purpose),
              entry.phone?.let { phone ->
                entry.phoneNote?.let {
                  context.getString(R.string.help_contacts_phone_note, phone, it.shown())
                } ?: phone
              },
              entry.email,
              entry.address,
              entry.hours?.shown(),
              entry.phone?.let { context.getString(R.string.help_contacts_call, it) },
          )
      assertEquals(entry.id, expected, textsUnder(tag))
    }
  }

  @Test
  fun timesFollowTheClockChosenInSettings() {
    setContent()
    val cases =
        listOf(
            TimeFormatPreference.TWELVE_HOUR to
                listOf(
                    "Mon to Fri, 9:00 AM to 5:30 PM",
                    "In English: 0800 143 000, 6:00 PM to 11:00 PM",
                ),
            TimeFormatPreference.TWENTY_FOUR_HOUR to
                listOf("Mon to Fri, 09:00 to 17:30", "In English: 0800 143 000, 18:00 to 23:00"),
        )
    for ((choice, texts) in cases) {
      clock = choice
      val (ligue, english) = texts
      compose.onNodeWithText(ligue, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
      compose.onNodeWithText(english, substring = true, useUnmergedTree = true).assertExists()
    }
  }

  @Test
  fun callGivesTheEntrysNumber_andBackLeaves() {
    val called = mutableListOf<String>()
    var backs = 0
    setContent(onBack = { backs++ }, onCall = { called += it })
    for (id in listOf("ambulance", "ligue-genevoise", "infocancer")) {
      compose.onNodeWithTag(C.Tag.helpContactsCall(id)).performScrollTo().performClick()
    }
    assertEquals(listOf("144", "022 322 13 33", "0800 11 88 11"), called)
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    assertEquals(1, backs)
  }

  @Test
  fun callOpensThePhoneApp_withTheNumberFilledIn_andWithoutOneSaysSo() {
    compose.setContent { OncompanionTheme { HelpContactsScreen(onBack = {}) } }
    val activity = shadowOf(compose.activity)
    compose
        .onNodeWithTag(C.Tag.helpContactsCall("ligue-genevoise"))
        .performScrollTo()
        .performClick()
    val dial = activity.nextStartedActivity
    assertEquals(Intent.ACTION_DIAL, dial.action)
    assertEquals("tel:0223221333", dial.data.toString())

    // A tablet without a phone app: the page stays and says why nothing opened
    shadowOf(compose.activity.application).checkActivities(true)
    compose.onNodeWithTag(C.Tag.helpContactsCall("ambulance")).performScrollTo().performClick()
    assertNull(activity.nextStartedActivity)
    assertEquals(
        "This device has no phone app. Call the number from another phone.",
        ShadowToast.getTextOfLatestToast(),
    )
    compose.onNodeWithTag(C.Tag.help_contacts_screen).assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onlyTheEmergencyNumbersCall_isFilled_hugsDepartmentLineIsTonal() {
    lateinit var colors: ColorScheme
    compose.setContent {
      OncompanionTheme {
        colors = MaterialTheme.colorScheme
        HelpContactsContent(entries, {}, {})
      }
    }
    val filled = listOf("ambulance", "tox-info", "main-tendue")
    for (entry in entries.filter { it.phone != null }) {
      val call = compose.onNodeWithTag(C.Tag.helpContactsCall(entry.id)).performScrollTo()
      val expected = if (entry.id in filled) colors.primary else colors.primaryContainer
      // Left of the label, inside the rounded end
      assertSameColor(entry.id, expected, call.colorAt(10.dp, 28.dp))
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeAt200Percent_keepsEveryCallAndBackReachable() = checkLargeText()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun portraitAt200Percent_keepsEveryCallAndBackReachable() = checkLargeText()

  /** The texts under the node tagged [tag], in the order they are drawn. */
  private fun textsUnder(tag: String): List<String> {
    fun texts(node: SemanticsNode): List<String> =
        node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } +
            node.children.flatMap(::texts)
    return texts(compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode())
  }

  private fun checkLargeText() {
    compose.setContent {
      OncompanionTheme {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
          HelpContactsContent(entries, {}, {})
        }
      }
    }
    for (entry in entries.filter { it.phone != null }) {
      compose
          .onNodeWithTag(C.Tag.helpContactsCall(entry.id))
          .performScrollTo()
          .assertIsFullyVisible()
    }
    compose.assertNoTextIsClipped()
    compose.onNodeWithTag(C.Tag.settings_back).assertIsFullyVisible()
  }
}

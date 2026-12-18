// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.notification

import android.content.Context
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.notification.CircleItem
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [CircleSheetScreen]. */
@RunWith(AndroidJUnit4::class)
class CircleSheetScreenTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  private val today = LocalDate.of(2026, 10, 3)

  private fun prescription(
      id: String,
      prescribedBy: String? = "Dr. Martin",
      confirmation: PrescriptionConfirmation = PrescriptionConfirmation.PENDING,
  ) =
      Prescription(
          id = id,
          prescribedBy = prescribedBy,
          prescribedOn = today,
          medications =
              listOf("Ondansetron", "Dexamethasone").mapIndexed { i, name ->
                Medication(id = "$id-$i", prescriptionId = id, name = name, startDate = today)
              },
          confirmation = confirmation,
      )

  private fun card(
      itemId: String,
      time: LocalTime,
      prescription: Prescription?,
      by: String = "Marc",
  ) =
      CircleCard(
          CircleNotification(
              kind = NotificationKind.PRESCRIPTION_ADDED,
              itemId = itemId,
              actorUid = by.lowercase(),
              actorFirstName = by,
              createdAt = Instant.EPOCH,
          ),
          time,
          prescription?.let(CircleItem::OfPrescription),
      )

  private fun id(itemId: String) =
      CircleNotification.idOf(NotificationKind.PRESCRIPTION_ADDED, itemId)

  private val circle =
      CircleSheetUiState.Circle(
          joined = listOf("Marc", "Sophie"),
          invited = listOf("Julie"),
          today = today,
          days =
              listOf(
                  CircleDay(today, listOf(card("p1", LocalTime.of(8, 5), prescription("p1")))),
                  CircleDay(
                      today.minusDays(1),
                      listOf(
                          card(
                              "p2",
                              LocalTime.of(18, 30),
                              prescription("p2", null, PrescriptionConfirmation.CONFIRMED),
                              by = "Sophie",
                          ),
                          card(
                              "p4",
                              LocalTime.of(12, 0),
                              prescription("p4", "Dr. Leroy", PrescriptionConfirmation.REJECTED),
                          ),
                          card("p3", LocalTime.of(9, 0), null),
                      ),
                  ),
              ),
      )

  private var managed = 0
  private var added = 0
  private var retried = 0
  private val opened = mutableListOf<String>()
  private val cleared = mutableListOf<List<CircleNotification>>()

  private var shown: CircleSheetUiState by mutableStateOf(CircleSheetUiState.Loading)
  private var contentSet = false

  /** Shows [state]; the content is set once per test, as the test rule allows. */
  private fun show(state: CircleSheetUiState) {
    shown = state
    if (contentSet) return
    contentSet = true
    compose.setContent {
      OncompanionTheme {
        CircleSheetContent(
            uiState = shown,
            onManage = { managed++ },
            onAddSomeone = { added++ },
            onOpen = { opened += it },
            onRetry = { retried++ },
            onClear = { cleared += it },
        )
      }
    }
  }

  @Test
  fun loading_showsTheTitleAndTheProgress() {
    show(CircleSheetUiState.Loading)
    compose.onNodeWithText(string(R.string.circle_sheet_title)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.circle_sheet_loading).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.circle_sheet_manage).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.circle_sheet_error).assertDoesNotExist()
  }

  @Test
  fun error_saysSo_andRetryCallsBack() {
    show(CircleSheetUiState.Error)
    compose.onNodeWithText(string(R.string.circle_sheet_title)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.care_circle_error)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.circle_sheet_retry).performClick()
    assertEquals(1, retried)
  }

  @Test
  fun nobodyYet_explains_andAddsSomeone_withoutManage() {
    show(CircleSheetUiState.NobodyYet)
    compose.onNodeWithText(string(R.string.care_circle_empty_title)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.circle_sheet_nobody_message)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.circle_sheet_manage).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.circle_sheet_add_someone).performScrollTo().performClick()
    assertEquals(1, added)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun nobodyYet_drawsTheEmptySeats() {
    var outline = Color.Unspecified
    compose.setContent {
      OncompanionTheme {
        outline = MaterialTheme.colorScheme.outline
        CircleSheetContent(CircleSheetUiState.NobodyYet, {}, {}, {}, {}, onClear = {})
      }
    }
    // Only the seats are captured: their dashes are the only outline-colored pixels there
    val pixels = compose.onNodeWithTag(C.Tag.circle_sheet_seats).captureToImage().toPixelMap()
    val drawn =
        (0 until pixels.height).sumOf { y ->
          (0 until pixels.width).count { x ->
            val c = pixels[x, y]
            abs(c.red - outline.red) + abs(c.green - outline.green) + abs(c.blue - outline.blue) <
                0.1f
          }
        }
    assertTrue("the empty seats are drawn", drawn > 0)
  }

  @Test
  @Config(qualifiers = "night")
  fun atNight_theTitleAndTheDays_areLightOnTheDarkStone() {
    var onSurface = Color.Unspecified
    compose.setContent {
      OncompanionTheme {
        onSurface = MaterialTheme.colorScheme.onSurface
        CircleSheetContent(circle, {}, {}, {}, {}, onClear = {})
      }
    }
    for (heading in listOf(R.string.circle_sheet_title, R.string.circle_sheet_today)) {
      val color = compose.onNodeWithText(string(heading)).textLayout().layoutInput.style.color
      assertEquals(string(heading), onSurface, color)
    }
  }

  @Test
  fun circle_namesItsMembersAndInvitations_andManageCallsBack() {
    val cases =
        listOf(
            circle to "Marc, Sophie · Julie invited",
            circle.copy(invited = emptyList()) to "Marc, Sophie",
            circle.copy(joined = emptyList()) to "Julie invited",
        )
    for ((state, line) in cases) {
      show(state)
      compose.onNodeWithText(string(R.string.circle_sheet_title)).assertIsDisplayed()
      compose.onNodeWithTag(C.Tag.circle_sheet_members).assertTextEquals(line)
    }
    // TalkBack says what it manages, as "Manage" alone could be anything
    compose
        .onNodeWithTag(C.Tag.circle_sheet_manage)
        .assert(hasContentDescription(string(R.string.circle_sheet_manage_description)))
        .assertHeightIsAtLeast(48.dp)
        .performClick()
    assertEquals(1, managed)

    // Everyone left, but what they did stays: no names line, the cards still show
    show(circle.copy(joined = emptyList(), invited = emptyList()))
    compose.onNodeWithTag(C.Tag.circle_sheet_members).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.circleSheetCard(id("p1"))).assertIsDisplayed()
  }

  @Test
  fun circle_showsEachDayAndItsCards_inOrder_andACardsLinkCallsBack() {
    show(circle)

    compose.onNodeWithTag(C.Tag.circle_sheet_nothing_today).assertDoesNotExist()
    // Today, its card, then Yesterday and its cards, newest first: each card's state is the card's
    val tops =
        listOf(
                compose.onNodeWithText(string(R.string.circle_sheet_today)),
                compose.onNodeWithTag(C.Tag.circleSheetCard(id("p1"))),
                compose.onNodeWithText(string(R.string.circle_sheet_yesterday)),
                compose.onNodeWithTag(C.Tag.circleSheetCard(id("p2"))),
                compose.onNodeWithTag(C.Tag.circleSheetCard(id("p4"))),
                compose.onNodeWithTag(C.Tag.circleSheetCard(id("p3"))),
            )
            .map { it.fetchSemanticsNode().boundsInRoot.top }
    assertEquals(tops.sorted(), tops)
    assertEquals(tops.size, tops.distinct().size)
    // TalkBack can jump between the title and the days
    for (heading in listOf(R.string.circle_sheet_title, R.string.circle_sheet_today)) {
      compose
          .onNodeWithText(string(heading))
          .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }
    // A card's link reaches whoever shows the sheet, with the route the card picked
    compose.onNodeWithTag(C.Tag.circleSheetOpen(id("p1"))).performClick()
    assertEquals(listOf(Screen.prescriptionEdit("p1")), opened)
  }

  @Test
  fun nothingToday_saysSo_aboveTheLastDays() {
    val cases =
        listOf(
            circle.copy(days = circle.days.drop(1)),
            circle.copy(days = emptyList()),
        )
    for (state in cases) {
      show(state)
      compose.onNodeWithText(string(R.string.circle_sheet_nothing_today)).assertIsDisplayed()
      compose.onNodeWithText(string(R.string.circle_sheet_today)).assertDoesNotExist()
    }
  }

  @Test
  fun anOlderDay_isNamedByItsDate() {
    val older = today.minusDays(3)
    show(circle.copy(days = listOf(CircleDay(older, circle.days[0].cards))))
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "yMMMd")
    compose
        .onNodeWithText(older.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())))
        .assertIsDisplayed()
  }

  /** A note long enough to wrap on every screen. */
  private val note =
      Note(
          id = "note-1",
          text =
              "Thinking of you today. I'll bring the soup on Thursday, and we can walk by the " +
                  "lake if you feel up to it",
          senderUid = "marc",
      )

  /**
   * One card of each kind, the appointment with a long place and a long note, as their open actions
   * are tested.
   */
  private val everyKind =
      circle.copy(
          days =
              listOf(
                  CircleDay(
                      today,
                      listOf(
                          card("p1", LocalTime.of(8, 5), prescription("p1")),
                          itemCard(
                              NotificationKind.SYMPTOM_LOGGED,
                              "sym-1",
                              CircleItem.OfSymptom(
                                  SymptomEntry(
                                      id = "sym-1",
                                      types = listOf(SymptomType.NAUSEA, SymptomType.FATIGUE),
                                      occurredAt = Instant.EPOCH,
                                      strengths = mapOf(SymptomType.NAUSEA to 3),
                                  )
                              ),
                          ),
                          itemCard(
                              NotificationKind.APPOINTMENT_ADDED,
                              "appt-1",
                              CircleItem.OfAppointment(
                                  Appointment(
                                      id = "appt-1",
                                      title = "Blood test before the second chemotherapy cycle",
                                      scheduledAt = Instant.EPOCH,
                                      type = AppointmentType.CONSULTATION,
                                      location =
                                          "Geneva University Hospitals, oncology day unit, " +
                                              "building C, ground floor",
                                  )
                              ),
                          ),
                          itemCard(
                              NotificationKind.EVENT_CONFIRMED,
                              "yoga",
                              CircleItem.OfEvent(
                                  Event(
                                      id = "yoga",
                                      title = "Gentle yoga for patients",
                                      place = "Wellness center",
                                      startDateTime = today.plusDays(7).atTime(10, 0),
                                      summary = "Yoga",
                                      description = "Gentle yoga",
                                  )
                              ),
                          ),
                          itemCard(NotificationKind.NOTE_SENT, note.id, CircleItem.OfNote(note)),
                      ),
                  )
              )
      )

  /** Sophie's card of [kind] about [itemId], showing [item]. */
  private fun itemCard(kind: NotificationKind, itemId: String, item: CircleItem) =
      CircleCard(
          CircleNotification(
              kind = kind,
              itemId = itemId,
              actorUid = "sophie",
              actorFirstName = "Sophie",
              createdAt = Instant.EPOCH,
          ),
          LocalTime.of(9, 30),
          item,
      )

  /** The open action of every card in [everyKind]. */
  private val everyOpenAction =
      listOf(
          NotificationKind.PRESCRIPTION_ADDED to "p1",
          NotificationKind.SYMPTOM_LOGGED to "sym-1",
          NotificationKind.APPOINTMENT_ADDED to "appt-1",
          NotificationKind.EVENT_CONFIRMED to "yoga",
      )

  /** Text of each kind's item in [everyKind], which must wrap rather than be cut. */
  private val everyItemLine =
      listOf(
          "Fatigue",
          "Blood test before the second chemotherapy cycle",
          "building C, ground floor",
          "Gentle yoga for patients",
          "walk by the lake",
      )

  /**
   * Every kind's open action and ✕, the text of its item, and "Clear all" can be reached and are
   * whole.
   */
  private fun assertEveryKindIsWhole() {
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all).performScrollTo().assertIsFullyVisible()
    for (card in everyKind.days.flatMap { it.cards }) {
      compose
          .onNodeWithTag(C.Tag.circleSheetClear(card.notification.id))
          .performScrollTo()
          .assertIsFullyVisible()
    }
    for ((kind, itemId) in everyOpenAction) {
      compose
          .onNodeWithTag(C.Tag.circleSheetOpen(CircleNotification.idOf(kind, itemId)))
          .performScrollTo()
          .assertIsFullyVisible()
    }
    for (line in everyItemLine) {
      val text = compose.onNodeWithText(line, substring = true, useUnmergedTree = true)
      text.performScrollTo().assertIsFullyVisible()
      // Wrapped, never cut: no line ends in an ellipsis, and the text isn't taller than its room
      val layout = text.textLayout()
      val cut = layout.didOverflowHeight || (0 until layout.lineCount).any(layout::isLineEllipsized)
      assertFalse("\"$line\" is cut", cut)
    }
  }

  @Test
  // Real text widths: the default graphics mode measures text as almost 0 wide
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_everyActionCanBeReachedWhole() {
    show(everyKind)
    compose.onNodeWithTag(C.Tag.circle_sheet_manage).assertIsFullyVisible()
    assertEveryKindIsWhole()
    show(CircleSheetUiState.NobodyYet)
    compose.onNodeWithTag(C.Tag.circle_sheet_add_someone).performScrollTo().assertIsFullyVisible()
  }

  @Test
  // The sheet is a dialog: also on the smallest phone held sideways
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscape_everyActionCanBeReachedWhole() {
    show(everyKind)
    compose.onNodeWithTag(C.Tag.circle_sheet_manage).performScrollTo().assertIsFullyVisible()
    assertEveryKindIsWhole()
    show(CircleSheetUiState.NobodyYet)
    compose.onNodeWithTag(C.Tag.circle_sheet_add_someone).performScrollTo().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
  fun largestFont_onASmallPhone_keepsEveryActionReachable() {
    show(everyKind)
    // Above the cards, it stays in view however far they scroll
    compose.onNodeWithTag(C.Tag.circle_sheet_manage).assertIsFullyVisible()
    assertEveryKindIsWhole()
    compose.onNodeWithTag(C.Tag.circle_sheet_manage).assertIsFullyVisible()
  }

  /**
   * A ViewModel reading Marc's circle, with one prescription he added a minute before [now], on a
   * [clock] reading [now] unless given.
   */
  private fun seededViewModel(
      now: Instant = today.atTime(9, 30).atZone(ZoneId.systemDefault()).toInstant(),
      clock: Clock = Clock.fixed(now, ZoneId.systemDefault()),
      medications: FakeMedicationRepository = FakeMedicationRepository(),
  ) =
      circleSheetViewModel(
          now,
          clock,
          added = listOf(prescription("p1")),
          medications = medications,
      )

  @Test
  fun aFailedRead_saysSo_andRetryReadsAgain() {
    val medications = FakeMedicationRepository().apply { readError = IOException("refused") }
    val vm = seededViewModel(medications = medications)
    compose.setContent {
      OncompanionTheme { CircleSheetScreen(vm, onManage = {}, onAddSomeone = {}, onOpen = {}) }
    }
    compose.onNodeWithTag(C.Tag.circle_sheet_error).assertIsDisplayed()

    medications.readError = null
    compose.onNodeWithTag(C.Tag.circle_sheet_retry).performClick()
    compose.onNodeWithText(string(R.string.circle_sheet_to_confirm)).assertIsDisplayed()
  }

  @Test
  fun shownAgainAfterMidnight_todaysCardsMoveToYesterday() {
    val evening = today.atTime(23, 0).atZone(ZoneId.systemDefault()).toInstant()
    var time = evening
    val movingClock =
        object : Clock() {
          override fun getZone(): ZoneId = ZoneId.systemDefault()

          override fun withZone(zone: ZoneId?) = this

          override fun instant() = time
        }
    val vm = seededViewModel(now = evening, clock = movingClock)
    // The phone slept past midnight before the sheet is shown again
    time = today.plusDays(1).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant()

    compose.setContent {
      OncompanionTheme { CircleSheetScreen(vm, onManage = {}, onAddSomeone = {}, onOpen = {}) }
    }

    compose.onNodeWithText(string(R.string.circle_sheet_yesterday)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.circle_sheet_nothing_today)).assertIsDisplayed()
  }

  @Test
  fun sheet_opensOverTheScreen_withWhatTheViewModelReads_andBackClosesIt() {
    var dismissed = 0
    val vm = seededViewModel()
    compose.setContent {
      OncompanionTheme {
        CircleSheet(
            vm,
            onDismiss = { dismissed++ },
            onManage = {},
            onAddSomeone = {},
            onOpen = {},
        )
      }
    }
    compose.onNodeWithTag(C.Tag.circle_sheet).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.circle_sheet_to_confirm)).assertIsDisplayed()

    Espresso.pressBack()
    compose.waitForIdle()
    assertEquals(1, dismissed)
  }

  @Test
  fun theSheetOnScreen_marksWhatItShowsSeen_soTheButtonLosesItsDot() {
    val vm = seededViewModel()
    compose.waitForIdle()
    // Read with the sheet closed: Marc's prescription is new
    assertNotNull(vm.uiState.value.circleButton.newsKey)

    compose.setContent {
      OncompanionTheme { CircleSheetScreen(vm, onManage = {}, onAddSomeone = {}, onOpen = {}) }
    }

    compose.onNodeWithText(string(R.string.circle_sheet_to_confirm)).assertIsDisplayed()
    compose.waitUntil { vm.uiState.value.circleButton.newsKey == null }
  }

  @Test
  fun screen_readsTheViewModelAgain_afterRotation() {
    val nausea =
        SymptomEntry(
            id = "sym-1",
            types = listOf(SymptomType.NAUSEA),
            occurredAt = Instant.EPOCH,
            strengths = mapOf(SymptomType.NAUSEA to 3),
        )
    val vm =
        circleSheetViewModel(
            today.atTime(9, 30).atZone(ZoneId.systemDefault()).toInstant(),
            added = listOf(prescription("p1")),
            logged = listOf(nausea),
            sent = listOf(note),
        )
    val content = {
      compose.activity.setContent {
        OncompanionTheme { CircleSheetScreen(vm, onManage = {}, onAddSomeone = {}, onOpen = {}) }
      }
    }
    content()
    compose.onNodeWithText(string(R.string.circle_sheet_to_confirm)).assertIsDisplayed()

    compose.activityRule.scenario.recreate()
    content()
    compose.onNodeWithText("Marc").assertIsDisplayed()
    compose.onNodeWithText("Dr. Martin").assertIsDisplayed()
    // A symptom's card too, with the row that opens it
    compose.onNodeWithText("Nausea", substring = true).performScrollTo().assertIsDisplayed()
    compose
        .onNodeWithTag(
            C.Tag.circleSheetOpen(CircleNotification.idOf(NotificationKind.SYMPTOM_LOGGED, "sym-1"))
        )
        .assertExists()
    // And a note, whole
    compose.onNodeWithText(note.text).performScrollTo().assertIsDisplayed()
  }

  /** All the notifications [state] shows, as "Clear all" clears them. */
  private fun shownIn(state: CircleSheetUiState.Circle) =
      state.days.flatMap { day -> day.cards.map { it.notification } }

  @Test
  fun eachCard_hasAClearButton_namedForTalkBack_thatClearsThatCardAlone() {
    show(circle)
    val p1 = circle.days[0].cards.single().notification
    // The card's line of who and when, in the phone's time format
    val who =
        compose
            .onNode(
                hasText("Marc · ", substring = true) and
                    hasAnyAncestor(hasTestTag(C.Tag.circleSheetCard(p1.id))),
                useUnmergedTree = true,
            )
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .single()
            .text
    compose
        .onNodeWithTag(C.Tag.circleSheetClear(p1.id))
        // Without a swipe, and named after the card, as every card has one
        .assert(hasContentDescription(string(R.string.circle_sheet_clear_one, who)))
        .assertHeightIsAtLeast(48.dp)
        .performClick()
    assertEquals(listOf(listOf(p1)), cleared)
  }

  @Test
  fun clearAll_isOnTheFirstDayOnly_asksFirst_andClearsTheCardsShown() {
    show(circle)
    compose.onAllNodesWithText(string(R.string.circle_sheet_clear_all)).assertCountEquals(1)
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all).assertHeightIsAtLeast(48.dp).performClick()
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_dialog).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.circle_sheet_clear_all_title)).assertIsDisplayed()

    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_cancel).performClick()
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_dialog).assertDoesNotExist()
    assertTrue("cancel clears nothing", cleared.isEmpty())

    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all).performClick()
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_confirm).performClick()
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_dialog).assertDoesNotExist()
    assertEquals(listOf(shownIn(circle)), cleared)
  }

  @Test
  fun theClearButton_isCenteredOnTheLineOfWhoAndWhen() {
    assertTheClearButtonIsOnItsLine()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(fontScale = 2f)
  fun theClearButton_staysOnTheLineOfWhoAndWhen_atTheLargestFont() {
    assertTheClearButtonIsOnItsLine()
  }

  private fun assertTheClearButtonIsOnItsLine() {
    show(circle)
    val p1 = circle.days[0].cards.single().notification
    val button = compose.onNodeWithTag(C.Tag.circleSheetClear(p1.id)).getBoundsInRoot()
    val text =
        compose.onNode(
            hasText("Marc · ", substring = true) and
                hasAnyAncestor(hasTestTag(C.Tag.circleSheetCard(p1.id))),
            useUnmergedTree = true,
        )
    // Its first line: at a large font, the text wraps
    val layout = text.textLayout()
    val firstLine =
        with(compose.density) { ((layout.getLineTop(0) + layout.getLineBottom(0)) / 2).toDp() }
    val lineCenter = text.getBoundsInRoot().top + firstLine
    val buttonCenter = (button.top + button.bottom) / 2
    assertTrue(
        "the ✕ is centered on its line: $buttonCenter, $lineCenter",
        abs((buttonCenter - lineCenter).value) <= 2f,
    )
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w320dp-h640dp-xhdpi")
  fun onANarrowPhone_theLineOfWhoAndWhen_endsBeforeItsClearButton() {
    assertTheLineOfWhoAndWhenEndsBeforeTheClearButton()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
  fun onANarrowPhone_atTheLargestFont_theLineOfWhoAndWhen_endsBeforeItsClearButton() {
    assertTheLineOfWhoAndWhenEndsBeforeTheClearButton()
  }

  private fun assertTheLineOfWhoAndWhenEndsBeforeTheClearButton() {
    show(circle)
    val p1 = circle.days[0].cards.single().notification
    compose.onNodeWithTag(C.Tag.circleSheetCard(p1.id)).performScrollTo()
    val button = compose.onNodeWithTag(C.Tag.circleSheetClear(p1.id)).getBoundsInRoot()
    val line =
        compose
            .onNode(
                hasText("Marc · ", substring = true) and
                    hasAnyAncestor(hasTestTag(C.Tag.circleSheetCard(p1.id))),
                useUnmergedTree = true,
            )
            .getBoundsInRoot()
    assertTrue(
        "the line ends before the ✕: ${line.right}, ${button.left}",
        line.right <= button.left,
    )
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_theClearAllDialog_showsBothButtonsWhole() {
    assertTheClearAllDialogShowsBothButtonsWhole()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscape_theClearAllDialog_showsBothButtonsWhole() {
    assertTheClearAllDialogShowsBothButtonsWhole()
  }

  private fun assertTheClearAllDialogShowsBothButtonsWhole() {
    show(circle)
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_confirm).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_cancel).assertIsFullyVisible()
  }

  /**
   * Clears Alex's three cards one by one with their ✕, down to the last: each leaves at once, and
   * the sheet then says nothing new arrived today.
   */
  private fun clearEveryCardDownToTheLast() {
    val ids = listOf("p1", "p2", "p3")
    val vm =
        circleSheetViewModel(
            today.atTime(9, 30).atZone(ZoneId.systemDefault()).toInstant(),
            added = ids.map { prescription(it) },
        )
    compose.setContent {
      OncompanionTheme { CircleSheetScreen(vm, onManage = {}, onAddSomeone = {}, onOpen = {}) }
    }
    for ((cleared, itemId) in ids.withIndex()) {
      compose.onNodeWithTag(C.Tag.circleSheetClear(id(itemId))).performScrollTo().performClick()
      compose.onNodeWithTag(C.Tag.circleSheetCard(id(itemId))).assertDoesNotExist()
      for (left in ids.drop(cleared + 1)) {
        compose.onNodeWithTag(C.Tag.circleSheetCard(id(left))).assertExists()
      }
    }
    compose.onNodeWithTag(C.Tag.circle_sheet_nothing_today).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all).assertDoesNotExist()
  }

  @Test
  fun everyCard_canBeCleared_downToTheLast() {
    clearEveryCardDownToTheLast()
  }

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun sideways_everyCard_canBeCleared_downToTheLast() {
    clearEveryCardDownToTheLast()
  }

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun sideways_clearAll_clearsEveryCard() {
    val vm =
        circleSheetViewModel(
            today.atTime(9, 30).atZone(ZoneId.systemDefault()).toInstant(),
            added = listOf(prescription("p1"), prescription("p2")),
        )
    compose.setContent {
      OncompanionTheme { CircleSheetScreen(vm, onManage = {}, onAddSomeone = {}, onOpen = {}) }
    }
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_confirm).performClick()
    compose.onNodeWithTag(C.Tag.circleSheetCard(id("p1"))).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.circleSheetCard(id("p2"))).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.circle_sheet_nothing_today).assertExists()
  }

  @Test
  fun clearAll_clearsOnlyTheCardsShownWhenItAsked_notOneArrivingDuringTheDialog() {
    show(circle)
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all).performClick()
    // While the dialog is open, Sophie adds a prescription; one shown before has gone
    val arriving = card("p9", LocalTime.of(9, 20), prescription("p9"), by = "Sophie")
    val today = circle.days[0]
    val gone = circle.days[1].cards.last()
    show(
        circle.copy(
            days =
                listOf(
                    today.copy(cards = listOf(arriving) + today.cards),
                    circle.days[1].copy(cards = circle.days[1].cards - gone),
                )
        )
    )

    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_confirm).performClick()

    assertEquals(listOf(shownIn(circle) - gone.notification), cleared)
  }

  @Test
  fun theClearAllDialog_staysOpenWhenThePhoneTurns() {
    val restoration = StateRestorationTester(compose)
    restoration.setContent {
      OncompanionTheme { CircleSheetContent(circle, {}, {}, {}, {}, onClear = { cleared += it }) }
    }
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all).performClick()

    restoration.emulateSavedInstanceStateRestore()

    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_dialog).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.circle_sheet_clear_all_confirm).performClick()
    assertEquals(listOf(shownIn(circle)), cleared)
  }
}

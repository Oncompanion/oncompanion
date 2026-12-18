// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.notification

import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.notification.CircleItem
import com.github.se.oncompanion.domain.notification.ObserveCircleItems
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleMemberDetails
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.note.FakeNoteRepository
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.ClearedNotifications
import com.github.se.oncompanion.model.notification.ClearedNotificationsInMemory
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.carecircle.CareCircleButtonState
import com.github.se.oncompanion.ui.common.BoatTone
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tests of [CircleSheetViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class CircleSheetViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val zurich = ZoneId.of("Europe/Zurich")
  private val today = LocalDate.of(2026, 10, 3)
  /** Saturday 3 October 2026 at 09:30 in Zurich. */
  private val now = at(today, 9, 30)
  private val clock = Clock.fixed(now, zurich)
  private val uid = "alex"

  private val notifications = FakeNotificationRepository(clock = { now })
  private val circle = FakeCareCircleRepository()
  private val invites = FakeCareCircleInviteRepository()
  private val medications = FakeMedicationRepository()
  private val symptoms = FakeSymptomRepository(clock = { now })
  private val appointments = FakeAppointmentRepository()
  private val notes = FakeNoteRepository()
  private val note = Note(id = "note-1", text = "Thinking of you today", senderUid = "marc")
  private val yoga =
      Event(
          id = "yoga",
          title = "Gentle yoga for patients",
          place = "Wellness center",
          startDateTime = LocalDateTime.of(today.plusDays(7), LocalTime.of(10, 0)),
          summary = "Yoga",
          description = "Gentle yoga",
      )
  private lateinit var auth: FakeAuthRepository

  private fun at(date: LocalDate, hour: Int, minute: Int): Instant =
      date.atTime(hour, minute).atZone(zurich).toInstant()

  private fun member(uid: String, firstName: String) = CareCircleMember(uid, firstName)

  private fun invite(code: String, firstName: String, createdAt: Instant) =
      CareCircleInvite(
          inviteCode = code,
          ownerUid = uid,
          ownerFirstName = "Alex",
          details = CareCircleMemberDetails(firstName),
          createdAt = createdAt,
      )

  private fun prescription(
      id: String,
      confirmation: PrescriptionConfirmation = PrescriptionConfirmation.PENDING,
  ) =
      Prescription(
          id = id,
          prescribedBy = "Dr. Martin",
          prescribedOn = today,
          medications =
              listOf(
                  Medication(
                      id = "m-$id",
                      prescriptionId = id,
                      name = "Ondansetron",
                      startDate = today,
                  )
              ),
          addedBy = "marc",
          addedByName = "Marc",
          confirmation = confirmation,
      )

  private fun added(itemId: String, at: Instant, seen: Boolean = false, by: String = "Marc") =
      CircleNotification(
          kind = NotificationKind.PRESCRIPTION_ADDED,
          itemId = itemId,
          actorUid = by.lowercase(),
          actorFirstName = by,
          createdAt = at,
          seen = seen,
      )

  private val created = mutableListOf<CircleSheetViewModel>()
  private val cleared = ClearedNotificationsInMemory()

  private fun viewModel(clock: Clock = this.clock) =
      CircleSheetViewModel(
              notificationRepository = notifications,
              careCircleRepository = circle,
              inviteRepository = invites,
              items =
                  ObserveCircleItems(
                      medications,
                      symptoms,
                      appointments,
                      FakeEventRepository(events = listOf(yoga)),
                      notes,
                  ),
              authRepository = auth,
              cleared = cleared,
              clock = clock,
          )
          .also { created += it }

  /**
   * Runs [test] on virtual time, then stops the ViewModels it created: one following the day waits
   * for the next midnight forever, so the test would never run out of work. They are stopped even
   * when the test fails, or the failure would hang instead of being reported.
   */
  private fun runViewModelTest(test: suspend TestScope.() -> Unit) =
      runTest(dispatcher) {
        try {
          test()
        } finally {
          created.forEach { it.viewModelScope.cancel() }
        }
      }

  /** The prescription a card shows, `null` when it shows another kind or a gone one. */
  private val CircleCard.prescription: Prescription?
    get() = (item as? CircleItem.OfPrescription)?.prescription

  private val CircleSheetViewModel.circleState: CircleSheetUiState.Circle
    get() = uiState.value as CircleSheetUiState.Circle

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    auth = FakeAuthRepository(onSignIn = { AuthUser(uid = it) })
    runBlocking { auth.signInWithGoogle(uid) }
    circle.setMembers(uid, listOf(member("marc", "Marc"), member("sophie", "Sophie")))
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun startsLoading_thenShowsTheCircle_withItsNotificationsByDay_newestFirst() = runViewModelTest {
    medications.seed(uid, prescription("p1"))
    medications.seed(uid, prescription("p2"))
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    notifications.deliver(uid, added("p2", at(today.minusDays(1), 18, 30), by = "Sophie"))
    notifications.deliver(uid, added("p3", at(today, 7, 50), by = "Sophie"))
    val vm = viewModel()
    assertEquals(CircleSheetUiState.Loading, vm.uiState.value)

    runCurrent()

    val state = vm.circleState
    assertEquals(listOf("Marc", "Sophie"), state.joined)
    assertEquals(today, state.today)
    assertEquals(listOf(today, today.minusDays(1)), state.days.map { it.date })
    assertEquals(listOf("p1", "p3"), state.days[0].cards.map { it.notification.itemId })
    // The time in the phone's time zone, as the card shows it
    assertEquals(LocalTime.of(8, 5), state.days[0].cards[0].time)
    assertEquals("p2", state.days[1].cards.single().notification.itemId)
  }

  @Test
  fun aNotificationJustAfterMidnight_isUnderThatDay_inThePhonesTimeZone() = runViewModelTest {
    // 00:30 in Zurich is still the day before in UTC
    notifications.deliver(uid, added("p1", at(today, 0, 30)))
    val vm = viewModel()
    runCurrent()

    val day = vm.circleState.days.single()
    assertEquals(today, day.date)
    assertEquals(LocalTime.of(0, 30), day.cards.single().time)
  }

  @Test
  fun eachCard_showsItsPrescriptionAsItIsNow_orNoneOnceItIsGone() = runViewModelTest {
    medications.seed(uid, prescription("p1"))
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    val vm = viewModel()
    runCurrent()
    assertEquals(
        PrescriptionConfirmation.PENDING,
        vm.circleState.days[0].cards[0].prescription?.confirmation,
    )

    // The patient confirms it elsewhere: the card follows
    medications.seed(uid, prescription("p1", PrescriptionConfirmation.CONFIRMED))
    runCurrent()
    assertEquals(
        PrescriptionConfirmation.CONFIRMED,
        vm.circleState.days[0].cards[0].prescription?.confirmation,
    )

    // Deleted: the notification stays, with nothing to open
    medications.deletePrescription(uid, "p1")
    runCurrent()
    assertNull(vm.circleState.days[0].cards[0].prescription)
  }

  @Test
  fun aPrescriptionThePatientRejects_showsAsRejected_untilTheCaregiverDeletesIt() =
      runViewModelTest {
        val waiting = prescription("p1")
        medications.seed(uid, waiting)
        notifications.deliver(uid, added("p1", at(today, 8, 5)))
        val vm = viewModel()
        runCurrent()

        medications.rejectPrescription(uid, waiting)
        runCurrent()
        val card = vm.circleState.days[0].cards[0]
        assertEquals(PrescriptionConfirmation.REJECTED, card.prescription?.confirmation)
        // Still with what it held, so the patient knows which one it was
        assertEquals(listOf("Ondansetron"), card.prescription?.medications?.map { it.name })

        // Marc saw the rejection and deleted it: now it is gone
        medications.deleteRejectedPrescription(uid, "p1")
        runCurrent()
        assertNull(vm.circleState.days[0].cards[0].prescription)
      }

  @Test
  fun invitations_stillValid_areListedAsInvited_expiredOnesAreNot() = runViewModelTest {
    invites.setInvites(
        listOf(
            invite("JULIEJULIE", "Julie", now.minus(Duration.ofDays(1))),
            invite("PAULPAULPA", "Paul", now.minus(Duration.ofDays(8))),
        )
    )
    val vm = viewModel()
    runCurrent()

    assertEquals(listOf("Julie"), vm.circleState.invited)
  }

  @Test
  fun nobodyInTheCircle_noInvitation_andNothingReceived_isNobodyYet() = runViewModelTest {
    circle.setMembers(uid, emptyList())
    val vm = viewModel()
    runCurrent()
    assertEquals(CircleSheetUiState.NobodyYet, vm.uiState.value)
  }

  @Test
  fun onlyAnInvitation_isTheCircle() = runViewModelTest {
    circle.setMembers(uid, emptyList())
    invites.setInvites(listOf(invite("JULIEJULIE", "Julie", now)))
    val vm = viewModel()
    runCurrent()
    assertEquals(listOf("Julie"), vm.circleState.invited)
  }

  @Test
  fun onlyANotification_fromSomeoneWhoLeftTheCircle_isTheCircle() = runViewModelTest {
    circle.setMembers(uid, emptyList())
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    val vm = viewModel()
    runCurrent()
    assertEquals(1, vm.circleState.days.single().cards.size)
  }

  @Test
  fun theCircleButton_offersToAddSomeone_untilSomethingArrives_thenNamesWhatIsNew() =
      runViewModelTest {
        circle.setMembers(uid, emptyList())
        val vm = viewModel()
        runCurrent()
        assertEquals(CareCircleButtonState(nobodyYet = true), vm.uiState.value.circleButton)

        val first = CircleNotification.idOf(NotificationKind.PRESCRIPTION_ADDED, "p1")
        val second = CircleNotification.idOf(NotificationKind.PRESCRIPTION_ADDED, "p2")
        notifications.deliver(uid, added("p1", at(today, 8, 5)))
        runCurrent()
        assertEquals(CareCircleButtonState(newsKey = first), vm.uiState.value.circleButton)

        // Sorted, not newest first like the sheet: the key changes only when the news does
        notifications.deliver(uid, added("p2", at(today, 9, 0)))
        runCurrent()
        assertEquals(
            CareCircleButtonState(newsKey = "$first $second"),
            vm.uiState.value.circleButton,
        )

        notifications.markSeen(uid, listOf(first, second))
        runCurrent()
        assertEquals(CareCircleButtonState(), vm.uiState.value.circleButton)
        // Nothing to point out while loading or after an error
        assertEquals(CareCircleButtonState(), CircleSheetUiState.Loading.circleButton)
        assertEquals(CareCircleButtonState(), CircleSheetUiState.Error.circleButton)
      }

  @Test
  fun theLakeBoat_isGreyUntilSomeoneJoins_andGreyAgainWhenTheLastOneLeaves() = runViewModelTest {
    circle.setMembers(uid, emptyList())
    val vm = viewModel()
    runCurrent()
    assertEquals(BoatTone.PENDING, vm.uiState.value.lakeBoat)

    // Invited is not joined yet
    invites.setInvites(listOf(invite("JULIEJULIE", "Julie", now)))
    runCurrent()
    assertEquals(BoatTone.PENDING, vm.uiState.value.lakeBoat)

    circle.setMembers(uid, listOf(member("julie", "Julie")))
    runCurrent()
    assertEquals(BoatTone.DAWN, vm.uiState.value.lakeBoat)

    circle.setMembers(uid, emptyList())
    runCurrent()
    assertEquals(BoatTone.PENDING, vm.uiState.value.lakeBoat)
    // No boat while the circle isn't known
    assertNull(CircleSheetUiState.Loading.lakeBoat)
    assertNull(CircleSheetUiState.Error.lakeBoat)
  }

  @Test
  fun hasUnseen_whileOneNotificationIsUnseen() = runViewModelTest {
    notifications.deliver(uid, added("p1", at(today, 8, 5), seen = true))
    val vm = viewModel()
    runCurrent()
    assertFalse(vm.uiState.value.hasUnseen)

    notifications.deliver(uid, added("p2", at(today, 9, 0)))
    runCurrent()
    assertTrue(vm.uiState.value.hasUnseen)

    notifications.markSeen(
        uid,
        listOf(CircleNotification.idOf(NotificationKind.PRESCRIPTION_ADDED, "p2")),
    )
    runCurrent()
    assertFalse(vm.uiState.value.hasUnseen)
    // Only a circle can hold something unseen
    assertFalse(CircleSheetUiState.Loading.hasUnseen)
  }

  @Test
  fun aReadFailure_isAnError_andRetryReadsAgain() = runViewModelTest {
    // A card's prescription can't be read
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    medications.readError = IOException("refused")
    val vm = viewModel()
    runCurrent()
    assertEquals(CircleSheetUiState.Error, vm.uiState.value)

    medications.readError = null
    vm.retry()
    // Loading again until the reads answer, not the old error
    assertEquals(CircleSheetUiState.Loading, vm.uiState.value)
    runCurrent()
    assertEquals(listOf("Marc", "Sophie"), vm.circleState.joined)
    // The first observation stopped: only one follows the account and writes the state
    assertEquals(1, auth.userObservers)
  }

  @Test
  fun aNotesReadFailure_isAnError_untilARetryReadsThem() = runViewModelTest {
    notes.seed(uid, note)
    notifications.deliver(
        uid,
        added(note.id, at(today, 7, 0)).copy(kind = NotificationKind.NOTE_SENT),
    )
    notes.observeError = IOException("refused")
    val vm = viewModel()
    runCurrent()
    assertEquals(CircleSheetUiState.Error, vm.uiState.value)
    // Still refused: the error again, not a loading that never ends
    vm.retry()
    runCurrent()
    assertEquals(CircleSheetUiState.Error, vm.uiState.value)

    notes.observeError = null
    vm.retry()
    runCurrent()
    assertEquals(CircleItem.OfNote(note), vm.circleState.days.single().cards.single().item)
  }

  /**
   * The notification of the note [noteId], arrived at [at]; the note isn't on the phone unless
   * seeded.
   */
  private fun noteSent(at: Instant, noteId: String = note.id) =
      added(noteId, at).copy(kind = NotificationKind.NOTE_SENT)

  /** A clock that moves with the test's time, so a deadline passes as the scheduler advances. */
  private val movingClock =
      object : Clock() {
        override fun getZone() = zurich

        override fun withZone(zone: ZoneId?) = this

        override fun instant() = now.plusMillis(dispatcher.scheduler.currentTime)
      }

  @Test
  fun aMissingNote_isOnItsWay_forAnHourAfterItsNotification_thenGone() = runViewModelTest {
    // Both missing: one sent 59 minutes ago, the other 61
    notifications.deliver(uid, noteSent(now - Duration.ofMinutes(59), "recent"))
    notifications.deliver(uid, noteSent(now - Duration.ofMinutes(61), "older"))
    val vm = viewModel()
    runCurrent()

    val cards = vm.circleState.days.single().cards.associateBy { it.notification.itemId }
    assertEquals(
        mapOf("recent" to CircleItem.NotePending, "older" to null),
        cards.mapValues { it.value.item },
    )
  }

  @Test
  fun aMissingNote_turnsGoneWhileTheSheetIsOpen_andShowsIfItArrivesAfter() = runViewModelTest {
    notifications.deliver(uid, noteSent(now - Duration.ofMinutes(30)))
    val vm = viewModel(movingClock)
    runCurrent()
    assertEquals(CircleItem.NotePending, vm.circleState.days.single().cards.single().item)

    dispatcher.scheduler.advanceTimeBy(Duration.ofMinutes(29).toMillis())
    runCurrent()
    assertEquals(CircleItem.NotePending, vm.circleState.days.single().cards.single().item)
    dispatcher.scheduler.advanceTimeBy(Duration.ofMinutes(2).toMillis())
    runCurrent()
    assertNull(vm.circleState.days.single().cards.single().item)

    // Late, but there: the note shows
    notes.seed(uid, note)
    runCurrent()
    assertEquals(CircleItem.OfNote(note), vm.circleState.days.single().cards.single().item)
  }

  @Test
  fun severalMissingNotes_eachTurnGoneAtItsOwnHour() = runViewModelTest {
    // Delivered out of order: gone in 10, then 30, then 50 minutes
    notifications.deliver(uid, noteSent(now - Duration.ofMinutes(30), "middle"))
    notifications.deliver(uid, noteSent(now - Duration.ofMinutes(50), "first"))
    notifications.deliver(uid, noteSent(now - Duration.ofMinutes(10), "last"))
    val vm = viewModel(movingClock)
    fun onTheirWay() =
        vm.circleState.days
            .single()
            .cards
            .filter { it.item == CircleItem.NotePending }
            .map { it.notification.itemId }
            .toSet()
    runCurrent()
    assertEquals(setOf("first", "middle", "last"), onTheirWay())

    for ((minutes, left) in
        listOf(11 to setOf("middle", "last"), 20 to setOf("last"), 20 to emptySet())) {
      dispatcher.scheduler.advanceTimeBy(Duration.ofMinutes(minutes.toLong()).toMillis())
      runCurrent()
      assertEquals(left, onTheirWay())
    }
  }

  @Test
  fun aReadFailure_stillFollowsTheAccount_soTheNextOneSeesItsCircle() = runViewModelTest {
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    medications.readError = IOException("refused")
    val vm = viewModel()
    runCurrent()
    assertEquals(CircleSheetUiState.Error, vm.uiState.value)

    // Without tapping Retry: another account signs in and reads its own circle
    medications.readError = null
    auth.signOut()
    circle.setMembers("sam", listOf(member("lea", "Léa")))
    auth.signInWithGoogle("sam")
    runCurrent()
    assertEquals(listOf("Léa"), vm.circleState.joined)
  }

  @Test
  fun aFailureToFollowTheSignedInUser_isAnError() = runViewModelTest {
    auth.observeError = IllegalStateException("auth")
    val vm = viewModel()
    runCurrent()
    assertEquals(CircleSheetUiState.Error, vm.uiState.value)
  }

  @Test
  fun signingOut_dropsTheAccountsCircle_andAnotherAccountSeesOnlyItsOwn() = runViewModelTest {
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    val vm = viewModel()
    runCurrent()
    assertEquals(1, vm.circleState.days.single().cards.size)

    auth.signOut()
    runCurrent()
    assertEquals(CircleSheetUiState.Error, vm.uiState.value)

    circle.setMembers("sam", listOf(member("lea", "Léa")))
    auth.signInWithGoogle("sam")
    runCurrent()
    assertEquals(listOf("Léa"), vm.circleState.joined)
    assertTrue(vm.circleState.days.isEmpty())
  }

  @Test
  fun onlyOlderDays_isNothingNewToday() = runViewModelTest {
    notifications.deliver(uid, added("p0", at(today.minusDays(1), 9, 0)))
    notifications.deliver(uid, added("p9", at(today.minusDays(2), 9, 0)))
    val vm = viewModel()
    runCurrent()
    assertTrue(vm.circleState.nothingToday)
  }

  @Test
  fun atMidnight_todayMovesOn_soTodaysCardsBecomeYesterdays() = runViewModelTest {
    // A clock the test moves past midnight
    var time = at(today, 23, 59)
    val movingClock =
        object : Clock() {
          override fun getZone() = zurich

          override fun withZone(zone: ZoneId?) = this

          override fun instant() = time
        }
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    val vm = viewModel(movingClock)
    // As the sheet does while it's on screen
    vm.followToday()
    runCurrent()
    assertEquals(today, vm.circleState.today)
    assertFalse(vm.circleState.nothingToday)

    time = at(today.plusDays(1), 0, 1)
    dispatcher.scheduler.advanceTimeBy(Duration.ofMinutes(2).toMillis())
    runCurrent()
    assertEquals(today.plusDays(1), vm.circleState.today)
    // Today's card is yesterday's now: nothing new today
    assertTrue(vm.circleState.nothingToday)
  }

  @Test
  fun anInvitationExpiringWhileTheSheetIsOpen_leaves_andAloneLeavesNobodyYet() = runViewModelTest {
    circle.setMembers(uid, emptyList())
    // One minute left, and nothing else in the circle
    val sentAt = now.minus(CareCircleInvite.VALIDITY).plusSeconds(60)
    invites.setInvites(listOf(invite("JULIEJULIE", "Julie", sentAt)))
    val vm = viewModel(movingClock)
    runCurrent()
    assertEquals(listOf("Julie"), vm.circleState.invited)

    // Nothing is sent when it expires: the sheet still drops it, leaving nobody
    dispatcher.scheduler.advanceTimeBy(Duration.ofMinutes(2).toMillis())
    runCurrent()
    assertEquals(CircleSheetUiState.NobodyYet, vm.uiState.value)
  }

  @Test
  fun backAfterSleepingPastMidnight_todayMovesOnRightAway() = runViewModelTest {
    var time = at(today, 23, 0)
    val movingClock =
        object : Clock() {
          override fun getZone() = zurich

          override fun withZone(zone: ZoneId?) = this

          override fun instant() = time
        }
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    val vm = viewModel(movingClock)
    // Following while the screen is on: it read the day and waits for midnight
    val first = vm.followToday()
    runCurrent()
    // The sheet stops following when the screen goes off
    first.cancel()

    // Asleep overnight: the clock moves on, but no timer fires (Android's delay counts uptime)
    time = at(today.plusDays(1), 8, 0)
    // The screen comes back
    val following = vm.followToday()
    runCurrent()

    assertEquals(today.plusDays(1), vm.circleState.today)
    // Yesterday's card is no longer under "Today"
    assertEquals(today, vm.circleState.days.single().date)
    following.cancel()
  }

  @Test
  fun eachKindsCard_showsItsOwnItem_asItIsNow() = runViewModelTest {
    symptoms.seed(
        uid,
        SymptomEntry(id = "sym-1", types = listOf(SymptomType.NAUSEA), occurredAt = now),
    )
    appointments.seed(
        uid,
        Appointment(
            id = "appt-1",
            title = "Blood test",
            scheduledAt = at(today.plusDays(5), 10, 0),
            type = AppointmentType.CONSULTATION,
        ),
    )
    fun of(kind: NotificationKind, itemId: String, at: Instant) =
        added(itemId, at).copy(kind = kind)
    notifications.deliver(uid, of(NotificationKind.SYMPTOM_LOGGED, "sym-1", at(today, 9, 0)))
    notifications.deliver(uid, of(NotificationKind.APPOINTMENT_ADDED, "appt-1", at(today, 8, 0)))
    notifications.deliver(uid, of(NotificationKind.EVENT_CONFIRMED, "yoga", at(today, 7, 0)))
    notifications.deliver(uid, of(NotificationKind.EVENT_CONFIRMED, "gone", at(today, 6, 0)))
    notes.seed(uid, note)
    notifications.deliver(uid, of(NotificationKind.NOTE_SENT, note.id, at(today, 5, 0)))
    val vm = viewModel()
    runCurrent()

    val items = vm.circleState.days.single().cards.map { it.item }
    assertEquals(SymptomType.NAUSEA, (items[0] as CircleItem.OfSymptom).entry.types.single())
    assertEquals("Blood test", (items[1] as CircleItem.OfAppointment).appointment.title)
    assertEquals(CircleItem.OfEvent(yoga), items[2])
    // An event no longer in the catalogue shows as gone
    assertNull(items[3])
    assertEquals(CircleItem.OfNote(note), items[4])

    // Deleted elsewhere: its card follows
    symptoms.deleteSymptom(uid, "sym-1")
    runCurrent()
    assertNull(vm.circleState.days.single().cards[0].item)
  }

  @Test
  fun aDeletion_showsOnlyOnceItsItemIsGoneFromThePhone_andOnlyThenCountsAsNew() = runViewModelTest {
    appointments.seed(
        uid,
        Appointment(
            id = "appt-1",
            title = "Blood test",
            scheduledAt = at(today.plusDays(5), 10, 0),
            type = AppointmentType.CONSULTATION,
        ),
    )
    notes.seed(uid, note)
    notifications.deliver(
        uid,
        added(note.id, at(today, 8, 0), seen = true).copy(kind = NotificationKind.NOTE_SENT),
    )
    // The notification reached the phone before the deletion did
    val deletion =
        added("appt-1", at(today, 9, 0))
            .copy(
                kind = NotificationKind.APPOINTMENT_DELETED,
                title = listOf("Blood test"),
                date = at(today.plusDays(5), 10, 0),
            )
    notifications.deliver(uid, deletion)
    val vm = viewModel()
    runCurrent()
    assertEquals(
        listOf(NotificationKind.NOTE_SENT),
        vm.circleState.days.single().cards.map { it.notification.kind },
    )
    assertFalse("a hidden deletion isn't news yet", vm.uiState.value.hasUnseen)

    appointments.deleteAppointment(uid, "appt-1")
    runCurrent()
    val cards = vm.circleState.days.single().cards
    assertEquals(deletion.id, cards.first().notification.id)
    assertNull(cards.first().item)
    assertTrue(vm.uiState.value.hasUnseen)
  }

  @Test
  fun onlyAHiddenDeletion_andNobodyInTheCircle_isNobodyYet() = runViewModelTest {
    circle.setMembers(uid, emptyList())
    appointments.seed(
        uid,
        Appointment(
            id = "appt-1",
            title = "Blood test",
            scheduledAt = at(today.plusDays(5), 10, 0),
            type = AppointmentType.CONSULTATION,
        ),
    )
    notifications.deliver(
        uid,
        added("appt-1", at(today, 9, 0))
            .copy(
                kind = NotificationKind.APPOINTMENT_DELETED,
                title = listOf("Blood test"),
                date = at(today.plusDays(5), 10, 0),
            ),
    )
    val vm = viewModel()
    runCurrent()
    assertEquals(CircleSheetUiState.NobodyYet, vm.uiState.value)
  }

  // ----- Seen -----

  /** Whether each of [uid]'s notifications is seen, by item. */
  private fun seenOf(uid: String = this.uid) =
      notifications.notificationsOf(uid).associate { it.itemId to it.seen }

  @Test
  fun justReadingTheCircle_marksNothingSeen() = runViewModelTest {
    // The Overview reads the circle for its button, with the sheet closed
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    val vm = viewModel()
    runCurrent()

    assertEquals(mapOf("p1" to false), seenOf())
    assertNotNull(vm.uiState.value.circleButton.newsKey)
  }

  @Test
  fun theOpenSheet_marksEverythingInItSeen_soTheDotGoes() = runViewModelTest {
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    notifications.deliver(uid, added("p2", at(today.minusDays(1), 18, 30), by = "Sophie"))
    // A note too, though no tab lists it: only the sheet marks it seen
    notes.seed(uid, note)
    notifications.deliver(
        uid,
        added(note.id, at(today, 7, 0)).copy(kind = NotificationKind.NOTE_SENT),
    )
    val vm = viewModel()
    runCurrent()

    val open = vm.markSeenWhileShown()
    runCurrent()

    assertEquals(mapOf("p1" to true, "p2" to true, note.id to true), seenOf())
    assertFalse(vm.uiState.value.hasUnseen)
    assertNull(vm.uiState.value.circleButton.newsKey)
    open.cancel()
  }

  @Test
  fun oneArrivingWhileTheSheetIsOpen_isSeen_butNotOnceItIsClosed() = runViewModelTest {
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    val vm = viewModel()
    runCurrent()
    val open = vm.markSeenWhileShown()
    runCurrent()

    // Its card appears in the open sheet
    notifications.deliver(uid, added("p2", at(today, 9, 0)))
    runCurrent()
    assertEquals(true, seenOf()["p2"])

    // Closed: the next one brings the dot back
    open.cancel()
    notifications.deliver(uid, added("p3", at(today, 9, 10)))
    runCurrent()
    assertEquals(false, seenOf()["p3"])
    assertNotNull(vm.uiState.value.circleButton.newsKey)
  }

  @Test
  fun aCircleThatCantBeRead_marksNothingSeen() = runViewModelTest {
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    circle.observeError = IOException("refused")
    val vm = viewModel()
    runCurrent()
    assertEquals(CircleSheetUiState.Error, vm.uiState.value)

    val open = vm.markSeenWhileShown()
    runCurrent()

    // The sheet shows an error, not the card
    assertEquals(false, seenOf()["p1"])
    open.cancel()
  }

  @Test
  fun signedOut_theSheetMarksNothingSeen_notEvenWhatItShowedBefore() = runViewModelTest {
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    val vm = viewModel()
    runCurrent()

    auth.signOut()
    runCurrent()
    val open = vm.markSeenWhileShown()
    runCurrent()

    // The sheet says nobody is signed in: Alex's card isn't on it anymore
    assertEquals(CircleSheetUiState.Error, vm.uiState.value)
    assertEquals(false, seenOf()["p1"])
    open.cancel()
  }

  @Test
  fun afterAnAccountSwitch_onlyTheNewAccountsAreSeen() = runViewModelTest {
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    notifications.deliver("sam", added("p9", at(today, 8, 0)))
    val vm = viewModel()
    runCurrent()

    auth.signOut()
    runCurrent()
    auth.signInWithGoogle("sam")
    runCurrent()
    val open = vm.markSeenWhileShown()
    runCurrent()

    assertEquals(true, seenOf("sam")["p9"])
    // Alex's was never on Sam's screen
    assertEquals(false, seenOf()["p1"])
    open.cancel()
  }

  @Test
  fun defaultRepositories_canBeCreatedWithoutFirebase() {
    // The providers' Firestore repositories only reach Firebase when first used
    CircleSheetViewModel(authRepository = FakeAuthRepository())
  }

  /** The IDs of the notifications the sheet shows, newest first. */
  private val CircleSheetViewModel.shownIds: List<String>
    get() = circleState.days.flatMap { day -> day.cards.map { it.notification.id } }

  @Test
  fun aClearedCard_leavesTheSheet_andItsDot_withoutMarkingItSeen() = runViewModelTest {
    val first = added("p1", at(today, 8, 5))
    val second = added("p2", at(today, 9, 0))
    medications.seed(uid, prescription("p2"))
    notifications.deliver(uid, first)
    notifications.deliver(uid, second)
    val vm = viewModel()
    runCurrent()

    vm.clear(listOf(second))
    runCurrent()

    assertEquals(listOf(first.id), vm.shownIds)
    assertEquals(setOf(first.id), vm.circleState.unseenIds)
    // Its prescription stays, still waiting for the patient's review
    assertEquals(
        PrescriptionConfirmation.PENDING,
        medications.observePrescription(uid, "p2").first()?.confirmation,
    )
    vm.clear(listOf(first))
    runCurrent()
    assertTrue(vm.circleState.nothingToday)
    assertFalse("no dot for what was cleared", vm.uiState.value.hasUnseen)
    // Kept unseen in the database: the patient's other phones still show it
    assertFalse(notifications.notificationsOf(uid).any { it.seen })
  }

  @Test
  fun clearingAll_clearsTheCardsShown_notADeletionStillHidden() = runViewModelTest {
    appointments.seed(
        uid,
        Appointment(
            id = "appt-1",
            title = "Blood test",
            scheduledAt = at(today.plusDays(5), 10, 0),
            type = AppointmentType.CONSULTATION,
        ),
    )
    notifications.deliver(uid, added("p1", at(today, 8, 5)))
    notifications.deliver(uid, added("p2", at(today.minusDays(1), 18, 0)))
    val deletion =
        added("appt-1", at(today, 9, 0))
            .copy(kind = NotificationKind.APPOINTMENT_DELETED, title = listOf("Blood test"))
    notifications.deliver(uid, deletion)
    val vm = viewModel()
    runCurrent()

    vm.clear(vm.circleState.days.flatMap { day -> day.cards.map { it.notification } })
    runCurrent()
    assertEquals(emptyList<String>(), vm.shownIds)

    // The deletion wasn't on screen: it still shows once it reaches the phone
    appointments.deleteAppointment(uid, "appt-1")
    runCurrent()
    assertEquals(listOf(deletion.id), vm.shownIds)
  }

  @Test
  fun theSameItemSentAgain_afterAClear_showsAgain() = runViewModelTest {
    val edited = added("p1", at(today, 8, 5)).copy(kind = NotificationKind.PRESCRIPTION_EDITED)
    notifications.deliver(uid, edited)
    val vm = viewModel()
    runCurrent()
    vm.clear(listOf(edited))
    runCurrent()
    assertEquals(emptyList<String>(), vm.shownIds)

    // Changed again: the same notification, sent anew
    notifications.deliver(uid, edited.copy(createdAt = at(today, 9, 0)))
    runCurrent()
    assertEquals(listOf(edited.id), vm.shownIds)
  }

  @Test
  fun clears_areEachAccountsOwn() = runViewModelTest {
    val news = added("p1", at(today, 8, 5))
    notifications.deliver(uid, news)
    notifications.deliver("sam", news)
    circle.setMembers("sam", listOf(member("lea", "Léa")))
    val vm = viewModel()
    runCurrent()
    vm.clear(listOf(news))
    runCurrent()

    auth.signOut()
    runCurrent()
    auth.signInWithGoogle("sam")
    runCurrent()
    assertEquals(listOf(news.id), vm.shownIds)

    // Sam's clear is Sam's: Alex's card stays cleared, Sam's goes
    vm.clear(listOf(news))
    runCurrent()
    assertEquals(emptyList<String>(), vm.shownIds)
    assertEquals(setOf(ClearedNotifications.key(news)), cleared.observe(uid).first())
  }

  @Test
  fun aClear_whileNothingShows_clearsNothing() = runViewModelTest {
    val news = added("p1", at(today, 8, 5))
    notifications.deliver(uid, news)
    auth.signOut()
    val vm = viewModel()
    runCurrent()

    vm.clear(listOf(news))

    assertEquals(emptySet<String>(), cleared.observe(uid).first())
  }

  @Test
  fun aClear_afterSignOut_writesNothingForTheAccountThatLeft() = runViewModelTest {
    val news = added("p1", at(today, 8, 5))
    notifications.deliver(uid, news)
    val vm = viewModel()
    runCurrent()
    assertEquals(listOf(news.id), vm.shownIds)

    auth.signOut()
    runCurrent()
    vm.clear(listOf(news))

    assertEquals(emptySet<String>(), cleared.observe(uid).first())
  }
}

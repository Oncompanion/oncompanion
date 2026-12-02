// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.settings

import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.reminder.FakeNotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.reminder.ReminderAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tests of [CaregiverNotificationSettingsViewModel] and [FollowedReminders]. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CaregiverNotificationSettingsViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val preferences = FakeNotificationPreferencesRepository()
  private val invites = FakeCareCircleInviteRepository()
  private val circles = FakeCareCircleRepository()
  private val models = mutableListOf<CaregiverNotificationSettingsViewModel>()
  private val everything = CarePermission.entries.toSet()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    runBlocking { auth.signInWithGoogle("carol") }
  }

  @After
  fun tearDown() {
    models.forEach { it.viewModelScope.cancel() }
    Dispatchers.resetMain()
  }

  /** carol follows each of [patients] (uid to first name), who share [shared] with her. */
  private fun follows(vararg patients: Pair<String, String>, shared: Set<CarePermission>) {
    for ((uid, _) in patients) {
      circles.setMembers(uid, listOf(CareCircleMember("carol", "Carol", permissions = shared)))
      preferences.join("carol", uid)
    }
    invites.setJoinedCircles("carol", patients.map { (uid, name) -> JoinedCareCircle(uid, name) })
  }

  private fun model(repository: NotificationPreferencesRepository = preferences) =
      CaregiverNotificationSettingsViewModel(repository, auth, invites, circles).also {
        models += it
      }

  private fun patients(vm: CaregiverNotificationSettingsViewModel) = vm.uiState.value.patients!!

  @Test
  fun eachFollowedPatient_byFirstName_allOnByDefault_withWhatTheyShare() = runTest {
    follows("p-marc" to "Marc", "p-anne" to "Anne", shared = setOf(CarePermission.PLANNING))
    val vm = model()
    assertNull(vm.uiState.value.patients)
    runCurrent()
    assertEquals(
        listOf(
            FollowedReminders(
                "p-anne",
                "Anne",
                setOf(CarePermission.PLANNING),
                NotificationPreferences(),
            ),
            FollowedReminders(
                "p-marc",
                "Marc",
                setOf(CarePermission.PLANNING),
                NotificationPreferences(),
            ),
        ),
        patients(vm),
    )
  }

  @Test
  fun eachSwitch_changesOnlyItsPatientAndKind_andThePatientsOwnChoicesChangeNothing() = runTest {
    follows("p-anne" to "Anne", "p-marc" to "Marc", shared = everything)
    preferences.set("p-anne", NotificationCategory.EVENTS, false)
    val vm = model()
    runCurrent()
    val cases =
        listOf(
            Triple("p-anne", NotificationCategory.MEDICATIONS, false) to
                listOf(NotificationPreferences(medications = false), NotificationPreferences()),
            Triple("p-marc", NotificationCategory.EVENTS, false) to
                listOf(
                    NotificationPreferences(medications = false),
                    NotificationPreferences(events = false),
                ),
            Triple("p-anne", NotificationCategory.MEDICATIONS, true) to
                listOf(NotificationPreferences(), NotificationPreferences(events = false)),
        )
    for ((change, expected) in cases) {
      val (patient, category, enabled) = change
      vm.setEnabled(patient, category, enabled)
      runCurrent()
      assertEquals("$change", expected, patients(vm).map { it.preferences })
    }
  }

  @Test
  fun aPatientWhoRemovedTheCaregiver_orNotConfirmedYet_isLeftOut() = runTest {
    follows("p-anne" to "Anne", "p-marc" to "Marc", shared = everything)
    circles.unconfirmedMembers = setOf("p-marc" to "carol")
    val vm = model()
    runCurrent()
    assertEquals(listOf("p-anne"), patients(vm).map { it.patientUid })

    circles.setMembers("p-anne", emptyList())
    runCurrent()
    assertEquals(emptyList<FollowedReminders>(), patients(vm))

    circles.unconfirmedMembers = emptySet()
    runCurrent()
    assertEquals(listOf("p-marc"), patients(vm).map { it.patientUid })
  }

  @Test
  fun followingNobody_isAnEmptyList_andSignedOutSavesNothing() = runTest {
    val vm = model()
    runCurrent()
    assertEquals(emptyList<FollowedReminders>(), patients(vm))

    auth.signOut()
    runCurrent()
    assertNull(vm.uiState.value.patients)
    vm.setEnabled("p-anne", NotificationCategory.EVENTS, false)
    runCurrent()
    assertTrue(preferences.followed.value.isEmpty())
  }

  @Test
  fun aReadFailure_isShown_andRetryReadsAgain() = runTest {
    follows("p-anne" to "Anne", shared = everything)
    preferences.readFailure = IllegalStateException("fictional failure")
    val vm = model()
    runCurrent()
    assertTrue(vm.uiState.value.readFailed)

    preferences.readFailure = null
    vm.retry()
    runCurrent()
    assertFalse(vm.uiState.value.readFailed)
    assertEquals(listOf("Anne"), patients(vm).map { it.firstName })
  }

  /** [preferences], whose choices arrive a second late while [slow]. */
  private class Slow(val preferences: NotificationPreferencesRepository) :
      NotificationPreferencesRepository by preferences {
    /** Whether the choices arrive late. */
    var slow = false

    override fun observeFollowed(caregiverUid: String) =
        if (!slow) preferences.observeFollowed(caregiverUid)
        else
            flow {
              delay(1_000)
              emitAll(preferences.observeFollowed(caregiverUid))
            }
  }

  @Test
  fun retryingAfterAFailure_showsLoading_notTheSwitchesReadBefore() = runTest {
    follows("p-anne" to "Anne", shared = everything)
    val slow = Slow(preferences)
    val vm = model(slow)
    runCurrent()
    assertEquals(listOf("Anne"), patients(vm).map { it.firstName })

    preferences.readFailure = IllegalStateException("fictional failure")
    vm.retry()
    runCurrent()
    assertTrue(vm.uiState.value.readFailed)

    preferences.readFailure = null
    slow.slow = true
    vm.retry()
    runCurrent()
    assertNull(vm.uiState.value.patients)
    advanceTimeBy(1_001)
    assertEquals(listOf("Anne"), patients(vm).map { it.firstName })
  }

  @Test
  fun eachAccount_seesOnlyItsOwnChoices_andLoadsFromNothing() = runTest {
    follows("p-anne" to "Anne", shared = everything)
    preferences.setFollowed("carol", "p-anne", NotificationCategory.EVENTS, false)
    val slow = Slow(preferences)
    val vm = model(slow)
    runCurrent()

    auth.signOut()
    runCurrent()
    assertNull(vm.uiState.value.patients)
    auth.signInWithGoogle("carol")
    runCurrent()
    assertEquals(NotificationPreferences(events = false), patients(vm).single().preferences)

    // Dave follows Anne too, with his own choices, which arrive late
    circles.setMembers(
        "p-anne",
        listOf("carol", "dave").map { CareCircleMember(it, it, permissions = everything) },
    )
    invites.setJoinedCircles("dave", listOf(JoinedCareCircle("p-anne", "Anne")))
    preferences.join("dave", "p-anne")
    preferences.setFollowed("dave", "p-anne", NotificationCategory.MEDICATIONS, false)
    slow.slow = true
    auth.signInWithGoogle("dave")
    runCurrent()
    assertNull(vm.uiState.value.patients)
    advanceTimeBy(1_001)
    assertEquals(NotificationPreferences(medications = false), patients(vm).single().preferences)
  }

  @Test
  fun aSectionNoLongerShared_isOff_andSharedAgain_comesBackAsChosen() = runTest {
    follows("p-anne" to "Anne", shared = everything)
    preferences.setFollowed("carol", "p-anne", NotificationCategory.MEDICATIONS, false)
    val vm = model()
    runCurrent()
    val kinds = listOf(NotificationCategory.EVENTS, NotificationCategory.MEDICATIONS)
    fun anne() = patients(vm).single()
    assertEquals(listOf(true, false), kinds.map(anne()::isOn))

    follows("p-anne" to "Anne", shared = setOf(CarePermission.PLANNING))
    runCurrent()
    assertEquals(listOf(false, false), kinds.map(anne()::isOn))
    assertEquals(listOf(false, false), kinds.map(anne()::isShared))

    // The saved choices come back, the one turned off included
    follows("p-anne" to "Anne", shared = everything)
    runCurrent()
    assertEquals(listOf(true, false), kinds.map(anne()::isOn))
  }

  @Test
  fun aRefusedSave_keepsTheSavedChoice_andAndroidsAccessIsWhatTheScreenChecked() = runTest {
    follows("p-anne" to "Anne", shared = everything)
    val refusing =
        object : NotificationPreferencesRepository by preferences {
          override suspend fun setFollowed(
              caregiverUid: String,
              patientUid: String,
              category: NotificationCategory,
              enabled: Boolean,
          ) = throw IllegalStateException("fictional closed session")
        }
    val vm = model(refusing)
    runCurrent()
    vm.setEnabled("p-anne", NotificationCategory.EVENTS, false)
    runCurrent()
    assertEquals(NotificationPreferences(), patients(vm).single().preferences)
    assertNull(vm.uiState.value.access)
    vm.refresh(ReminderAccess.APP_BLOCKED)
    assertEquals(ReminderAccess.APP_BLOCKED, vm.uiState.value.access)
  }

  @Test
  fun aKindIsOn_onlyWhenChosenAndShared() {
    val cases =
        listOf(
            Triple(NotificationCategory.APPOINTMENTS, CarePermission.PLANNING, true),
            Triple(NotificationCategory.EVENTS, CarePermission.EVENTS, true),
            Triple(NotificationCategory.MEDICATIONS, CarePermission.PRESCRIPTIONS, false),
        )
    val patient =
        FollowedReminders(
            "p-anne",
            "Anne",
            setOf(CarePermission.PLANNING, CarePermission.EVENTS),
            NotificationPreferences(events = false),
        )
    for ((category, section, shared) in cases) {
      assertEquals(section, FollowedReminders.sectionOf(category))
      assertEquals("$category", shared, patient.isShared(category))
    }
    assertEquals(
        listOf(true, false, false),
        NotificationCategory.entries.map(patient::isOn),
    )
    val anyOn =
        listOf(
            listOf(patient) to true,
            listOf(
                patient.copy(
                    preferences = NotificationPreferences(appointments = false, events = false)
                )
            ) to false,
            emptyList<FollowedReminders>() to false,
        )
    for ((patients, expected) in anyOn) {
      assertEquals(expected, CaregiverNotificationSettingsUiState(patients).anyOn)
    }
    // Not read yet
    assertFalse(CaregiverNotificationSettingsUiState().anyOn)
  }
}

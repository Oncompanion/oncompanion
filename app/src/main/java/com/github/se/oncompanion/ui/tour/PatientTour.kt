// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.medication.DailyDoses
import com.github.se.oncompanion.domain.notification.CircleItem
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.carecircle.CareCircleButtonSide
import com.github.se.oncompanion.ui.carecircle.CareCircleButtonState
import com.github.se.oncompanion.ui.common.TodayMedication
import com.github.se.oncompanion.ui.navigation.BottomNavigationBar
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.notification.CircleCard
import com.github.se.oncompanion.ui.notification.CircleDay
import com.github.se.oncompanion.ui.notification.CircleSheetContent
import com.github.se.oncompanion.ui.notification.CircleSheetUiState
import com.github.se.oncompanion.ui.overview.NextUp
import com.github.se.oncompanion.ui.overview.OverviewContent
import com.github.se.oncompanion.ui.overview.OverviewShortcut
import com.github.se.oncompanion.ui.overview.OverviewUiState
import com.github.se.oncompanion.ui.overview.TodayItemKind
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** The patient's tour, in order (design: M3, "Tutorial (#838)", "Tour · Patient"). */
internal val PATIENT_TOUR =
    listOf(
        TourCopy(NO_TARGET, R.string.tour_welcome_title, R.string.tour_patient_welcome),
        TourCopy(C.Tag.overview_next_up, R.string.overview_next_up, R.string.tour_patient_next_up),
        TourCopy(
            C.Tag.overview_medications,
            R.string.tour_patient_medications_title,
            R.string.tour_patient_medications,
        ),
        TourCopy(
            C.Tag.overview_check_in,
            R.string.overview_check_in_title,
            R.string.tour_patient_check_in,
        ),
        TourCopy(Tab.PLANNING.testTag, Tab.PLANNING.label, R.string.tour_patient_planning),
        TourCopy(
            Tab.PRESCRIPTIONS.testTag,
            Tab.PRESCRIPTIONS.label,
            R.string.tour_patient_prescriptions,
        ),
        TourCopy(Tab.EVENTS.testTag, Tab.EVENTS.label, R.string.tour_patient_events),
        TourCopy(
            CareCircleButtonSide.PATIENT.tag,
            R.string.circle_sheet_title,
            R.string.tour_patient_circle,
        ),
        TourCopy(
            C.Tag.circle_sheet_header,
            R.string.tour_patient_inside_circle_title,
            R.string.tour_patient_inside_circle,
        ),
        TourCopy(
            OverviewShortcut.PROFILE.testTag,
            R.string.tour_profile_title,
            R.string.tour_patient_profile,
        ),
    )

/**
 * The patient's guided tour, over a sample Overview made of the real components: the same for
 * everyone, read from nowhere, so it works offline and never shows or changes the person's own day.
 * The step inside the circle shows the "Your circle" sheet open, as a picture.
 */
@Composable
fun PatientTour(
    onSkip: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TourViewModel = viewModel {
      TourViewModel(PATIENT_TOUR.size, createSavedStateHandle())
    },
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val today = remember { LocalDate.now() }
  TourScreen(PATIENT_TOUR.inWords(), onSkip, onFinish, modifier, viewModel) {
    Box(Modifier.fillMaxSize()) {
      OverviewContent(
          samplePatientDay(today),
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = {},
          bottomBar = { BottomNavigationBar(Tab.OVERVIEW, {}) },
          circleButton = CareCircleButtonState(newsKey = SAMPLE),
      )
      if (PATIENT_TOUR[uiState.step].target == C.Tag.circle_sheet_header) {
        SheetPicture { CircleSheetContent(sampleCircle(today), {}, {}, {}, {}) }
      }
    }
  }
}

/** A morning with a yoga class to come and two medications, one taken. */
@Composable
private fun samplePatientDay(today: LocalDate) =
    OverviewUiState(
        now = today.atTime(MORNING),
        firstName = SAMPLE_PATIENT,
        isLoading = false,
        nextUp =
            NextUp(
                TodayItemKind.EVENT,
                SAMPLE,
                stringResource(R.string.tour_sample_event),
                today.atTime(MORNING.plusMinutes(30)),
                stringResource(R.string.tour_sample_place),
            ),
        // Drug names and doses read the same in every language, unlike the event and its place
        todayMedications =
            listOf(
                TodayMedication(
                    "$SAMPLE-1",
                    "$SAMPLE-1",
                    "Ondansetron 8 mg",
                    dailyDoses = DailyDoses(2, null),
                    dosesPerDay = 2,
                ),
                TodayMedication(
                    "$SAMPLE-2",
                    "$SAMPLE-2",
                    "Dexamethasone 4 mg",
                    dailyDoses = DailyDoses(1, null),
                    dosesPerDay = 1,
                    taken = 1,
                ),
            ),
        canSpeak = true,
    )

/** Two members and one invited, and a note one of them sent this morning. */
@Composable
private fun sampleCircle(today: LocalDate): CircleSheetUiState {
  val note = stringResource(R.string.tour_sample_note)
  return CircleSheetUiState.Circle(
      joined = SAMPLE_MEMBERS,
      invited = listOf(SAMPLE_INVITED),
      today = today,
      days =
          listOf(
              CircleDay(
                  today,
                  listOf(
                      CircleCard(
                          CircleNotification(
                              NotificationKind.NOTE_SENT,
                              SAMPLE,
                              SAMPLE,
                              SAMPLE_MEMBERS.first(),
                              Instant.EPOCH,
                              seen = true,
                          ),
                          MORNING.minusMinutes(50),
                          CircleItem.OfNote(Note(SAMPLE, note, SAMPLE)),
                      )
                  ),
              )
          ),
  )
}

// The sample circle: names read the same in every language
private const val SAMPLE_PATIENT = "Alex"
private val SAMPLE_MEMBERS = listOf("Marc", "Sophie")
private const val SAMPLE_INVITED = "Julie"

/** The ID of everything sample: never a real document's. */
private const val SAMPLE = "tour-sample"

// The Overview's light at the time of the sample day
private val MORNING = LocalTime.of(9, 30)

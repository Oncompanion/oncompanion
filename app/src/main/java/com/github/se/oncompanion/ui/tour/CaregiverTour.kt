// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.carecircle.CareCircleButtonSide
import com.github.se.oncompanion.ui.carecircle.ChosenPatient
import com.github.se.oncompanion.ui.carecircle.FollowedPatient
import com.github.se.oncompanion.ui.carecircle.LakeBoats
import com.github.se.oncompanion.ui.carecircle.LatestNews
import com.github.se.oncompanion.ui.carecircle.PatientNews
import com.github.se.oncompanion.ui.carecircle.WhoseCareSheetContent
import com.github.se.oncompanion.ui.carecircle.WhoseCareUiState
import com.github.se.oncompanion.ui.navigation.BottomBarUiState
import com.github.se.oncompanion.ui.navigation.BottomNavigationBar
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.overview.LatestEntry
import com.github.se.oncompanion.ui.overview.OverviewShortcut
import com.github.se.oncompanion.ui.overview.caregiver.CaregiverOverviewActions
import com.github.se.oncompanion.ui.overview.caregiver.CaregiverOverviewContent
import com.github.se.oncompanion.ui.overview.caregiver.CaregiverOverviewUiState
import com.github.se.oncompanion.ui.overview.caregiver.DAY_SECTIONS
import com.github.se.oncompanion.ui.overview.caregiver.HelpAction
import com.github.se.oncompanion.ui.overview.caregiver.SectionVisibility
import java.time.LocalDate
import java.time.ZoneId

/** The caregiver's tour, in order (design: M3, "Tutorial (#838)", "Tour · Caregiver"). */
internal val CAREGIVER_TOUR =
    listOf(
        TourCopy(NO_TARGET, R.string.tour_welcome_title, R.string.tour_caregiver_welcome),
        TourCopy(
            C.Tag.caregiver_lake_boats,
            R.string.tour_caregiver_boats_title,
            R.string.tour_caregiver_boats,
        ),
        TourCopy(
            CareCircleButtonSide.CAREGIVER.tag,
            R.string.tour_caregiver_circles_title,
            R.string.tour_caregiver_circles,
        ),
        TourCopy(
            C.Tag.whose_care_people,
            R.string.whose_care_title,
            R.string.tour_caregiver_whose_care,
        ),
        TourCopy(
            C.Tag.caregiver_overview_shared_day,
            R.string.tour_caregiver_day_title,
            R.string.tour_caregiver_day,
        ),
        TourCopy(
            C.Tag.caregiver_overview_help,
            R.string.caregiver_help_title,
            R.string.tour_caregiver_help,
            titleArgs = listOf(SAMPLE_PATIENT),
        ),
        TourCopy(Tab.EVENTS.testTag, Tab.EVENTS.label, R.string.tour_caregiver_events),
        TourCopy(
            OverviewShortcut.PROFILE.testTag,
            R.string.tour_profile_title,
            R.string.tour_caregiver_profile,
        ),
    )

/**
 * The caregiver's guided tour, over a sample of their Overview made of the real components: Marc
 * follows Alex, whose day is shown, and Anne, on the boat behind. The same for everyone, read from
 * nowhere, so it works offline and never shows anyone's real day. The step on "Whose care?" shows
 * the sheet open, as a picture.
 */
@Composable
fun CaregiverTour(
    onSkip: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TourViewModel = viewModel {
      TourViewModel(CAREGIVER_TOUR.size, createSavedStateHandle())
    },
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val today = remember { LocalDate.now() }
  val entry = remember(today) { sampleEntry(today) }
  TourScreen(CAREGIVER_TOUR.inWords(), onSkip, onFinish, modifier, viewModel) {
    Box(Modifier.fillMaxSize()) {
      CaregiverOverviewContent(
          sampleCaregiverDay(today, entry),
          patientName = SAMPLE_PATIENT,
          actions = CaregiverOverviewActions(),
          newsKey = SAMPLE,
          lake = ChosenPatient(SAMPLE, SAMPLE_PATIENT) to LakeBoats(back = SAMPLE_FOLLOWED.last()),
          bottomBar = {
            BottomNavigationBar(Tab.OVERVIEW, {}, state = BottomBarUiState(caregiverMode = true))
          },
      )
      if (CAREGIVER_TOUR[uiState.step].target == C.Tag.whose_care_people) {
        SheetPicture {
          WhoseCareSheetContent(sampleWhoseCare(today, entry), SAMPLE, {}, {}, {}, {})
        }
      }
    }
  }
}

/** Alex's morning as Marc sees it: everything shared, and all he can do to help. */
@Composable
private fun sampleCaregiverDay(today: LocalDate, entry: LatestEntry) =
    CaregiverOverviewUiState(
        now = today.atTime(MORNING),
        firstName = SAMPLE_MEMBERS.first(),
        nextUp = sampleNextUp(today),
        sections = DAY_SECTIONS.associateWith { SectionVisibility.SHOWN },
        latestEntry = entry,
        todayMedications = SAMPLE_MEDICATIONS,
        helpActions = HelpAction.entries,
        isLoading = false,
    )

/** Alex and Anne, Alex with the fatigue logged this morning. */
private fun sampleWhoseCare(today: LocalDate, entry: LatestEntry) =
    WhoseCareUiState(
        patients = SAMPLE_FOLLOWED,
        isLoading = false,
        isConfirmed = true,
        news = mapOf(SAMPLE to PatientNews(LatestNews.Logged(entry), isNew = true)),
        today = today,
    )

/** Fatigue, mild, logged by Alex an hour before the sample's time. */
private fun sampleEntry(today: LocalDate): LatestEntry {
  val at = today.atTime(MORNING.minusHours(1))
  return LatestEntry(
      SymptomEntry(
          SAMPLE,
          listOf(SymptomType.FATIGUE),
          at.atZone(ZoneId.systemDefault()).toInstant(),
          strengths = mapOf(SymptomType.FATIGUE to MILD),
      ),
      at,
      symptoms = listOf(SymptomType.FATIGUE to MILD),
      overall = null,
  )
}

/** The people Marc follows, sorted by first name as "Whose care?" lists them. */
private val SAMPLE_FOLLOWED =
    listOf(
        FollowedPatient(SAMPLE, SAMPLE_PATIENT, DAY_SECTIONS.toSet()),
        FollowedPatient("$SAMPLE-2", "Anne", setOf(CarePermission.PLANNING)),
    )

// The strength of the sample fatigue, on the journal's scale of 1 to 10
private const val MILD = 3

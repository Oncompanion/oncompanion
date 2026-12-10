// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.domain.planning.ownPlanning
import com.github.se.oncompanion.model.planning.FakePlanningRepository
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests of the current moment on the 3 days grid of [PlanningScreen], with its ViewModel. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PlanningScreenNowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val zone = ZoneId.of("Europe/Zurich")
  private val date = LocalDate.of(2026, 10, 2)
  private val checkUp =
      PlanningItem(
          PlanningSource.Appointment("a"),
          PlanningTiming.Timed(
              date.atTime(9, 0).atZone(zone).toInstant(),
              date.atTime(11, 0).atZone(zone).toInstant(),
          ),
          "Oncology check-up",
      )

  @Test
  fun theEntryUnderWayReadsAsHappeningNowBesideTheLine() {
    val vm =
        PlanningViewModel(
            ownPlanning(FakePlanningRepository().apply { items.value = listOf(checkUp) }),
            Clock.fixed(date.atTime(10, 0).atZone(zone).toInstant(), zone),
            zone,
            SavedStateHandle(),
        )
    compose.setContent {
      OncompanionTheme {
        PlanningScreen(
            NavigationActions(TestNavHostController(ApplicationProvider.getApplicationContext())),
            vm,
            onOpenAppointment = {},
            onOpenEvent = {},
            onOpenMedication = { _, _ -> },
        )
      }
    }
    compose.onNodeWithTag(C.Tag.planning_view_three_days).performClick()
    compose.onNodeWithTag(C.Tag.planning_grid_now).assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.planningGridBlock(checkUp.key, date.toString()))
        .assertContentDescriptionContains("Happening now", substring = true)
  }
}

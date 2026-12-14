// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.session.SyncState
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.events.EventsContent
import com.github.se.oncompanion.ui.events.EventsUiState
import com.github.se.oncompanion.ui.overview.OverviewContent
import com.github.se.oncompanion.ui.overview.OverviewUiState
import com.github.se.oncompanion.ui.overview.caregiver.CaregiverOverviewActions
import com.github.se.oncompanion.ui.overview.caregiver.CaregiverOverviewContent
import com.github.se.oncompanion.ui.overview.caregiver.CaregiverOverviewUiState
import com.github.se.oncompanion.ui.planning.PlanningActions
import com.github.se.oncompanion.ui.planning.PlanningContent
import com.github.se.oncompanion.ui.planning.PlanningUiState
import com.github.se.oncompanion.ui.prescription.PrescriptionsContent
import com.github.se.oncompanion.ui.prescription.PrescriptionsUiState
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [SyncStatusLine], alone and under the title of each main tab. */
@RunWith(AndroidJUnit4::class)
class SyncStatusLineTest {
  @get:Rule val compose = createComposeRule()

  private val message =
      ApplicationProvider.getApplicationContext<Context>().getString(R.string.sync_status_pending)
  private val now = LocalDateTime.of(2026, 10, 2, 9, 0)
  private val zone = ZoneId.of("Europe/Zurich")

  /** Each main tab's content, by name, showing [SyncState] as its sync status. */
  private val tabs =
      listOf<Pair<String, @Composable (SyncState) -> Unit>>(
          "Overview" to { OverviewContent(OverviewUiState(now), {}, {}, {}, {}, syncStatus = it) },
          "Caregiver's Overview" to
              {
                CaregiverOverviewContent(
                    CaregiverOverviewUiState(now),
                    "Alex",
                    CaregiverOverviewActions(),
                    syncStatus = it,
                )
              },
          "Planning" to
              {
                PlanningContent(
                    PlanningUiState(now.toLocalDate()),
                    now.toLocalDate(),
                    zone,
                    PlanningActions({}, {}, {}, {}, {}),
                    now.atZone(zone).toInstant(),
                    syncStatus = it,
                )
              },
          "Prescriptions" to
              {
                PrescriptionsContent(
                    PrescriptionsUiState(now.toLocalDate()),
                    null,
                    {},
                    {},
                    {},
                    {},
                    syncStatus = it,
                )
              },
          "Events" to { EventsContent(EventsUiState(), {}, syncStatus = it) },
      )

  private var shownTab by mutableIntStateOf(0)
  private var syncStatus by mutableStateOf(SyncState.SYNCED)

  private fun showTabs(fontScale: Float = 1f) {
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale)
      ) {
        OncompanionTheme { key(shownTab) { tabs[shownTab].second(syncStatus) } }
      }
    }
  }

  private fun line() = compose.onNodeWithTag(C.Tag.sync_status_line)

  private fun assertLineFullyVisibleOnEachTab() {
    syncStatus = SyncState.PENDING
    for (index in tabs.indices) {
      shownTab = index
      compose.waitForIdle()
      runCatching { line().assertIsFullyVisible() }
          .onFailure { throw AssertionError("On ${tabs[index].first}: ${it.message}", it) }
    }
  }

  @Test
  fun eachMainTabShowsTheLineOnlyWhileAChangeWaits() {
    showTabs()
    for ((index, tab) in tabs.withIndex()) {
      shownTab = index
      syncStatus = SyncState.SYNCED
      compose.waitForIdle()
      compose.onAllNodesWithTag(C.Tag.sync_status_line).assertCountEquals(0)

      syncStatus = SyncState.PENDING
      compose.waitForIdle()
      runCatching { line().assertIsDisplayed().assertTextEquals(message) }
          .onFailure { throw AssertionError("On ${tab.first}: ${it.message}", it) }
    }
  }

  @Test
  fun talkBackReadsTheLineWhenItAppears() {
    compose.setContent { OncompanionTheme { SyncStatusLine(SyncState.PENDING) } }
    line()
        .assertTextEquals(message)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
  }

  @Test
  fun theIconGrowsWithTheText() {
    var fontScale by mutableStateOf(1f)
    lateinit var density: Density
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale)
      ) {
        density = LocalDensity.current
        OncompanionTheme { SyncStatusLine(SyncState.PENDING) }
      }
    }
    // 18 sp, as tall as the text's font at every size: Android scales large text less than linearly
    for (scale in listOf(1f, 2f)) {
      fontScale = scale
      compose.waitForIdle()
      val size = with(density) { 18.sp.toDp() }
      if (scale > 1f) assertTrue("$size at $scale", size > 18.dp)
      compose
          .onNodeWithTag(C.Tag.sync_status_icon, useUnmergedTree = true)
          .assertHeightIsEqualTo(size)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun inLandscape_theLineIsFullyVisibleOnEachTab() {
    showTabs()
    assertLineFullyVisibleOnEachTab()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun atTwiceTheTextSize_theLineIsFullyVisibleOnEachTab() {
    showTabs(fontScale = 2f)
    assertLineFullyVisibleOnEachTab()
  }
}

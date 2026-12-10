// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.navigation

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoWordIsCut
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.assertTextStyle
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.showNavigationBar
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [BottomNavigationBar], [NavigationRail] and [TopLevelNavigation]. */
@RunWith(AndroidJUnit4::class)
class BottomNavigationBarTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun assertOnlySelected(selectedTab: Tab) {
    Tab.entries.forEach { tab ->
      val node = composeTestRule.onNodeWithTag(tab.testTag)
      if (tab == selectedTab) node.assertIsSelected() else node.assertIsNotSelected()
    }
  }

  @Test
  fun tabs_areInTheM3Order() {
    assertEquals(
        listOf(Tab.OVERVIEW, Tab.PLANNING, Tab.PRESCRIPTIONS, Tab.EVENTS),
        BottomBarUiState().tabs,
    )
  }

  @Test
  fun bar_showsEveryTabWithItsLabel() {
    composeTestRule.setContent {
      BottomNavigationBar(selectedTab = Tab.OVERVIEW, onTabSelected = {})
    }

    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertIsDisplayed()
    Tab.entries.forEach { tab ->
      composeTestRule
          .onNode(hasTestTag(tab.testTag) and hasText(context.getString(tab.label)))
          .assertIsDisplayed()
    }
  }

  @Test
  fun bar_highlightsOnlyTheSelectedTab() {
    var selectedTab by mutableStateOf(Tab.OVERVIEW)
    composeTestRule.setContent {
      BottomNavigationBar(selectedTab = selectedTab, onTabSelected = {})
    }

    Tab.entries.forEach { tab ->
      composeTestRule.runOnIdle { selectedTab = tab }
      assertOnlySelected(tab)
    }
  }

  @Test
  fun everyTab_hasADifferentIconWhenSelected() {
    Tab.entries.forEach { tab ->
      assertNotEquals("${tab.name} uses the same icon when selected", tab.icon, tab.selectedIcon)
    }
  }

  @Test
  fun clickingEachTab_reportsIt() {
    val clicked = mutableListOf<Tab>()
    composeTestRule.setContent {
      BottomNavigationBar(selectedTab = Tab.OVERVIEW, onTabSelected = { clicked += it })
    }

    Tab.entries.forEach { tab -> composeTestRule.onNodeWithTag(tab.testTag).performClick() }

    composeTestRule.runOnIdle { assertEquals(Tab.entries.toList(), clicked) }
  }

  @Test
  fun caregiverMode_hasOnlyOverviewAndEvents() {
    composeTestRule.setContent {
      BottomNavigationBar(
          selectedTab = Tab.OVERVIEW,
          onTabSelected = {},
          state = BottomBarUiState(caregiverMode = true, prescriptionsToReview = 2),
      )
    }

    listOf(Tab.OVERVIEW, Tab.EVENTS).forEach {
      composeTestRule.onNodeWithTag(it.testTag).assertIsDisplayed()
    }
    // The patient's planning and prescriptions open from their day
    listOf(Tab.PLANNING, Tab.PRESCRIPTIONS).forEach {
      composeTestRule.onNodeWithTag(it.testTag).assertDoesNotExist()
    }
    composeTestRule
        .onNodeWithTag(C.Tag.bottom_navigation_prescriptions_badge, useUnmergedTree = true)
        .assertDoesNotExist()
  }

  @Test
  fun badge_saysHowManyPrescriptionsWait_toScreenReadersToo() {
    var count by mutableStateOf(0)
    composeTestRule.setContent {
      BottomNavigationBar(
          selectedTab = Tab.OVERVIEW,
          onTabSelected = {},
          state = BottomBarUiState(prescriptionsToReview = count),
      )
    }
    val badge =
        composeTestRule.onNodeWithTag(
            C.Tag.bottom_navigation_prescriptions_badge,
            useUnmergedTree = true,
        )

    // Nothing waits: no badge
    badge.assertDoesNotExist()
    val cases = listOf(1 to "1 prescription to confirm", 3 to "3 prescriptions to confirm")
    for ((waiting, description) in cases) {
      composeTestRule.runOnIdle { count = waiting }
      badge.assertIsDisplayed().assertContentDescriptionEquals(description)
      composeTestRule
          .onNode(
              hasTestTag(Tab.PRESCRIPTIONS.testTag) and hasText("$waiting"),
              useUnmergedTree = true,
          )
          .assertDoesNotExist()
    }
  }

  // ----- Look (design: M3, "Navigation bar (4 tabs, Speak slot)") -----

  private lateinit var colors: ColorScheme
  private lateinit var labelMedium: TextStyle

  private fun setThemedContent(
      state: BottomBarUiState = BottomBarUiState(),
      fontScale: Float = 1f,
      rail: Boolean = false,
  ) {
    composeTestRule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        OncompanionTheme {
          colors = MaterialTheme.colorScheme
          labelMedium = MaterialTheme.typography.labelMedium
          if (rail) NavigationRail(selectedTab = Tab.OVERVIEW, onTabSelected = {}, state = state)
          else BottomNavigationBar(selectedTab = Tab.OVERVIEW, onTabSelected = {}, state = state)
        }
      }
    }
  }

  // Real text drawing: Robolectric otherwise gives every label the same made-up height
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun bar_is80dpTall() {
    setThemedContent()

    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertHeightIsEqualTo(80.dp)
  }

  @Test
  fun labels_areLabelMedium_selectedInInk_theOthersInSlate() {
    setThemedContent()

    for (tab in Tab.entries) {
      val color = if (tab == Tab.OVERVIEW) colors.onSurface else colors.onSurfaceVariant
      composeTestRule
          .onNodeWithText(context.getString(tab.label), useUnmergedTree = true)
          .assertTextStyle(labelMedium, color)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun selectedTab_hasA64dpWideDawnIndicator() {
    setThemedContent()

    // The first of four 90dp tabs: its indicator is centered, from x = 13 to 77
    val bar = composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar)
    val cases =
        listOf(
            Triple("left of the indicator", 11.dp, colors.surfaceContainer),
            Triple("inside its left end", 15.dp, colors.secondaryContainer),
            Triple("unselected tab", 135.dp, colors.surfaceContainer),
        )
    for ((name, x, expected) in cases) assertSameColor(name, expected, bar.colorAt(x, 28.dp))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun badge_isTealAndRisesAboveTheIndicatorUncut() {
    setThemedContent(BottomBarUiState(prescriptionsToReview = 1))

    // The count badge overlaps the indicator's top edge, so it must not be clipped by it
    val bar = composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar)
    val badge =
        composeTestRule
            .onNodeWithTag(C.Tag.bottom_navigation_prescriptions_badge, useUnmergedTree = true)
            .fetchSemanticsNode()
    val density = badge.layoutInfo.density
    val barTop = bar.fetchSemanticsNode().positionInRoot
    with(density) {
      val x = (badge.positionInRoot.x - barTop.x + badge.size.width / 2f).toDp()
      val top = (badge.positionInRoot.y - barTop.y).toDp()
      assertTrue("The badge starts at $top, inside the indicator", top < 12.dp)
      assertSameColor("top of the badge", colors.primary, bar.colorAt(x, top + 2.dp))
    }
  }

  /** The size each label is drawn at, failing if it isn't whole on its one line. */
  private fun labelSizes(): List<TextUnit> =
      Tab.entries.map { tab ->
        val label =
            composeTestRule.onNodeWithText(context.getString(tab.label), useUnmergedTree = true)
        label.assertNoWordIsCut()
        val layout = label.textLayout()
        assertEquals(
            "${tab.name} label is cut",
            layout.layoutInput.text.length,
            layout.getLineEnd(0),
        )
        layout.layoutInput.style.fontSize
      }

  // Real text measurement, so a label that doesn't fit is cut as on a phone
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun largestFont_onAPhone_shrinksEveryLabelAlike_toKeepThemWhole() {
    setThemedContent(fontScale = 2f)

    val sizes = labelSizes()
    assertEquals("labels of different sizes: $sizes", 1, sizes.distinct().size)
    // They only shrink as much as needed: labelMedium's 12 sp fits a 90 dp tab, so never below it
    val drawnSp = sizes.first().value * 2f
    assertTrue("labels drawn at $drawnSp sp, smaller than the default", drawnSp >= 12f)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w280dp-h560dp-xhdpi")
  fun largestFont_onANarrowPhone_keepsEveryLabelWhole_neverBelow11dp() {
    setThemedContent(fontScale = 2f)

    // 70 dp tabs: the labels shrink to the floor, and no further, to stay readable, yet stay whole
    for ((tab, size) in Tab.entries.zip(labelSizes())) {
      val drawnDp = size.value * 2f
      assertTrue("${tab.name} drawn at $drawnDp dp", drawnDp >= 11f - 0.01f)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_showsEveryTabWhole_atTheFullLargestFont() {
    setThemedContent(BottomBarUiState(prescriptionsToReview = 1), fontScale = 2f)

    // Wide tabs: the labels keep the user's font size
    assertEquals(List(Tab.entries.size) { labelMedium.fontSize }, labelSizes())
    Tab.entries.forEach { composeTestRule.onNodeWithTag(it.testTag).assertIsFullyVisible() }
    composeTestRule
        .onNodeWithTag(C.Tag.bottom_navigation_prescriptions_badge, useUnmergedTree = true)
        .assertIsDisplayed()
  }

  // ----- Rail on a short window -----

  private fun setTopLevelScreen() {
    composeTestRule.setContent {
      TopLevelNavigation(selectedTab = Tab.OVERVIEW, onTabSelected = {}) { bottomBar ->
        Scaffold(bottomBar = bottomBar ?: {}) { padding ->
          Text("Screen", Modifier.padding(padding))
        }
      }
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun topLevelScreen_inLandscape_showsTheRail_andNoBar() {
    setTopLevelScreen()

    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertDoesNotExist()
    composeTestRule.onNodeWithText("Screen").assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = PHONE)
  fun topLevelScreen_inPortrait_showsTheBar_andNoRail() {
    setTopLevelScreen()

    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertDoesNotExist()
  }

  /** A window whose height the test changes, as when the phone is turned or split. */
  private class ResizableWindow(height: Int) : WindowInfo {
    var height by mutableIntStateOf(height)
    override val isWindowFocused = true
    override val containerSize: IntSize
      get() = IntSize(1000, height)
  }

  @Test
  fun topLevelScreen_keepsItsState_whenTheWindowCrossesTheLimit() {
    val window = ResizableWindow(height = 2000)
    val clicked = mutableListOf<Tab>()
    composeTestRule.setContent {
      CompositionLocalProvider(LocalWindowInfo provides window, LocalDensity provides Density(1f)) {
        TopLevelNavigation(selectedTab = Tab.PLANNING, onTabSelected = { clicked += it }) {
            bottomBar ->
          Scaffold(bottomBar = bottomBar ?: {}) { padding ->
            var taps by remember { mutableIntStateOf(0) }
            Text("Taps: $taps", Modifier.padding(padding).clickable { taps++ })
          }
        }
      }
    }
    composeTestRule.onNodeWithText("Taps: 0").performClick()

    // Short, tall, then short again: the screen keeps what the user did through each switch, and
    // only one navigation shows, on the same tab, with its tabs still working
    for ((height, isRail) in listOf(400 to true, 2000 to false, 400 to true)) {
      window.height = height
      val where = if (isRail) "rail at $height" else "bar at $height"
      composeTestRule.onNodeWithText("Taps: 1").assertIsDisplayed()
      composeTestRule
          .onNodeWithTag(if (isRail) C.Tag.navigation_rail else C.Tag.bottom_navigation_bar)
          .assertIsDisplayed()
      composeTestRule
          .onNodeWithTag(if (isRail) C.Tag.bottom_navigation_bar else C.Tag.navigation_rail)
          .assertDoesNotExist()
      assertOnlySelected(Tab.PLANNING)
      composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).performClick()
      assertEquals(where, listOf(Tab.EVENTS), clicked)
      clicked.clear()
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun rail_clearsTheStartSideInsets_andTheScreenBesideItDoesntPadThemAgain() {
    var direction by mutableStateOf(LayoutDirection.Ltr)
    composeTestRule.setContent {
      CompositionLocalProvider(LocalLayoutDirection provides direction) {
        TopLevelNavigation(selectedTab = Tab.OVERVIEW, onTabSelected = {}) { bottomBar ->
          Scaffold(bottomBar = bottomBar ?: {}) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).testTag(SCREEN))
          }
        }
      }
    }
    val inset = with(composeTestRule.density) { 48.dp.roundToPx() }
    val width = composeTestRule.onRoot().fetchSemanticsNode().size.width.toFloat()
    val types =
        mapOf(
            "3-button navigation" to WindowInsetsCompat.Type.navigationBars(),
            "camera cutout" to WindowInsetsCompat.Type.displayCutout(),
        )
    // The start side is the left one, or the right one in a right-to-left language
    for (rtl in listOf(false, true)) {
      composeTestRule.runOnIdle {
        direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
      }
      for ((name, type) in types) {
        composeTestRule.showNavigationBar(
            if (rtl) Insets.of(0, 0, inset, 0) else Insets.of(inset, 0, 0, 0),
            type,
        )
        val where = "$name, ${if (rtl) "right to left" else "left to right"}"
        val rail = boundsOf(C.Tag.navigation_rail)
        val tab = boundsOf(Tab.OVERVIEW.testTag)
        val screen = boundsOf(SCREEN)
        if (rtl) {
          assertEquals("$where: the rail isn't on the right", width, rail.right, 1f)
          assertTrue("$where: the tab is under the inset", tab.right <= width - inset)
          assertEquals("$where: the screen pads the inset again", rail.left, screen.right, 1f)
        } else {
          assertEquals("$where: the rail isn't on the left", 0f, rail.left, 1f)
          assertTrue("$where: the tab is under the inset", tab.left >= inset)
          assertEquals("$where: the screen pads the inset again", rail.right, screen.left, 1f)
        }
      }
    }
  }

  private fun boundsOf(tag: String) =
      composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

  /** Shows the patient's tabs with [selected], in a [window] where the rail can't fit them all. */
  private fun setShortWindowScreen(window: ResizableWindow, selected: Tab) {
    composeTestRule.setContent {
      CompositionLocalProvider(LocalWindowInfo provides window, LocalDensity provides Density(1f)) {
        Box(Modifier.height(window.height.toDp())) {
          TopLevelNavigation(selectedTab = selected, onTabSelected = {}) { bottomBar ->
            Scaffold(bottomBar = bottomBar ?: {}) { padding ->
              Text("Screen", Modifier.padding(padding))
            }
          }
        }
      }
    }
  }

  @Test
  fun rail_tooShortForItsTabs_showsTheSelectedOne_fromTheStart() {
    setShortWindowScreen(ResizableWindow(height = SHORT_SPLIT_SCREEN), Tab.EVENTS)

    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertIsDisplayed()
    composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).assertIsFullyVisible()
  }

  @Test
  fun rail_tooShortForItsTabs_showsTheSelectedOne_afterTheBar() {
    val window = ResizableWindow(height = 2000)
    setShortWindowScreen(window, Tab.EVENTS)
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertIsDisplayed()

    window.height = SHORT_SPLIT_SCREEN

    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertIsDisplayed()
    composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).assertIsFullyVisible()
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun rail_showsEveryTab_highlightsOnlyTheSelectedOne_andReportsClicks() {
    var selectedTab by mutableStateOf(Tab.OVERVIEW)
    val clicked = mutableListOf<Tab>()
    composeTestRule.setContent {
      NavigationRail(selectedTab = selectedTab, onTabSelected = { clicked += it })
    }

    Tab.entries.forEach { tab ->
      composeTestRule
          .onNode(hasTestTag(tab.testTag) and hasText(context.getString(tab.label)))
          .assertIsDisplayed()
      composeTestRule.runOnIdle { selectedTab = tab }
      assertOnlySelected(tab)
      composeTestRule.onNodeWithTag(tab.testTag).performClick()
    }
    composeTestRule.runOnIdle { assertEquals(Tab.entries.toList(), clicked) }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun rail_showsTheBadgeToThePatient_andOnlyTwoTabsToACaregiver() {
    var caregiverMode by mutableStateOf(false)
    composeTestRule.setContent {
      NavigationRail(
          selectedTab = Tab.OVERVIEW,
          onTabSelected = {},
          state = BottomBarUiState(caregiverMode, prescriptionsToReview = 2),
      )
    }
    val badge =
        composeTestRule.onNodeWithTag(
            C.Tag.bottom_navigation_prescriptions_badge,
            useUnmergedTree = true,
        )

    badge.assertIsDisplayed().assertContentDescriptionEquals("2 prescriptions to confirm")
    composeTestRule.runOnIdle { caregiverMode = true }
    listOf(Tab.OVERVIEW, Tab.EVENTS).forEach {
      composeTestRule.onNodeWithTag(it.testTag).assertIsDisplayed()
    }
    listOf(Tab.PLANNING, Tab.PRESCRIPTIONS).forEach {
      composeTestRule.onNodeWithTag(it.testTag).assertDoesNotExist()
    }
    badge.assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun rail_is96dpWide() {
    setThemedContent(rail = true)

    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertWidthIsEqualTo(96.dp)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun rail_selectedTab_hasA56dpWideDawnIndicator() {
    setThemedContent(rail = true)

    // The first tab's indicator is centered in the 96 dp rail, from x = 20 to 76, y = 20 to 52
    val rail = composeTestRule.onNodeWithTag(C.Tag.navigation_rail)
    val cases =
        listOf(
            Triple("left of the indicator", 18.dp, colors.surface),
            Triple("inside its left end", 22.dp, colors.secondaryContainer),
            Triple("inside its right end", 74.dp, colors.secondaryContainer),
            Triple("right of the indicator", 78.dp, colors.surface),
        )
    for ((name, x, expected) in cases) assertSameColor(name, expected, rail.colorAt(x, 36.dp))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun rail_atTheLargestFont_onASmallLandscapePhone_keepsEveryLabelWholeAndReachable() {
    setThemedContent(BottomBarUiState(prescriptionsToReview = 1), fontScale = 2f, rail = true)

    val sizes = labelSizes()
    assertEquals("labels of different sizes: $sizes", 1, sizes.distinct().size)
    // The tabs are taller than the window: the rail scrolls to each of them
    Tab.entries.forEach {
      composeTestRule.onNodeWithTag(it.testTag).performScrollTo().assertIsFullyVisible()
    }
    composeTestRule
        .onNodeWithTag(C.Tag.bottom_navigation_prescriptions_badge, useUnmergedTree = true)
        .performScrollTo()
        .assertIsDisplayed()
  }

  private fun Int.toDp() = with(Density(1f)) { this@toDp.toDp() }

  private companion object {
    /** A split-screen window, in pixels at density 1, shorter than the rail's four tabs. */
    const val SHORT_SPLIT_SCREEN = 200

    /** The screen's content beside the rail. */
    const val SCREEN = "screen"
  }
}

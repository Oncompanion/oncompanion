// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.carecircle.ChosenPatient
import com.github.se.oncompanion.ui.carecircle.FollowedPatient
import com.github.se.oncompanion.ui.carecircle.LakeBoats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Tests of [CaregiverLake], on a phone wider than the Figma's 390 dp lake. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h915dp")
class CaregiverLakeTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun person(uid: String, name: String) =
      FollowedPatient(uid, name, setOf(CarePermission.PLANNING))

  private val anne = person("p-anne", "Anne")
  private val alex = person("p-alex", "Alex")
  private val jean = person("p-jean", "Jean")

  private val calls = mutableListOf<String>()

  /** Who is shown and who sails behind, changed by the tests. */
  private var lake by mutableStateOf(ChosenPatient(anne.uid, anne.firstName) to LakeBoats())

  /** Shows the lake; returns how to show it again, after the activity is recreated. */
  private fun show(animate: Boolean = true): () -> Unit {
    val content = {
      compose.activity.setContent {
        // The Figma's lake, 390 × 315
        Box(Modifier.size(390.dp, 315.dp)) {
          CaregiverLake(
              shown = lake.first,
              boats = lake.second,
              onChoose = { calls += "choose ${it.firstName}" },
              onOpenWhoseCare = { calls += "whose care" },
              modifier = Modifier.size(390.dp, 315.dp),
              animate = animate,
          )
        }
      }
    }
    compose.runOnUiThread(content)
    return content
  }

  private fun boat(uid: String): Rect =
      compose.onNodeWithTag(C.Tag.caregiverLakeBoat(uid), useUnmergedTree = true).let {
        val bounds = it.getUnclippedBoundsInRoot()
        Rect(bounds.left.value, bounds.top.value, bounds.right.value, bounds.bottom.value)
      }

  @Test
  fun eachNumberOfPeople_sailsTheFigmasBoats() {
    show()
    // Who else sails, then the tags that must be there and those that must not
    val cases =
        listOf(
            LakeBoats() to listOf(C.Tag.caregiver_lake_shown),
            LakeBoats(back = alex) to
                listOf(C.Tag.caregiver_lake_shown, C.Tag.caregiverLakeSwitch(alex.uid)),
            LakeBoats(back = alex, far = jean, more = 1) to
                listOf(
                    C.Tag.caregiver_lake_shown,
                    C.Tag.caregiverLakeSwitch(alex.uid),
                    C.Tag.caregiver_lake_more,
                ),
        )
    val every =
        listOf(
            C.Tag.caregiver_lake_shown,
            C.Tag.caregiverLakeSwitch(alex.uid),
            C.Tag.caregiver_lake_more,
        )
    for ((boats, expected) in cases) {
      lake = lake.first to boats
      compose.waitForIdle()
      every.forEach { tag ->
        val node = compose.onNodeWithTag(tag, useUnmergedTree = true)
        if (tag in expected) node.assertExists() else node.assertDoesNotExist()
      }
    }
  }

  @Test
  fun theFrontBoat_isCentered_andTheOthersSailBehind_rightThenLeft() {
    lake = lake.first to LakeBoats(back = alex, far = jean, more = 1)
    show()

    val front = boat(anne.uid)
    val back = boat(alex.uid)
    val far = boat(jean.uid)
    assertEquals(195f, front.center.x, 1f)
    // Smaller the further back, and higher on the water
    assertTrue(back.height < front.height && far.height < back.height)
    assertTrue(back.bottom < front.bottom && far.bottom < back.bottom)
    assertTrue(back.center.x > front.center.x && far.center.x < front.center.x)
  }

  @Test
  fun labelsAndScreenReaders_sayWhoseBoatAndWhatTappingDoes() {
    lake = lake.first to LakeBoats(back = alex, far = jean, more = 3)
    show()

    compose
        .onNodeWithTag(C.Tag.caregiver_lake_shown, useUnmergedTree = true)
        .assertContentDescriptionEquals("Anne, day shown")
        .assertHasNoClickAction()
    compose
        .onNodeWithTag(C.Tag.caregiverLakeSwitch(alex.uid))
        .assertContentDescriptionEquals("Show Alex's day")
    compose
        .onNodeWithTag(C.Tag.caregiver_lake_more)
        .assertContentDescriptionEquals("3 more people, choose whose care to follow")
    compose.onNodeWithText("3 more", useUnmergedTree = true).assertExists()
    // The labels behind are read by the targets over them, not twice
    listOf("Alex", "3 more").forEach {
      compose
          .onNodeWithText(it, useUnmergedTree = true)
          .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility))
    }
    // One for a single person
    lake = lake.first to LakeBoats(back = alex, far = jean, more = 1)
    compose.onNodeWithText("1 more", useUnmergedTree = true).assertExists()
    compose
        .onNodeWithTag(C.Tag.caregiver_lake_more)
        .assertContentDescriptionEquals("1 more person, choose whose care to follow")
  }

  @Test
  fun theBoatBehind_showsItsDay_andTheFarOne_opensWhoseCare() {
    lake = lake.first to LakeBoats(back = alex, far = jean, more = 1)
    show()

    compose.onNodeWithTag(C.Tag.caregiverLakeSwitch(alex.uid)).performClick()
    compose.onNodeWithTag(C.Tag.caregiver_lake_more).performClick()

    assertEquals(listOf("choose Alex", "whose care"), calls)
  }

  @Test
  fun aSwitch_floatsTheBoatToTheFront_andItCantBeTappedWhileItSails() {
    lake = lake.first to LakeBoats(back = alex)
    show()
    val front = boat(anne.uid)
    val back = boat(alex.uid)
    compose.mainClock.autoAdvance = false

    // Alex's day is shown: Alex sails to the front, Anne behind
    lake = ChosenPatient(alex.uid, alex.firstName) to LakeBoats(back = anne)
    // A state set from the test reaches the lake at the next recomposition
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(SAIL_MILLIS / 2L)
    val halfway = boat(alex.uid)
    assertTrue(halfway.center.x < back.center.x && halfway.center.x > front.center.x)
    // No label while the boats sail, so none crosses a boat
    compose.onNodeWithTag(C.Tag.caregiver_lake_shown, useUnmergedTree = true).assertDoesNotExist()
    // A second quick tap on the boat now behind doesn't switch back
    compose.onNodeWithTag(C.Tag.caregiverLakeSwitch(anne.uid)).performClick()
    compose.mainClock.advanceTimeBy(SAIL_MILLIS.toLong())

    assertEquals(front, boat(alex.uid))
    assertEquals(back, boat(anne.uid))
    assertEquals(emptyList<String>(), calls)
    // In place: the label is back, beside the boat now in front
    compose
        .onNodeWithTag(C.Tag.caregiver_lake_shown, useUnmergedTree = true)
        .assertContentDescriptionEquals("Alex, day shown")
    compose.mainClock.autoAdvance = true
    compose.onNodeWithTag(C.Tag.caregiverLakeSwitch(anne.uid)).performClick()
    assertEquals(listOf("choose Anne"), calls)
  }

  @Test
  fun withoutAnimations_theBoatsAreDrawnInPlace() {
    lake = lake.first to LakeBoats(back = alex)
    show(animate = false)
    val front = boat(anne.uid)
    compose.mainClock.autoAdvance = false

    lake = ChosenPatient(alex.uid, alex.firstName) to LakeBoats(back = anne)
    compose.waitForIdle()
    compose.mainClock.advanceTimeByFrame()
    compose.mainClock.advanceTimeByFrame()

    assertEquals(front, boat(alex.uid))
    assertNotEquals(front, boat(anne.uid))
  }

  @Test
  fun theLabels_showTheFirstName_orHowManyMore() {
    lake = lake.first to LakeBoats(back = alex, far = jean, more = 2)
    show()

    compose.onNodeWithText("Anne", useUnmergedTree = true).assertTextEquals("Anne")
    compose.onNodeWithText("Alex", useUnmergedTree = true).assertExists()
    compose.onNodeWithText("2 more", useUnmergedTree = true).assertExists()
    // Jean's name is in "Whose care?", not on the lake
    compose.onNodeWithText("Jean", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun thePhoneTurnedWhileABoatSails_itIsInPlace_andTheOtherCanBeTapped() {
    lake = lake.first to LakeBoats(back = alex)
    val content = show()
    val front = boat(anne.uid)
    compose.mainClock.autoAdvance = false
    lake = ChosenPatient(alex.uid, alex.firstName) to LakeBoats(back = anne)
    // A state set from the test reaches the lake at the next recomposition
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(SAIL_MILLIS / 2L)

    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(content)
    compose.mainClock.advanceTimeByFrame()

    assertEquals(front, boat(alex.uid))
    compose.mainClock.autoAdvance = true
    compose.onNodeWithTag(C.Tag.caregiverLakeSwitch(anne.uid)).performClick()
    assertEquals(listOf("choose Anne"), calls)
  }
}

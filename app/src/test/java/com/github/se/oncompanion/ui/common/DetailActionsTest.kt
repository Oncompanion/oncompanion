// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.assertTextStyle
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.buttonLabel
import com.github.se.oncompanion.ui.theme.lakeColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [DetailActions]. */
@RunWith(AndroidJUnit4::class)
class DetailActionsTest {

  @get:Rule val composeTestRule = createComposeRule()

  private var edits = 0
  private var deletes = 0

  /** A detail of [rows] rows of 80dp: 30 of them never fit on a phone. */
  private fun setContent(rows: Int = 1, showActions: Boolean = true) {
    composeTestRule.setContent {
      DetailWithActions(
          showActions = showActions,
          contentTestTag = CONTENT,
          actions = {
            DetailActions(
                editLabel = "Edit item",
                deleteLabel = "Delete item",
                onEdit = { edits++ },
                onDelete = { deletes++ },
                tags = TAGS,
            )
          },
      ) {
        Column { repeat(rows) { Text("Row $it", Modifier.height(80.dp).testTag(row(it))) } }
      }
    }
  }

  private fun row(index: Int) = "row_$index"

  private fun yOf(tag: String) =
      composeTestRule
          .onNodeWithTag(tag, useUnmergedTree = true)
          .fetchSemanticsNode()
          .positionInRoot
          .y

  @Test
  fun actions_showTheirLabels_editAboveDelete_andCallBack() {
    setContent()

    // A button merges its label into itself
    composeTestRule.onNode(hasTestTag(TAGS.edit) and hasText("Edit item")).assertIsDisplayed()
    composeTestRule.onNode(hasTestTag(TAGS.delete) and hasText("Delete item")).assertIsDisplayed()
    assertTrue(yOf(TAGS.edit) < yOf(TAGS.delete))

    composeTestRule.onNodeWithTag(TAGS.edit).performClick()
    composeTestRule.onNodeWithTag(TAGS.delete).performClick()

    assertEquals(1, edits)
    assertEquals(1, deletes)
  }

  @Test
  fun hiddenActions_showOnlyTheContent() {
    setContent(showActions = false)

    composeTestRule.onNodeWithTag(row(0)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(TAGS.edit).assertDoesNotExist()
    composeTestRule.onNodeWithTag(TAGS.delete).assertDoesNotExist()
  }

  @Test
  fun portrait_actionsStayOnScreen_whileALongDetailScrolls() {
    setContent(rows = 30)

    composeTestRule.onNodeWithTag(TAGS.delete).assertIsFullyVisible()
    composeTestRule.onNodeWithTag(row(29)).assertIsNotDisplayed()

    composeTestRule.onNodeWithTag(CONTENT).performScrollToNode(hasTestTag(row(29)))

    composeTestRule.onNodeWithTag(row(29)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(TAGS.delete).assertIsFullyVisible()
    assertTrue(yOf(row(29)) < yOf(TAGS.edit))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun shortWindow_actionsScrollAfterALongDetail_soItKeepsTheWholeHeight() {
    setContent(rows = 30)

    // Not pinned: the detail starts at the top and fills the window
    composeTestRule.onNodeWithTag(TAGS.edit).assertIsNotDisplayed()

    composeTestRule.onNodeWithTag(CONTENT).performScrollToNode(hasTestTag(TAGS.delete))

    composeTestRule.onNodeWithTag(TAGS.delete).assertIsDisplayed()
    assertTrue(yOf(row(29)) < yOf(TAGS.edit))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun shortWindow_shortDetail_showsTheActionsWithoutScrolling() {
    setContent(rows = 1)

    composeTestRule.onNodeWithTag(TAGS.edit).assertIsDisplayed()
    composeTestRule.onNodeWithTag(TAGS.delete).assertIsFullyVisible()
  }

  /** An edit-only feature exposes no inactive Delete action. */
  @Test
  fun editOnlyShowsAndDispatchesEdit() {
    composeTestRule.setContent {
      DetailActions("Edit item", "Delete item", onEdit = { edits++ }, tags = TAGS)
    }
    composeTestRule.onNodeWithTag(TAGS.delete).assertDoesNotExist()
    composeTestRule.onNodeWithTag(TAGS.edit).performClick()
    assertEquals(1, edits)
  }

  /** A delete-only feature exposes no inactive Edit action. */
  @Test
  fun deleteOnlyShowsAndDispatchesDelete() {
    composeTestRule.setContent {
      DetailActions("Edit item", "Delete item", onDelete = { deletes++ }, tags = TAGS)
    }
    composeTestRule.onNodeWithTag(TAGS.edit).assertDoesNotExist()
    composeTestRule.onNodeWithTag(TAGS.delete).performClick()
    assertEquals(1, deletes)
  }

  /** No callbacks means no action buttons or placeholder actions. */
  @Test
  fun noCallbacksShowNoActions() {
    composeTestRule.setContent { DetailActions("Edit item", "Delete item", tags = TAGS) }
    composeTestRule.onNodeWithTag(TAGS.edit).assertDoesNotExist()
    composeTestRule.onNodeWithTag(TAGS.delete).assertDoesNotExist()
  }

  // ----- Look (design: Brand & Theme, "Bottom actions") -----

  private lateinit var colors: ColorScheme
  private lateinit var buttonLabel: TextStyle
  private var primaryText = Color.Unspecified

  /** Both actions at the bottom of a short detail, on the theme's surface. */
  private fun setThemedContent() {
    composeTestRule.setContent {
      OncompanionTheme {
        colors = MaterialTheme.colorScheme
        buttonLabel = MaterialTheme.typography.buttonLabel
        primaryText = MaterialTheme.lakeColors.primaryText
        Surface(color = MaterialTheme.colorScheme.surface) {
          DetailWithActions(
              showActions = true,
              contentTestTag = CONTENT,
              actions = {
                DetailActions("Edit item", "Delete item", { edits++ }, { deletes++ }, TAGS)
              },
          ) {
            Text("Row")
          }
        }
      }
    }
  }

  @Test
  fun actions_areFullWidth56dpButtons_8dpApart_24dpAboveTheBottom() {
    setThemedContent()

    val screen = composeTestRule.onRoot().getUnclippedBoundsInRoot()
    val edit = composeTestRule.onNodeWithTag(TAGS.edit).getUnclippedBoundsInRoot()
    val delete = composeTestRule.onNodeWithTag(TAGS.delete).getUnclippedBoundsInRoot()
    for ((name, button) in listOf("Edit" to edit, "Delete" to delete)) {
      assertEquals("$name height", 56.dp, button.bottom - button.top)
      assertEquals("$name left margin", 16.dp, button.left - screen.left)
      assertEquals("$name right margin", 16.dp, screen.right - button.right)
    }
    assertEquals(8.dp, delete.top - edit.bottom)
    assertEquals(24.dp, screen.bottom - delete.bottom)
  }

  @Test
  fun bothLabels_useTheFigmaButtonLabel_inPrimaryText() {
    setThemedContent()

    for (label in listOf("Edit item", "Delete item")) {
      composeTestRule
          .onNodeWithText(label, useUnmergedTree = true)
          .assertTextStyle(buttonLabel, primaryText)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun edit_hasTheFigma1_5dpOutlineBorder() {
    setThemedContent()

    val edit = composeTestRule.onNodeWithTag(TAGS.edit)
    edit.assertHeightIsEqualTo(56.dp)
    // At the middle of the top edge: on the border, then just inside it
    val width = edit.getUnclippedBoundsInRoot().let { it.right - it.left }
    assertSameColor("border", colors.outline, edit.colorAt(width / 2, 0.5.dp))
    assertSameColor("inside", colors.surface, edit.colorAt(width / 2, 2.5.dp))
  }

  private companion object {
    const val CONTENT = "content"
    val TAGS = DetailActionTags(edit = "edit", delete = "delete")
  }
}

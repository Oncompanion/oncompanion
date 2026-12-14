// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.profile

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoTextIsClipped
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Verifies the Profile card hierarchy and the form's fixed portrait actions. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class ProfileLayoutTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun profileUsesLakeBoatAndOneInsetInformationCardInBothThemesAndRoles() {
    var dark by mutableStateOf(false)
    var role by mutableStateOf(Role.PATIENT)
    var cardColor = Color.Unspecified
    var pageColor = Color.Unspecified
    var dividerColor = Color.Unspecified
    compose.setContent {
      OncompanionTheme(darkTheme = dark) {
        cardColor = MaterialTheme.colorScheme.surfaceContainerLowest
        pageColor = MaterialTheme.colorScheme.surface
        dividerColor = MaterialTheme.colorScheme.outlineVariant
        ProfileContent(
            ProfileUiState.Loaded(
                ProfileDetails(
                    "Alex",
                    "Martin",
                    if (role == Role.PATIENT) "BREAST" else null,
                    "alex@example.com",
                    Instant.parse("2026-09-01T12:00:00Z"),
                    if (role == Role.PATIENT) "HUG" else null,
                    role = role,
                )
            ),
            {},
            {},
            {},
            {},
            {},
            {},
            onSettings = {},
        )
      }
    }
    for ((night, currentRole) in
        listOf(
            false to Role.PATIENT,
            true to Role.PATIENT,
            false to Role.CAREGIVER,
            true to Role.CAREGIVER,
        )) {
      compose.runOnIdle {
        dark = night
        role = currentRole
      }
      compose.onNodeWithTag(C.Tag.profile_top_bar).assertHeightIsEqualTo(100.dp)
      val boat = compose.onNodeWithTag(C.Tag.profile_initial).getUnclippedBoundsInRoot()
      val name = compose.onNodeWithTag(C.Tag.profile_name).getUnclippedBoundsInRoot()
      assertTrue("Boat sits beside the identity", boat.right < name.left)
      val card = compose.onNodeWithTag(C.Tag.profile_information_card)
      assertEquals(16.dp, card.getUnclippedBoundsInRoot().left)
      assertSameColor("Information card", cardColor, card.colorAt(20.dp, 4.dp))
      assertSameColor("Rounded card corner", pageColor, card.colorAt(0.dp, 0.dp))
      val first = compose.onNodeWithTag(C.Tag.profile_first_name).getUnclippedBoundsInRoot()
      val cardBounds = card.getUnclippedBoundsInRoot()
      val dividerY = first.bottom - cardBounds.top
      assertSameColor("Inset divider", dividerColor, card.colorAt(20.dp, dividerY))
      assertSameColor("Divider leaves the card edge clear", cardColor, card.colorAt(4.dp, dividerY))
      val value =
          compose.onNode(hasText("Alex") and hasAnyAncestor(hasTestTag(C.Tag.profile_first_name)))
      val label = compose.onNodeWithText("First name")
      assertTrue(
          "Value is above its label",
          value.getUnclippedBoundsInRoot().bottom <= label.getUnclippedBoundsInRoot().top,
      )
      compose.onNodeWithTag(C.Tag.profile_settings).performScrollTo().assertIsFullyVisible()
      compose.onNodeWithTag(C.Tag.profile_edit).assertIsFullyVisible()
      compose.onNodeWithTag(C.Tag.profile_sign_out).assertIsFullyVisible()
      compose.assertNoTextIsClipped()
      // Return to the identity before measuring the next theme/role.
      compose.onNodeWithTag(C.Tag.profile_header).performScrollTo()
    }
  }

  @Test
  fun editActionsStayAtTheBottomWhileTheFieldsScrollForBothRoles() {
    var patient by mutableStateOf(true)
    var dark by mutableStateOf(false)
    var saves = 0
    var cancels = 0
    compose.setContent {
      OncompanionTheme(darkTheme = dark) {
        EditProfileContent(
            EditProfileUiState(
                EditProfileStatus.READY,
                "Alex",
                "Martin",
                "BREAST",
                hospital = "HUG",
                isPatient = patient,
                today = LocalDate.of(2026, 12, 13),
            ),
            onBack = { cancels++ },
            onRetry = {},
            onFirstNameChange = {},
            onFamilyNameChange = {},
            onDateOfBirthChange = {},
            onDateOfBirthTyped = { _, _ -> },
            onCancerTypeChange = {},
            onSave = { saves++ },
            onHospitalChange = {},
        )
      }
    }
    for ((isPatient, night) in listOf(true to false, true to true, false to false, false to true)) {
      compose.runOnIdle {
        patient = isPatient
        dark = night
      }
      compose.onNodeWithTag(C.Tag.edit_profile_top_bar).assertHeightIsEqualTo(100.dp)
      val save = compose.onNodeWithTag(C.Tag.edit_profile_save)
      val cancel = compose.onNodeWithTag(C.Tag.edit_profile_cancel)
      val before = save.getUnclippedBoundsInRoot()
      val lastField = if (isPatient) C.Tag.hospital_search else C.Tag.edit_profile_date_of_birth
      compose.onNodeWithTag(lastField).performScrollTo().assertIsFullyVisible()
      assertEquals("Save stays pinned when fields scroll", before, save.getUnclippedBoundsInRoot())
      val root = compose.onRoot().getUnclippedBoundsInRoot()
      assertEquals(16.dp, before.left)
      assertEquals(24.dp, root.bottom - cancel.getUnclippedBoundsInRoot().bottom)
      assertEquals(8.dp, cancel.getUnclippedBoundsInRoot().top - before.bottom)
      save.assertIsFullyVisible()
      cancel.assertIsFullyVisible()
      save.performClick()
      cancel.performClick()
      compose.assertNoTextIsClipped()
    }
    assertEquals(4, saves)
    assertEquals(4, cancels)
  }
}

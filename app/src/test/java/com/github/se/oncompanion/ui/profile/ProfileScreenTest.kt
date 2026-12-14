// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.profile

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LakeButtonDefaults
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class ProfileScreenAuthRepository(private val user: AuthUser) : AuthRepository {
  override val currentUser: AuthUser?
    get() = user

  override fun observeCurrentUser(): Flow<AuthUser?> = flowOf(user)

  override suspend fun signInWithGoogle(idToken: String): AuthUser = error("unused")

  override fun signOut() = Unit
}

/** Tests of [ProfileScreen]. */
@RunWith(AndroidJUnit4::class)
class ProfileScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun string(id: Int, vararg args: Any): String =
      ApplicationProvider.getApplicationContext<Context>().getString(id, *args)

  private fun setContent(
      state: ProfileUiState,
      onBack: () -> Unit = {},
      onRetry: () -> Unit = {},
      formats: DateTimeFormats? = null,
  ) {
    composeTestRule.setContent {
      CompositionLocalProvider(LocalDateTimeFormats provides formats) {
        ProfileContent(
            uiState = state,
            onBack = onBack,
            onRetry = onRetry,
            onEdit = {},
            onSignOut = {},
            onCancelSignOut = {},
            onConfirmSignOut = {},
            onSettings = {},
        )
      }
    }
  }

  @Test
  fun loadingState_showsProfileTitleAndProgress() {
    setContent(ProfileUiState.Loading)

    composeTestRule.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
    composeTestRule.onNodeWithText("My profile").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_loading).assertIsDisplayed()
  }

  @Test
  fun signedOutState_explainsProfileRequiresSignIn() {
    setContent(ProfileUiState.SignedOut)

    composeTestRule.onNodeWithTag(C.Tag.profile_signed_out).assertIsDisplayed()
    composeTestRule.onNodeWithText("Sign in to view your profile.").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_information).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.profile_edit).assertDoesNotExist()
  }

  @Test
  fun missingProfileState_isDifferentFromLoadingAndError() {
    setContent(ProfileUiState.MissingProfile)

    composeTestRule.onNodeWithTag(C.Tag.profile_missing).assertIsDisplayed()
    composeTestRule.onNodeWithText("Your profile is not available yet.").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_loading).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.profile_error).assertDoesNotExist()
  }

  @Test
  fun errorState_showsRetry_andCallsTheCallback() {
    var retries = 0
    setContent(ProfileUiState.Error, onRetry = { retries++ })

    composeTestRule.onNodeWithTag(C.Tag.profile_error).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_retry).performClick()
    composeTestRule.runOnIdle { assertEquals(1, retries) }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun errorState_retryIsFullyVisibleInLandscape() {
    composeTestRule.setContent {
      OncompanionTheme {
        ProfileContent(ProfileUiState.Error, {}, {}, {}, {}, {}, {}, onSettings = {})
      }
    }

    composeTestRule
        .onNodeWithTag(C.Tag.profile_retry)
        .assertHeightIsAtLeast(LakeButtonDefaults.MinHeight)
        .assertIsFullyVisible()
  }

  @Test
  fun loadedProfile_displaysNameEmailMemberSinceAndCancerType_withoutRole() {
    setContent(
        ProfileUiState.Loaded(
            ProfileDetails(
                firstName = "Alex",
                familyName = "Moreau",
                cancerType = "BREAST",
                email = "alex@example.com",
                memberSince = Instant.parse("2026-09-04T12:00:00Z"),
                hospital = null,
            )
        )
    )

    composeTestRule.onNodeWithTag(C.Tag.profile_header).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_initial).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_name).assertTextEquals("Alex Moreau")
    composeTestRule
        .onNodeWithTag(C.Tag.profile_member_since)
        .assertTextEquals(string(R.string.profile_member_since, "Sep 2026"))
    composeTestRule.onNodeWithTag(C.Tag.profile_information).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_first_name).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_family_name).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_email).assertIsDisplayed()
    composeTestRule.onNodeWithText("Email").assertIsDisplayed()
    composeTestRule.onNodeWithText("alex@example.com").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_cancer_type).assertIsDisplayed()
    composeTestRule.onNodeWithText("Cancer type").assertIsDisplayed()
    composeTestRule.onNodeWithText("Breast cancer").assertIsDisplayed()
    composeTestRule.onNodeWithText("PATIENT").assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.profile_edit).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_sign_out).assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "fr")
  fun french_cancerType_showsAPickedTypeInFrench_andOwnTextAsTyped() {
    var saved by mutableStateOf("BREAST")
    composeTestRule.setContent {
      ProfileContent(
          uiState =
              ProfileUiState.Loaded(
                  ProfileDetails(
                      firstName = "Alex",
                      familyName = null,
                      cancerType = saved,
                      email = null,
                      memberSince = null,
                      hospital = null,
                  )
              ),
          onBack = {},
          onRetry = {},
          onEdit = {},
          onSignOut = {},
          onCancelSignOut = {},
          onConfirmSignOut = {},
          onSettings = {},
      )
    }
    val cases =
        listOf(
            "BREAST" to "Cancer du sein",
            // Saved before types were saved by key
            "Lung cancer" to "Cancer du poumon",
            "Cancer rare XYZ" to "Cancer rare XYZ",
        )
    for ((value, shown) in cases) {
      saved = value
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithText(shown).assertIsDisplayed()
    }
  }

  @Test
  fun absentOptionalProfileValues_areNotShown() {
    setContent(
        ProfileUiState.Loaded(
            ProfileDetails(
                firstName = "Alex",
                familyName = null,
                cancerType = null,
                email = null,
                memberSince = null,
                hospital = null,
            )
        )
    )

    composeTestRule.onNodeWithTag(C.Tag.profile_name).assertTextEquals("Alex")
    composeTestRule
        .onNodeWithTag(C.Tag.profile_member_since)
        .assertTextEquals(string(R.string.profile_member))
    composeTestRule.onNodeWithTag(C.Tag.profile_first_name).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_family_name).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.profile_email).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.profile_cancer_type).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.profile_hospital).assertDoesNotExist()
  }

  @Test
  fun screen_displaysTheViewModelProfile() {
    val user = AuthUser(uid = "uid-1", email = "alex@example.com")
    val profiles =
        FakeUserProfileRepository().apply {
          seed(
              UserProfile(
                  uid = user.uid,
                  role = Role.PATIENT,
                  firstName = "Alex",
                  familyName = "Moreau",
                  cancerType = "Breast cancer",
                  hospital = "Geneva Hospital",
              )
          )
        }
    val viewModel = ProfileViewModel(ProfileScreenAuthRepository(user), profiles)

    composeTestRule.setContent {
      ProfileScreen(
          onBack = {},
          onEdit = {},
          onSignedOut = {},
          viewModel = viewModel,
          onSettings = {},
      )
    }

    composeTestRule.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
    composeTestRule.onNodeWithText("Alex Moreau").assertIsDisplayed()
    composeTestRule.onNodeWithText("alex@example.com").assertIsDisplayed()
    // The details scroll above the 56 dp buttons
    composeTestRule.onNodeWithText("Breast cancer").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_hospital).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Geneva Hospital").assertIsDisplayed()
  }

  @Test
  fun memberSince_usesSystemTimezone() {
    val previousTimezone = TimeZone.getDefault()
    TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Honolulu"))
    try {
      setContent(
          ProfileUiState.Loaded(
              ProfileDetails(
                  firstName = "Alex",
                  familyName = null,
                  cancerType = null,
                  email = null,
                  memberSince = Instant.parse("2026-09-01T00:30:00Z"),
                  hospital = null,
              )
          )
      )

      composeTestRule
          .onNodeWithTag(C.Tag.profile_member_since)
          .assertTextEquals(string(R.string.profile_member_since, "Aug 2026"))
    } finally {
      TimeZone.setDefault(previousTimezone)
    }
  }

  @Test
  fun backArrow_callsTheProvidedCallback() {
    var backCount = 0
    setContent(ProfileUiState.SignedOut, onBack = { backCount++ })

    composeTestRule.onNodeWithTag(C.Tag.profile_back).performClick()

    composeTestRule.runOnIdle { assertEquals(1, backCount) }
  }

  @Test
  fun editAction_callsCallbackOnlyForLoadedProfile() {
    var edits = 0
    composeTestRule.setContent {
      ProfileContent(
          ProfileUiState.Loaded(ProfileDetails("Alex", null, null, null, null, hospital = null)),
          onBack = {},
          onRetry = {},
          onEdit = { edits++ },
          onSignOut = {},
          onCancelSignOut = {},
          onConfirmSignOut = {},
          onSettings = {},
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.profile_edit).performClick()
    composeTestRule.runOnIdle { assertEquals(1, edits) }
  }

  @Test
  fun settings_opensWithTheProfilesRole() {
    val opened = mutableListOf<Role>()
    composeTestRule.setContent {
      ProfileContent(
          ProfileUiState.Loaded(
              ProfileDetails("Marc", null, null, null, null, hospital = null, role = Role.CAREGIVER)
          ),
          onBack = {},
          onRetry = {},
          onEdit = {},
          onSignOut = {},
          onCancelSignOut = {},
          onConfirmSignOut = {},
          onSettings = { opened += it },
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.profile_settings).performScrollTo().performClick()
    composeTestRule.runOnIdle { assertEquals(listOf(Role.CAREGIVER), opened) }
  }

  /** Hospital text is displayed only when nonblank, without placeholder patient data. */
  @Test
  fun hospitalShownOnlyWhenPresent() {
    var hospital by mutableStateOf<String?>("Manual hospital")
    composeTestRule.setContent {
      ProfileContent(
          ProfileUiState.Loaded(ProfileDetails("Alex", null, null, null, null, hospital)),
          {},
          {},
          {},
          {},
          {},
          {},
          onSettings = {},
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.profile_hospital).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Manual hospital").assertIsDisplayed()
    for (absent in listOf(null, "", "  ")) {
      composeTestRule.runOnIdle { hospital = absent }
      composeTestRule.onNodeWithTag(C.Tag.profile_hospital).assertDoesNotExist()
      composeTestRule.onNodeWithTag(C.Tag.profile_edit).assertIsDisplayed()
    }
  }

  // ----- Date of birth -----

  private fun loaded(dateOfBirth: LocalDate?) =
      ProfileUiState.Loaded(
          ProfileDetails(
              firstName = "Alex",
              familyName = "Martin",
              cancerType = null,
              email = "alex@example.com",
              memberSince = null,
              hospital = null,
              dateOfBirth = dateOfBirth,
          )
      )

  /** Shown right after the family name, as a day in the phone's language. */
  @Test
  @Config(qualifiers = "en-rGB")
  fun dateOfBirth_whenSet_isShownAfterTheFamilyName() {
    setContent(loaded(LocalDate.of(1968, 3, 12)))

    composeTestRule.onNodeWithTag(C.Tag.profile_date_of_birth).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("12 Mar 1968").assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.profile_date_of_birth)).assertIsDisplayed()
    // Unclipped: a row scrolled off the screen still has its place in the list
    fun top(tag: String) = composeTestRule.onNodeWithTag(tag).getUnclippedBoundsInRoot().top
    assert(top(C.Tag.profile_family_name) < top(C.Tag.profile_date_of_birth))
    assert(top(C.Tag.profile_date_of_birth) < top(C.Tag.profile_email))
  }

  @Test
  fun dateOfBirth_usesTheSelectedReadOnlyFormat() {
    setContent(
        loaded(LocalDate.of(1968, 3, 12)),
        formats =
            DateTimeFormats(
                Locale.US,
                "MMM d, y",
                true,
                dateChoice = DateFormatPreference.YEAR_MONTH_DAY,
            ),
    )

    composeTestRule.onNodeWithTag(C.Tag.profile_date_of_birth).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("1968-03-12").assertIsDisplayed()
  }

  @Test
  fun dateOfBirth_whenNotSet_hasNoRow() {
    setContent(loaded(null))

    composeTestRule.onNodeWithTag(C.Tag.profile_family_name).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_date_of_birth).assertDoesNotExist()
  }
}

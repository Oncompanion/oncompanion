// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.ActionSheet
import com.github.se.oncompanion.ui.common.ActionSheetRow
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.LocalDate

/** "+ Help Alex", right of "Alex's day": opens what the caregiver may add for the patient. */
@Composable
internal fun HelpPill(patientName: String, onClick: () -> Unit) {
  Surface(
      onClick = onClick,
      shape = CircleShape,
      color = MaterialTheme.colorScheme.primaryContainer,
      contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
      // 36 dp drawn, 48 dp to touch
      modifier =
          Modifier.minimumInteractiveComponentSize()
              .heightIn(min = PILL_HEIGHT)
              .testTag(C.Tag.caregiver_overview_help),
  ) {
    Row(
        Modifier.padding(horizontal = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
      Icon(painterResource(R.drawable.ic_add), null, Modifier.size(PILL_ICON_SIZE))
      Text(
          stringResource(R.string.caregiver_help_title, patientName),
          style = MaterialTheme.typography.labelLarge,
      )
    }
  }
}

/**
 * "Help Alex" as a sheet over the caregiver's Overview (design: M3, "Help Alex sheet"): one row per
 * thing [actions] lets the caregiver add, which slides the sheet down, then opens its form. If the
 * patient takes the last one back while it is open, the sheet slides down on its own.
 *
 * @param onDismiss closes the sheet
 * @param onHelp opens the form of the action tapped
 */
@Composable
internal fun HelpSheet(
    actions: List<HelpAction>,
    patientName: String,
    onDismiss: () -> Unit,
    onHelp: (HelpAction) -> Unit,
) {
  ActionSheet(onDismiss = onDismiss) { leaveThen ->
    val nothingLeft = actions.isEmpty()
    LaunchedEffect(nothingLeft) { if (nothingLeft) leaveThen(onDismiss) }
    HelpSheetContent(actions, patientName, onHelp = { action -> leaveThen { onHelp(action) } })
  }
}

/** What the sheet shows, without its sliding, so tests can check every case. */
@Composable
internal fun HelpSheetContent(
    actions: List<HelpAction>,
    patientName: String,
    onHelp: (HelpAction) -> Unit,
) {
  // Scrolls whole, so a large font or a phone held sideways reaches every row and the note
  Column(
      Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl)
          .testTag(C.Tag.caregiver_help_sheet),
      verticalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    Text(
        stringResource(R.string.caregiver_help_title, patientName),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = Spacing.xs).semantics { heading() },
    )
    actions.forEach { action ->
      ActionSheetRow(
          icon = action.icon,
          title = stringResource(action.title, patientName),
          hint = action.hint?.let { stringResource(it, patientName) },
          onClick = { onHelp(action) },
          modifier = Modifier.testTag(C.Tag.caregiverHelpAction(action.name)),
          withChevron = true,
      )
    }
    Text(
        stringResource(R.string.caregiver_help_note, patientName),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Spacing.xs),
    )
  }
}

/** The form an action opens; an appointment is added on [today]. */
internal fun HelpAction.route(today: LocalDate): String =
    when (this) {
      HelpAction.LOG_SYMPTOM -> Screen.symptomAdd()
      // The scan screen offers to type it in instead
      HelpAction.ADD_PRESCRIPTION -> Screen.PRESCRIPTION_SCAN
      HelpAction.ADD_APPOINTMENT -> Screen.appointmentAdd(today)
    }

@get:DrawableRes
private val HelpAction.icon: Int
  get() =
      when (this) {
        HelpAction.LOG_SYMPTOM -> R.drawable.ic_symptoms
        HelpAction.ADD_PRESCRIPTION -> R.drawable.ic_document_scanner
        HelpAction.ADD_APPOINTMENT -> R.drawable.ic_calendar_month
      }

@get:StringRes
private val HelpAction.title: Int
  get() =
      when (this) {
        HelpAction.LOG_SYMPTOM -> R.string.caregiver_help_symptom
        HelpAction.ADD_PRESCRIPTION -> R.string.caregiver_help_prescription
        HelpAction.ADD_APPOINTMENT -> R.string.caregiver_help_appointment
      }

/** The line under the title, only where the row needs one: who confirms a prescription. */
@get:StringRes
private val HelpAction.hint: Int?
  get() =
      if (this == HelpAction.ADD_PRESCRIPTION) R.string.caregiver_help_prescription_hint else null

private val PILL_HEIGHT = 36.dp
private val PILL_ICON_SIZE = 18.dp

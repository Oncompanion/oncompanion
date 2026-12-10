// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.ActionSheet
import com.github.se.oncompanion.ui.common.ActionSheetRow
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.prescription.AddPrescriptionButtons
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.tour.tourTarget
import java.time.LocalDate

/**
 * "♡ | + Help Alex", right of "Alex's day" (design: M3, "Help Alex sheet"): the heart writes the
 * patient a gentle note, the rest opens what the caregiver may do for them. Drawn 36 dp tall, each
 * half still a 48 dp target.
 */
@Composable
internal fun HelpPill(patientName: String, onWriteNote: () -> Unit, onClick: () -> Unit) {
  Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.primaryContainer,
      contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
      modifier = Modifier.minimumInteractiveComponentSize().heightIn(min = PILL_HEIGHT),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
          contentAlignment = Alignment.Center,
          modifier =
              // Touch reaches 48 dp past the drawn height without growing it
              Modifier.sizeIn(minWidth = TARGET, minHeight = PILL_HEIGHT)
                  .clickable(role = Role.Button, onClick = onWriteNote)
                  .testTag(C.Tag.caregiver_overview_note),
      ) {
        Icon(
            painterResource(R.drawable.ic_heart),
            stringResource(R.string.caregiver_help_note_pill, patientName),
            Modifier.size(PILL_ICON_SIZE),
        )
      }
      VerticalDivider(
          Modifier.height(PILL_ICON_SIZE),
          color = LocalContentColor.current.copy(alpha = DIVIDER_ALPHA),
      )
      Row(
          Modifier.heightIn(min = PILL_HEIGHT)
              .tourTarget(C.Tag.caregiver_overview_help)
              .clickable(role = Role.Button, onClick = onClick)
              .padding(horizontal = Spacing.md)
              .testTag(C.Tag.caregiver_overview_help),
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
}

/**
 * "Help Alex" as a sheet over the caregiver's Overview (design: M3, "Help Alex sheet"): one row per
 * thing [actions] lets the caregiver add, which slides the sheet down, then opens its form. If the
 * patient takes the last one back while it is open, the sheet slides down on its own.
 *
 * @param onDismiss closes the sheet
 * @param onHelp opens the form of the action tapped
 * @param onScanPrescription opens the scanner, the other way to add a prescription
 */
@Composable
internal fun HelpSheet(
    actions: List<HelpAction>,
    patientName: String,
    onDismiss: () -> Unit,
    onHelp: (HelpAction) -> Unit,
    onScanPrescription: () -> Unit,
) {
  ActionSheet(onDismiss = onDismiss) { leaveThen ->
    val nothingLeft = actions.isEmpty()
    LaunchedEffect(nothingLeft) { if (nothingLeft) leaveThen(onDismiss) }
    HelpSheetContent(
        actions,
        patientName,
        onHelp = { action -> leaveThen { onHelp(action) } },
        onScanPrescription = { leaveThen(onScanPrescription) },
    )
  }
}

/**
 * What the sheet shows, without its sliding, so tests can check every case. The prescription row
 * opens the patient's own two ways to add one under it, Scan and Enter manually, instead of a form.
 */
@Composable
internal fun HelpSheetContent(
    actions: List<HelpAction>,
    patientName: String,
    onHelp: (HelpAction) -> Unit,
    onScanPrescription: () -> Unit,
) {
  // Kept on rotation; closed with the row if the patient takes the permission back, so it comes
  // back closed if they give it again
  var choosingPrescription by rememberSaveable { mutableStateOf(false) }
  val offersPrescription = HelpAction.ADD_PRESCRIPTION in actions
  LaunchedEffect(offersPrescription) { if (!offersPrescription) choosingPrescription = false }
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
      val isPrescription = action == HelpAction.ADD_PRESCRIPTION
      ActionSheetRow(
          icon = action.icon,
          title = stringResource(action.title, patientName),
          hint = action.hint?.let { stringResource(it, patientName) },
          onClick = {
            if (isPrescription) choosingPrescription = !choosingPrescription else onHelp(action)
          },
          modifier = Modifier.testTag(C.Tag.caregiverHelpAction(action.name)),
          // The prescription row opens its choice in place, not a screen
          withChevron = !isPrescription,
      )
      if (isPrescription && choosingPrescription) {
        AddPrescriptionButtons(
            onAdd = { onHelp(action) },
            onScan = onScanPrescription,
            modifier = Modifier.padding(horizontal = Spacing.sm),
        )
      }
    }
    Text(
        stringResource(R.string.caregiver_help_note, patientName),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Spacing.xs),
    )
  }
}

/**
 * The form an action opens; an appointment is added on [today]. `null` for a note, written in its
 * own sheet over the Overview.
 */
internal fun HelpAction.route(today: LocalDate): String? =
    when (this) {
      HelpAction.SEND_NOTE -> null
      HelpAction.LOG_SYMPTOM -> Screen.symptomAdd()
      // Typed in: the row's Scan opens the scanner instead
      HelpAction.ADD_PRESCRIPTION -> Screen.PRESCRIPTION_ADD
      HelpAction.ADD_APPOINTMENT -> Screen.appointmentAdd(today)
    }

@get:DrawableRes
private val HelpAction.icon: Int
  get() =
      when (this) {
        HelpAction.SEND_NOTE -> R.drawable.ic_heart
        HelpAction.LOG_SYMPTOM -> R.drawable.ic_symptoms
        HelpAction.ADD_PRESCRIPTION -> R.drawable.ic_document_scanner
        HelpAction.ADD_APPOINTMENT -> R.drawable.ic_calendar_month
      }

@get:StringRes
private val HelpAction.title: Int
  get() =
      when (this) {
        HelpAction.SEND_NOTE -> R.string.caregiver_help_send_note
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
private val TARGET = 48.dp
private const val DIVIDER_ALPHA = 0.4f

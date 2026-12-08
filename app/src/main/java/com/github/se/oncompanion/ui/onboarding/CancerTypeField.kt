// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.onboarding

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.cancer.CancerType
import com.github.se.oncompanion.model.cancer.CancerTypes
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeTextField
import com.github.se.oncompanion.ui.theme.Spacing

/**
 * Text field for the cancer type, with suggestions while typing (see [CancerTypes.suggest]), in the
 * phone's language. Tapping a suggestion, or typing a type's name in full, gives that
 * [CancerType]'s key, so the profile shows it in the phone's language even after the language
 * changes; any other text is kept as typed. The field shows what the user typed until they pick a
 * suggestion, even when that text reads as a type once saved (a key such as `BONE`, or an English
 * name on a French phone).
 *
 * @param value the saved form of the cancer type: a [CancerType]'s key or the user's own text
 * @param onValueChange called with the new saved form when the user types or picks a suggestion
 * @param suggestions what to suggest for the shown text; defaults to the types matching it
 * @param enabled whether typing and suggestions are available
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CancerTypeField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    suggestions: List<String>? = null,
    enabled: Boolean = true,
) {
  val names = cancerTypeNames()
  val display = cancerTypeText(value)
  // A type's name becomes its key; anything else is the user's own text
  val saved = { typed: String -> CancerType.fromName(typed, names)?.name ?: typed }
  // The text being edited, kept apart from the saved form: showing the saved form back while
  // typing would replace text that reads as a type (typing "BONE" would become "Bone cancer")
  var text by rememberSaveable { mutableStateOf(display) }
  // A value set from outside (a profile loaded, the language changed) replaces the text; the
  // field's own edits already match it
  LaunchedEffect(value, display) { if (saved(text) != value) text = display }
  val shown = suggestions ?: CancerTypes.suggest(text, names.values.toList())
  // Whether the user wants the list open; it's only shown when there is something to suggest
  var open by remember { mutableStateOf(false) }
  val expanded = enabled && open && shown.isNotEmpty()

  ExposedDropdownMenuBox(
      expanded = expanded,
      onExpandedChange = { open = it },
      modifier = modifier,
  ) {
    LakeTextField(
        value = text,
        enabled = enabled,
        onValueChange = {
          text = it
          onValueChange(saved(it))
          open = true
        },
        label = { Text(stringResource(R.string.cancer_type_label)) },
        supportingText = { Text(stringResource(R.string.cancer_type_hint)) },
        singleLine = true,
        modifier =
            // As wide as the box, like the other fields
            Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                .fillMaxWidth()
                .testTag(C.Tag.cancer_type_field),
    )
    // A white card under the field (design: M2, "Cancer type suggestions"), with Material's own
    // shadow, which the menu's window draws: the theme's Elevation 1 would be cut at its edges
    ExposedDropdownMenu(
        expanded = expanded,
        onDismissRequest = { open = false },
        modifier = Modifier.testTag(C.Tag.cancer_type_suggestions),
        shape = MaterialTheme.shapes.medium,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
      shown.forEach { suggestion ->
        DropdownMenuItem(
            text = {
              Text(highlightMatch(suggestion, text), style = MaterialTheme.typography.bodyLarge)
            },
            contentPadding = PaddingValues(horizontal = Spacing.lg),
            onClick = {
              text = suggestion
              onValueChange(saved(suggestion))
              open = false
            },
            modifier = Modifier.testTag(C.Tag.cancer_type_suggestion),
        )
      }
    }
  }
}

/** [suggestion] with the part matching [query] in bold. */
private fun highlightMatch(suggestion: String, query: String): AnnotatedString {
  val range = CancerTypes.matchRange(suggestion, query) ?: return AnnotatedString(suggestion)
  return buildAnnotatedString {
    append(suggestion.substring(0, range.first))
    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
      append(suggestion.substring(range.first, range.last + 1))
    }
    append(suggestion.substring(range.last + 1))
  }
}

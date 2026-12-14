// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.directory

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.directory.DirectoryEntry
import com.github.se.oncompanion.model.directory.DirectoryGroup
import com.github.se.oncompanion.model.directory.DirectoryText
import com.github.se.oncompanion.model.directory.LigueDirectory
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonDefaults
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.settings.SettingsLayout
import com.github.se.oncompanion.ui.theme.Spacing

/**
 * The Ligue's emergency contacts and support programs, opened from Settings: whom to call and what
 * help there is. The list ships with the app ([LigueDirectory]), so the page works offline from its
 * first visit. Call opens the phone app with the number filled in; the user still chooses to call.
 * (design: M3, "Help & contacts · List · Emergencies")
 */
@Composable
fun HelpContactsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  HelpContactsContent(
      LigueDirectory.entries,
      onBack,
      onCall = { dial(context, it) },
      modifier = modifier,
  )
}

/**
 * The page for [entries], grouped as [DirectoryGroup] orders them; [onCall] gets the number of the
 * entry whose Call was tapped.
 */
@Composable
internal fun HelpContactsContent(
    entries: List<DirectoryEntry>,
    onBack: () -> Unit,
    onCall: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
  SettingsLayout(
      stringResource(R.string.help_contacts_title),
      onBack,
      modifier.testTag(C.Tag.help_contacts_screen),
  ) {
    Text(
        stringResource(R.string.help_contacts_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    for (group in DirectoryGroup.entries) {
      val inGroup = entries.filter { it.group == group }
      if (inGroup.isEmpty()) continue
      val emergency = group == DirectoryGroup.EMERGENCY
      Text(
          stringResource(titleOf(group)),
          modifier = Modifier.semantics { heading() },
          style = MaterialTheme.typography.titleMedium,
          // The emergencies stand out by their title and outline, not by a page full of red
          color =
              if (emergency) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.onSurface,
      )
      if (group == DirectoryGroup.LIGUE_GENEVOISE) {
        Text(
            stringResource(R.string.help_contacts_ligue_genevoise_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
          // As wide as the app's other outlines
          border =
              if (emergency)
                  BorderStroke(LakeButtonDefaults.OutlineWidth, MaterialTheme.colorScheme.error)
              else null,
          modifier = Modifier.testTag(C.Tag.helpContactsGroup(group.name)),
      ) {
        Column {
          inGroup.forEachIndexed { index, entry ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = Spacing.lg))
            ContactEntry(entry, emergency) { entry.phone?.let(onCall) }
          }
        }
      }
    }
    Text(
        stringResource(
            R.string.help_contacts_checked,
            displayDateTimeFormats().date(LigueDirectory.checkedOn),
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/** One service: what it is for, how to reach it and, when it has a number, its Call. */
@Composable
private fun ContactEntry(entry: DirectoryEntry, emergency: Boolean, onCall: () -> Unit) {
  Column(
      Modifier.padding(Spacing.lg).testTag(C.Tag.helpContactsEntry(entry.id)),
      verticalArrangement = Arrangement.spacedBy(Spacing.xs),
  ) {
    Text(stringResource(entry.name), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(entry.purpose),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    entry.phone?.let { phone ->
      val note = entry.phoneNote?.let { text(it) }
      Detail(
          Icons.Outlined.Phone,
          if (note == null) phone
          else stringResource(R.string.help_contacts_phone_note, phone, note),
      )
    }
    entry.email?.let { Detail(Icons.Outlined.Email, it) }
    entry.address?.let { Detail(R.drawable.ic_location, it) }
    entry.hours?.let { Detail(R.drawable.ic_clock, text(it)) }
    entry.phone?.let { phone ->
      LakeButton(
          stringResource(R.string.help_contacts_call, phone),
          onCall,
          Modifier.padding(top = Spacing.sm).testTag(C.Tag.helpContactsCall(entry.id)),
          // The one main action of an emergency is filled; the general support's is tonal
          style = if (emergency) LakeButtonStyle.Filled else LakeButtonStyle.Tonal,
          icon = rememberVectorPainter(Icons.Outlined.Phone),
      )
    }
  }
}

/** [text]'s words, with its times on the clock the user chose in Settings. */
@Composable
private fun text(text: DirectoryText): String {
  if (text.times.isEmpty()) return stringResource(text.text)
  val formats = displayDateTimeFormats()
  return stringResource(text.text, *text.times.map { formats.time(it) }.toTypedArray())
}

@Composable
private fun Detail(icon: ImageVector, text: String) {
  DetailRow(text) { Icon(icon, contentDescription = null, Modifier.size(DetailIconSize)) }
}

@Composable
private fun Detail(@DrawableRes icon: Int, text: String) {
  DetailRow(text) {
    Icon(painterResource(icon), contentDescription = null, Modifier.size(DetailIconSize))
  }
}

@Composable
private fun DetailRow(text: String, icon: @Composable () -> Unit) {
  Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.Top) {
    icon()
    Text(text, style = MaterialTheme.typography.bodyMedium)
  }
}

// The icons come at different sizes: the same one keeps each line's text aligned (design: M3,
// "Help & contacts · List · Emergencies")
private val DetailIconSize = 20.dp

private fun titleOf(group: DirectoryGroup): Int =
    when (group) {
      DirectoryGroup.EMERGENCY -> R.string.help_contacts_emergencies
      DirectoryGroup.LIGUE_GENEVOISE -> R.string.help_contacts_ligue_genevoise
      DirectoryGroup.LIGUE_SUISSE -> R.string.help_contacts_ligue_suisse
    }

/** Opens the phone app with [phone] filled in, without calling. */
private fun dial(context: Context, phone: String) {
  try {
    context.startActivity(
        Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone.filterNot { it == ' ' }, null))
    )
  } catch (_: ActivityNotFoundException) {
    // A tablet without a phone app: the number stays on the page, to call from another phone
    Toast.makeText(context, R.string.help_contacts_no_phone_app, Toast.LENGTH_SHORT).show()
  }
}

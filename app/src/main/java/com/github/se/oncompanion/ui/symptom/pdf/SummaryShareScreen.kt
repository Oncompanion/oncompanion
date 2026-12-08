// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeBanner
import com.github.se.oncompanion.ui.common.LakeBannerTone
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.symptom.BackButton
import com.github.se.oncompanion.ui.symptom.SymptomSummaryUiState
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.elevation1
import java.io.File

/**
 * "Share as PDF" (design: M3, "Symptoms · Share as PDF"): the PDF of [summary], made on the phone,
 * with a preview of its first page and its page count, a note that it holds health details, and a
 * button that opens Android's share sheet. Back deletes the PDF and returns to the summary.
 */
@Composable
fun SummaryShareScreen(
    summary: SymptomSummaryUiState.Shown,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SummaryShareViewModel = viewModel { SummaryShareViewModel() },
) {
  // The text is written here, with the screen's resources: below Android 13, only an activity
  // follows the language chosen in Settings
  val resources = LocalResources.current
  val formats = displayDateTimeFormats()
  LaunchedEffect(viewModel) { viewModel.open(summary.toPdf(resources, formats)) }
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val leave = {
    viewModel.close()
    onBack()
  }
  BackHandler(onBack = leave)
  SummaryShareContent(
      uiState = uiState,
      onBack = leave,
      onRetry = viewModel::retry,
      onShare = { context.startActivity(shareIntent(context, it.file)) },
      modifier = modifier,
  )
}

/**
 * Stateless content of "Share as PDF", so each state can be tested without a ViewModel. On a short
 * window (a phone held sideways), the preview is on the left and the rest beside it (design: M3,
 * "Symptoms · Share as PDF · Landscape").
 *
 * @param onRetry makes the PDF again after it couldn't be made
 * @param onShare opens the share sheet with the PDF made
 */
@Composable
fun SummaryShareContent(
    uiState: SummaryShareUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onShare: (SummaryPdfFile) -> Unit,
    modifier: Modifier = Modifier,
) {
  val compact = isCompactHeight()
  Scaffold(
      modifier = modifier.testTag(C.Tag.symptom_share_screen),
      topBar = {
        LakeTopAppBar(
            title = stringResource(R.string.symptom_share_title),
            navigationIcon = { BackButton(onBack) },
        )
      },
      bottomBar = {
        if (!compact) {
          ShareAction(
              uiState,
              onRetry,
              onShare,
              Modifier.navigationBarsPadding().padding(Spacing.lg),
          )
        }
      },
  ) { innerPadding ->
    if (compact) {
      Row(
          Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = Spacing.lg),
          horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
      ) {
        PreviewCard(
            uiState,
            withPages = false,
            modifier = Modifier.weight(PREVIEW_WEIGHT).fillMaxHeight().padding(bottom = Spacing.lg),
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
          if (uiState is SummaryShareUiState.Ready) PageCount(uiState.pdf.pages)
          PrivacyNote()
          ShareAction(uiState, onRetry, onShare, Modifier)
        }
      }
    } else {
      Column(
          Modifier.fillMaxSize()
              .padding(innerPadding)
              .verticalScroll(rememberScrollState())
              .padding(Spacing.lg),
          verticalArrangement = Arrangement.spacedBy(Spacing.lg),
      ) {
        PreviewCard(uiState, withPages = true, modifier = Modifier.fillMaxWidth())
        PrivacyNote()
      }
    }
  }
}

/**
 * The card at the top: the PDF's first page as a sheet of paper, while it is made a spinner, or
 * that it couldn't be made. In portrait, the page count goes under the page.
 */
@Composable
private fun PreviewCard(uiState: SummaryShareUiState, withPages: Boolean, modifier: Modifier) {
  Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainer,
      modifier = modifier,
  ) {
    Box(
        Modifier.heightIn(min = MIN_CARD_HEIGHT).padding(Spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
      when (uiState) {
        SummaryShareUiState.Closed,
        SummaryShareUiState.Making ->
            CircularProgressIndicator(Modifier.testTag(C.Tag.symptom_share_making))
        is SummaryShareUiState.Ready ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
              // In landscape the card is as tall as the window, and the page shrinks to fit it; in
              // portrait the card scrolls with the screen, so the page takes its own height
              FirstPage(
                  uiState.pdf,
                  if (withPages) Modifier else Modifier.weight(1f, fill = false),
              )
              if (withPages) PageCount(uiState.pdf.pages)
            }
        SummaryShareUiState.Failed -> CouldntMake()
      }
    }
  }
}

/** The PDF's first page, white with the paper's shadow, as large as the card lets it be. */
@Composable
private fun FirstPage(pdf: SummaryPdfFile, modifier: Modifier) {
  val page = pdf.firstPage
  val shape = MaterialTheme.shapes.extraSmall
  Image(
      bitmap = page.asImageBitmap(),
      contentDescription = stringResource(R.string.symptom_share_preview_description),
      modifier =
          modifier
              .fillMaxWidth(PAGE_WIDTH_FRACTION)
              .aspectRatio(page.width.toFloat() / page.height)
              .elevation1(shape)
              .testTag(C.Tag.symptom_share_preview),
  )
}

/** "3 pages: the chart, the table and every entry with its notes". */
@Composable
private fun PageCount(pages: Int) {
  Text(
      text = pluralStringResource(R.plurals.symptom_share_pages, pages, pages),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.testTag(C.Tag.symptom_share_pages),
  )
}

/**
 * That the PDF couldn't be made (design: M3, "Symptoms · Share as PDF · Couldn't make the PDF").
 */
@Composable
private fun CouldntMake() {
  Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(Spacing.sm),
      modifier = Modifier.testTag(C.Tag.symptom_share_error),
  ) {
    Text(
        text = stringResource(R.string.symptom_share_error_title),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
    )
    Text(
        text = stringResource(R.string.symptom_share_error_message),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
  }
}

/** The note that the PDF holds health details, to send only to people the patient trusts. */
@Composable
private fun PrivacyNote() {
  LakeBanner(
      message = stringResource(R.string.symptom_share_note),
      // On the dawn container, as drawn: a caution to read before sending, not a red warning
      tone = LakeBannerTone.Waiting,
      modifier = Modifier.testTag(C.Tag.symptom_share_note),
  )
}

/** "Share PDF", disabled while the PDF is made, or "Retry" when it couldn't be. */
@Composable
private fun ShareAction(
    uiState: SummaryShareUiState,
    onRetry: () -> Unit,
    onShare: (SummaryPdfFile) -> Unit,
    modifier: Modifier,
) {
  when (uiState) {
    SummaryShareUiState.Failed ->
        LakeButton(
            text = stringResource(R.string.symptom_retry),
            onClick = onRetry,
            modifier = modifier.fillMaxWidth().testTag(C.Tag.symptom_share_retry),
        )
    is SummaryShareUiState.Ready ->
        ShareButton(enabled = true, sharing(uiState.pdf, onShare), modifier)
    else -> ShareButton(enabled = false, onClick = {}, modifier)
  }
}

/**
 * Shares [pdf] with [onShare]. Built outside composition, so Compose doesn't remember it: a new PDF
 * recomposes "Share PDF" anyway.
 */
private fun sharing(pdf: SummaryPdfFile, onShare: (SummaryPdfFile) -> Unit): () -> Unit = {
  onShare(pdf)
}

/** "Share PDF", which opens the share sheet. */
@Composable
private fun ShareButton(enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
  LakeButton(
      text = stringResource(R.string.symptom_share_button),
      onClick = onClick,
      enabled = enabled,
      icon = rememberVectorPainter(Icons.Filled.Share),
      modifier = modifier.fillMaxWidth().testTag(C.Tag.symptom_share_button),
  )
}

/**
 * Android's share sheet with [file], the PDF: the app the patient picks may read it, through the
 * app's file provider, and nothing else of the app's files.
 */
internal fun shareIntent(context: Context, file: File): Intent {
  val uri = FileProvider.getUriForFile(context, "${context.packageName}$PROVIDER", file)
  val send =
      Intent(Intent.ACTION_SEND).apply {
        type = PDF
        putExtra(Intent.EXTRA_STREAM, uri)
        // Shown by the share sheet above the apps, as the name of what is sent
        putExtra(Intent.EXTRA_TITLE, file.nameWithoutExtension)
        // With the file in the clip, the share sheet can show it and pass the grant on
        clipData = ClipData.newRawUri(file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
  return Intent.createChooser(send, null)
}

// The file provider's authority after the package name, as in the manifest
internal const val PROVIDER = ".files"
private const val PDF = "application/pdf"

// In landscape, the share of the width the preview takes
private const val PREVIEW_WEIGHT = 0.4f
// The page's width in the card, as a fraction of the card's
private const val PAGE_WIDTH_FRACTION = 0.7f
private val MIN_CARD_HEIGHT = Spacing.xl * 6

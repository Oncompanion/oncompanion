// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription.scan

import android.graphics.ImageDecoder
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.theme.Spacing
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * The photo just taken (design: M3, "Scan · Check the photo"): the photo at the top, [message]
 * under it, and [actions] at the bottom of the screen. On a short screen the photo shrinks first,
 * so the message and the buttons stay whole.
 */
@Composable
internal fun PhotoPreview(
    photo: File,
    photoDispatcher: CoroutineDispatcher,
    modifier: Modifier,
    dimmed: Boolean,
    message: @Composable () -> Unit,
    actions: (@Composable () -> Unit)? = null,
) {
  Column(
      modifier = modifier.testTag(C.Tag.prescription_scan_photo_preview),
      // The photo and its message at the top, the buttons at the bottom
      verticalArrangement = Arrangement.SpaceBetween,
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
        Modifier.weight(1f, fill = false).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
          Modifier.weight(1f, fill = false)
              .padding(start = PHOTO_INSET, end = PHOTO_INSET, top = Spacing.sm),
          contentAlignment = Alignment.Center,
      ) {
        when (val image = rememberPhoto(photo, photoDispatcher)) {
          PhotoImage.Loading -> CircularProgressIndicator()
          PhotoImage.Unreadable ->
              Text(
                  text = stringResource(R.string.prescription_scan_photo_unreadable),
                  textAlign = TextAlign.Center,
                  modifier = Modifier.testTag(C.Tag.prescription_scan_photo_unreadable),
              )
          is PhotoImage.Loaded ->
              Image(
                  bitmap = image.bitmap,
                  contentDescription = stringResource(R.string.prescription_scan_photo_description),
                  contentScale = ContentScale.Fit,
                  // As large as the space allows, at the photo's own shape, so the message sits
                  // right under it. Dimmed while it is being read, so the spinner
                  // below stands out
                  modifier =
                      Modifier.aspectRatio(image.bitmap.width.toFloat() / image.bitmap.height)
                          .alpha(if (dimmed) READING_ALPHA else 1f)
                          .testTag(C.Tag.prescription_scan_photo),
              )
        }
      }
      message()
    }
    actions?.invoke()
  }
}

/** A sentence under the photo, 32 dp from the edges, [top] under what is above it. */
@Composable
private fun PhotoMessage(text: String, modifier: Modifier = Modifier, top: Dp = Spacing.lg) {
  // The space around the text is outside it, so the text's own node is only the text
  Box(Modifier.padding(start = Spacing.xxl, end = Spacing.xxl, top = top)) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
  }
}

/**
 * Under the photo just taken: the user checks it is sharp and complete before it's used (design:
 * M3, "Scan · Check the photo").
 */
@Composable
internal fun CheckPhoto() {
  PhotoMessage(stringResource(R.string.prescription_scan_check_hint))
}

/** "Use this photo" first: it's the expected next step. */
@Composable
internal fun CheckPhotoActions(onUsePhoto: () -> Unit, onRetake: () -> Unit) {
  PhotoActions(
      primary = R.string.prescription_scan_use_photo,
      onPrimary = onUsePhoto,
      primaryTag = C.Tag.prescription_scan_use_photo_button,
      secondary = R.string.prescription_scan_retake,
      onSecondary = onRetake,
      secondaryTag = C.Tag.prescription_scan_retake_button,
  )
}

/**
 * Under the photo while the prescription is read on it (design: M3, "Scan · Reading"): a spinner,
 * then what is happening.
 */
@Composable
internal fun Reading() {
  Column(
      modifier = Modifier.padding(top = READING_GAP).testTag(C.Tag.prescription_scan_reading),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    CircularProgressIndicator(Modifier.size(READING_SPINNER_SIZE))
    PhotoMessage(stringResource(R.string.prescription_scan_reading), top = Spacing.md)
  }
}

/**
 * Under the photo when no prescription could be read on it, saying [why] (design: M3, "Scan ·
 * Couldn't read" and "Scan · Not a prescription").
 */
@Composable
internal fun NothingRead(why: NothingRead) {
  PhotoMessage(
      stringResource(
          when (why) {
            NothingRead.NO_TEXT -> R.string.prescription_scan_nothing_read
            NothingRead.NOT_A_PRESCRIPTION -> R.string.prescription_scan_not_a_prescription
          }
      ),
      Modifier.testTag(C.Tag.prescription_scan_nothing_read),
  )
}

/** Entering it manually comes first, since a retake rarely helps with handwriting. */
@Composable
internal fun NothingReadActions(onEnterManually: () -> Unit, onRetake: () -> Unit) {
  PhotoActions(
      primary = R.string.prescription_scan_enter_it_manually,
      onPrimary = onEnterManually,
      primaryTag = C.Tag.prescription_scan_nothing_read_enter_manually_button,
      secondary = R.string.prescription_scan_retake_photo,
      onSecondary = onRetake,
      secondaryTag = C.Tag.prescription_scan_nothing_read_retake_button,
  )
}

/** The two buttons at the bottom: the expected next step first, then the other way. */
@Composable
private fun PhotoActions(
    primary: Int,
    onPrimary: () -> Unit,
    primaryTag: String,
    secondary: Int,
    onSecondary: () -> Unit,
    secondaryTag: String,
) {
  BottomActions {
    LakeButton(
        text = stringResource(primary),
        onClick = onPrimary,
        modifier = Modifier.fillMaxWidth().testTag(primaryTag),
    )
    LakeButton(
        text = stringResource(secondary),
        onClick = onSecondary,
        style = LakeButtonStyle.Outlined,
        modifier = Modifier.fillMaxWidth().testTag(secondaryTag),
    )
  }
}

/** Buttons stacked at the bottom of the screen, 8 dp apart, clear of the navigation bar. */
@Composable
internal fun BottomActions(buttons: @Composable ColumnScope.() -> Unit) {
  Column(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(Spacing.lg),
      verticalArrangement = Arrangement.spacedBy(Spacing.sm),
      content = buttons,
  )
}

// The photo: 300 dp wide on a 390 dp screen, 45 dp from each edge
private val PHOTO_INSET = 45.dp

// The reading state: a 48 dp spinner, 52 dp under the photo
private val READING_SPINNER_SIZE = 48.dp
private val READING_GAP = 52.dp

/** The photo as shown on screen: being read, impossible to read, or ready. */
private sealed interface PhotoImage {
  data object Loading : PhotoImage

  data object Unreadable : PhotoImage

  data class Loaded(val bitmap: ImageBitmap) : PhotoImage
}

/**
 * Reads [photo] on [dispatcher], outside the main thread, so the screen doesn't freeze on a
 * 12-megapixel photo. `ImageDecoder` turns it the right way up (portrait photos are saved sideways
 * with an orientation tag) and shrinks it to the screen: the full-size photo isn't needed to check
 * it.
 */
@Composable
private fun rememberPhoto(photo: File, dispatcher: CoroutineDispatcher): PhotoImage =
    produceState<PhotoImage>(PhotoImage.Loading, photo, dispatcher) {
          value =
              withContext(dispatcher) {
                try {
                  val source = ImageDecoder.createSource(photo)
                  val bitmap =
                      ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val scale = MAX_PREVIEW_SIZE / maxOf(info.size.width, info.size.height)
                        if (scale < 1f) {
                          decoder.setTargetSize(
                              (info.size.width * scale).toInt(),
                              (info.size.height * scale).toInt(),
                          )
                        }
                      }
                  PhotoImage.Loaded(bitmap.asImageBitmap())
                } catch (e: CancellationException) {
                  throw e
                } catch (e: Exception) {
                  Log.w(TAG, "Couldn't read the photo", e)
                  PhotoImage.Unreadable
                }
              }
        }
        .value

// How much of the photo shows while it is being read (50%)
private const val READING_ALPHA = 0.5f

/** Longest side of the photo on screen, in pixels: enough to check it, light enough to load. */
private const val MAX_PREVIEW_SIZE = 2048f

private const val TAG = "ScanPhotoContent"

// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import java.io.File

/**
 * Saves the screen as it is now to `build/outputs/screenshots/[name].png`, for the screenshots in
 * `docs/screenshots`. Run the test with Robolectric's native graphics, so the picture is drawn as
 * on a phone.
 */
fun ComposeTestRule.saveScreenshot(name: String) {
  val file = File("build/outputs/screenshots/$name.png")
  file.parentFile?.mkdirs()
  file.outputStream().use {
    onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
  }
}

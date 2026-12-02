// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication.scan

import com.github.se.oncompanion.domain.medication.scan.DraftPrescriptionFromScan
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Checks what [TextRecognizerProvider] exposes by default and that the scan reads through it. */
class TextRecognizerProviderTest {
  @get:Rule val folder = TemporaryFolder()
  private val original = TextRecognizerProvider.recognizer

  @After
  fun restoreProvider() {
    TextRecognizerProvider.recognizer = original
  }

  @Test
  fun exposesMlKitByDefault() {
    assertTrue(original is MlKitTextRecognizer)
  }

  @Test
  fun theScanReadsWithTheProvidersRecognizer() = runTest {
    val fake = FakeTextRecognizer()
    TextRecognizerProvider.recognizer = fake
    val photo = folder.newFile("scan.jpg")

    DraftPrescriptionFromScan()(photo)

    assertEquals(listOf(photo), fake.photos)
  }
}

// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication.scan

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.Image
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.common.Feature
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.android.odml.image.MlImage
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import java.nio.ByteBuffer
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * [MlKitTextRecognizer] without ML Kit: how much a photo is scaled down, how it is turned upright,
 * how a line read by ML Kit becomes a [RecognizedLine], and when what ML Kit reads is freed.
 * Reading real photos is tested on a device (androidTest).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MlKitTextRecognizerTest {

  @get:Rule val folder = TemporaryFolder()

  @Test
  fun photosUpToTwelveMegapixelsAreReadAtFullSize() {
    // Scaling a page down makes ML Kit misread small print
    assertEquals(1, sampleSizeFor(width = 4032, height = 3024))
    assertEquals(1, sampleSizeFor(width = 3024, height = 4032))
    assertEquals(1, sampleSizeFor(width = 800, height = 1100))
  }

  @Test
  fun largerPhotosAreDividedUntilTheirLongestSideFits() {
    // 50 megapixels, in either orientation
    assertEquals(2, sampleSizeFor(width = 8160, height = 6120))
    assertEquals(2, sampleSizeFor(width = 6120, height = 8160))
    // 200 megapixels: halving once isn't enough
    assertEquals(4, sampleSizeFor(width = 16320, height = 12240))
  }

  @Test
  fun aPhotoExactlyAtTheLimitIsReadAtFullSizeAndOnePixelMoreIsHalved() {
    assertEquals(1, sampleSizeFor(width = 4096, height = 10))
    assertEquals(2, sampleSizeFor(width = 4097, height = 10))
    assertEquals(2, sampleSizeFor(width = 10, height = 4097))
  }

  @Test
  fun halvingRoundsUpLikeAndroidDoes() {
    // 8193 px halved is decoded 4097 px long, over the limit
    assertEquals(2, sampleSizeFor(width = 8192, height = 10))
    assertEquals(4, sampleSizeFor(width = 8193, height = 10))
  }

  @Test
  fun theLimitCanBeGiven() {
    assertEquals(4, sampleSizeFor(width = 1000, height = 400, maxSide = 250))
    assertEquals(1, sampleSizeFor(width = 500, height = 400, maxSide = 500))
    assertEquals(4, sampleSizeFor(width = 1001, height = 10, maxSide = 500))
  }

  @Test
  fun rotatedPhotosAreTurnedBackClockwise() {
    assertEquals(90, rotationOf(ExifInterface.ORIENTATION_ROTATE_90))
    assertEquals(180, rotationOf(ExifInterface.ORIENTATION_ROTATE_180))
    assertEquals(270, rotationOf(ExifInterface.ORIENTATION_ROTATE_270))
  }

  @Test
  fun uprightUnknownOrMirroredPhotosAreNotTurned() {
    assertEquals(0, rotationOf(ExifInterface.ORIENTATION_NORMAL))
    assertEquals(0, rotationOf(ExifInterface.ORIENTATION_UNDEFINED))
    assertEquals(0, rotationOf(ExifInterface.ORIENTATION_FLIP_HORIZONTAL))
    assertEquals(0, rotationOf(ExifInterface.ORIENTATION_TRANSPOSE))
    assertEquals(0, rotationOf(42))
  }

  @Test
  fun aLineKeepsItsTextWithoutSurroundingSpacesAndItsBox() {
    val box = TextBox(left = 10, top = 20, right = 300, bottom = 48)
    assertEquals(
        RecognizedLine("Ondansetron 8 mg", box, 0.93f),
        recognizedLine("  Ondansetron 8 mg ", box, 0.93f),
    )
  }

  @Test
  fun aBoxCutByThePhotosEdgeIsKeptInsideThePhoto() {
    // Read on a phone: a line at the left edge of a 3000 × 4000 photo started at x = -11
    assertEquals(
        TextBox(left = 0, top = 178, right = 75, bottom = 290),
        TextBox(left = -11, top = 178, right = 75, bottom = 290).clampedTo(3000, 4000),
    )
    assertEquals(
        TextBox(left = 1940, top = 0, right = 3000, bottom = 4000),
        TextBox(left = 1940, top = -7, right = 3010, bottom = 4012).clampedTo(3000, 4000),
    )
  }

  @Test
  fun aBoxInsideThePhotoIsUnchanged() {
    val box = TextBox(left = 723, top = 1165, right = 1076, bottom = 1208)
    assertEquals(box, box.clampedTo(3000, 4000))
  }

  @Test
  fun spacesInsideALineAreKept() {
    assertEquals("1 tablet · 5 days", recognizedLine("\t1 tablet · 5 days\n", null, 1f)!!.text)
  }

  @Test
  fun aBlankLineIsDropped() {
    assertNull(recognizedLine("   ", box = null, confidence = 0.9f))
    assertNull(recognizedLine("\t\n ", box = null, confidence = 0.9f))
    assertNull(recognizedLine("", box = null, confidence = 0.9f))
  }

  @Test
  fun confidenceStaysBetweenZeroAndOne() {
    assertEquals(1f, recognizedLine("Rx", null, 1.4f)!!.confidence)
    assertEquals(0f, recognizedLine("Rx", null, -0.2f)!!.confidence)
    assertEquals(0f, recognizedLine("Rx", null, 0f)!!.confidence)
    assertEquals(1f, recognizedLine("Rx", null, 1f)!!.confidence)
  }

  @Test
  fun whatMlKitReads_isFreedOnce_andOnlyWhenItIsDone() {
    // Never started, or already done: freed at once
    var released = 0
    releaseWhenDone(null) { released++ }
    releaseWhenDone(TaskCompletionSource<String>().apply { setResult("text") }.task) { released++ }
    assertEquals(2, released)

    // Still reading (the reading was cancelled): freed once ML Kit is done, whether it read the
    // text, failed or was cancelled
    val endings =
        listOf<(Task<String>) -> Task<String>>(
            { it },
            { it.continueWithTask(Runnable::run) { Tasks.forException(IllegalStateException()) } },
            { it.continueWithTask(Runnable::run) { Tasks.forCanceled() } },
        )
    for (end in endings) {
      val mlKit = TaskCompletionSource<String>()
      var freed = 0
      releaseWhenDone(end(mlKit.task)) { freed++ }
      assertEquals(0, freed)
      mlKit.setResult("text")
      assertEquals(1, freed)
    }
  }

  @Test
  fun aReadingCancelledWhileMlKitReads_freesThePhotoAndTheClientOnlyOnceMlKitIsDone() {
    val dispatcher = StandardTestDispatcher()
    // What InputImage needs, as the app does when it starts
    MlKitContext.initializeIfNeeded(ApplicationProvider.getApplicationContext())
    runTest(dispatcher) {
      val photo = folder.newFile("scan.jpg")
      photo.outputStream().use {
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            .compress(Bitmap.CompressFormat.JPEG, 90, it)
      }
      val client = PendingClient()
      val reading = launch { MlKitTextRecognizer(dispatcher) { client }.recognize(photo) }
      advanceUntilIdle()

      reading.cancel()
      advanceUntilIdle()

      assertTrue(reading.isCancelled)
      assertFalse(client.closed)
      assertFalse(client.image!!.isRecycled)
      client.mlKit.setException(IllegalStateException("ML Kit stopped"))
      assertTrue(client.closed)
      assertTrue(client.image!!.isRecycled)
    }
  }

  /** An ML Kit client still reading the photo until [mlKit] completes. */
  private class PendingClient : com.google.mlkit.vision.text.TextRecognizer {
    val mlKit = TaskCompletionSource<Text>()
    var image: Bitmap? = null
    var closed = false

    override fun process(image: InputImage): Task<Text> {
      this.image = image.bitmapInternal
      return mlKit.task
    }

    override fun close() {
      closed = true
    }

    override fun process(image: MlImage): Task<Text> = unused()

    override fun process(bitmap: Bitmap, rotation: Int): Task<Text> = unused()

    override fun process(image: Image, rotation: Int): Task<Text> = unused()

    override fun process(image: Image, rotation: Int, matrix: Matrix): Task<Text> = unused()

    override fun process(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rotation: Int,
        format: Int,
    ): Task<Text> = unused()

    override fun getDetectorType(): Int = unused()

    override fun getOptionalFeatures(): Array<Feature> = unused()

    private fun unused(): Nothing =
        throw UnsupportedOperationException("Not used by the recognizer")
  }
}

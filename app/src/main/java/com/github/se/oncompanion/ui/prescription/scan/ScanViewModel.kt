// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription.scan

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.medication.scan.DraftPrescriptionFromScan
import com.github.se.oncompanion.domain.medication.scan.ScanOutcome
import com.github.se.oncompanion.model.medication.scan.ScanNoticeSettings
import com.github.se.oncompanion.model.medication.scan.ScanPhotoStore
import com.github.se.oncompanion.model.medication.scan.ScanTipSettings
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Where the camera permission stands on the scan screen. */
enum class CameraPermission {
  /** Not known yet: being checked, or Android's permission dialog is open. */
  UNKNOWN,
  /** The camera can be used. */
  GRANTED,
  /** The user refused: the screen explains why the camera is needed and offers manual entry. */
  REFUSED,
}

/** Whether the camera itself is on, once the permission is granted. */
enum class CameraStatus {
  /** Being turned on. */
  STARTING,
  /** On: the preview shows and a photo can be taken. */
  READY,
  /** The phone has no camera that can be used: manual entry is offered instead. */
  UNAVAILABLE,
}

/** Why no prescription could be read on a photo, which says what to do about it. */
enum class NothingRead {
  /** No text: it may be handwritten, blurry or too dark. */
  NO_TEXT,
  /** Text but no medication: it may not be a prescription. */
  NOT_A_PRESCRIPTION,
}

/**
 * What the scan screen shows.
 *
 * @property showNotice the account must acknowledge the scan limits before the tip or camera
 * @property noticeSaveFailed acknowledgment could not be kept; the user can retry or leave
 * @property showUprightTip the tip to hold the phone upright shows, before the camera is asked for
 *   and opened
 * @property permission whether the camera can be used
 * @property permissionRequested Android's permission dialog was already shown on this screen, so it
 *   isn't shown again (e.g. after the phone is rotated)
 * @property camera whether the camera is on
 * @property isCapturing a photo is being taken
 * @property photo the photo just taken, shown so the user checks it before it's used; `null` while
 *   the camera is shown
 * @property captureFailed the last photo couldn't be taken; inline feedback stays until retry
 *   starts or the camera becomes unavailable
 * @property isReading the prescription on [photo] is being read
 * @property nothingRead why no prescription could be read on [photo], if none was: the user retakes
 *   it or enters the prescription manually
 * @property read the prescription just read, for the screen to open the form with; the photo is
 *   then its own, no longer this screen's
 */
data class ScanUiState(
    val showNotice: Boolean = false,
    val noticeSaveFailed: Boolean = false,
    val showUprightTip: Boolean = false,
    val permission: CameraPermission = CameraPermission.UNKNOWN,
    val permissionRequested: Boolean = false,
    val camera: CameraStatus = CameraStatus.STARTING,
    val isCapturing: Boolean = false,
    val photo: File? = null,
    val captureFailed: Boolean = false,
    val isReading: Boolean = false,
    val nothingRead: NothingRead? = null,
    val read: ReadScan? = null,
) {
  /**
   * A photo can be taken: the camera is allowed and on, no photo is being taken, and the last one
   * isn't being checked.
   */
  val canCapture: Boolean
    get() =
        !showNotice &&
            !showUprightTip &&
            permission == CameraPermission.GRANTED &&
            camera == CameraStatus.READY &&
            !isCapturing &&
            photo == null
}

/**
 * State of the prescription scan screen. It has no Android `Context`: the screen checks the
 * permission and drives the camera, and reports here.
 *
 * The photo of a prescription is a medical document: there is at most one, in [photoStore], shown
 * for the user to check, and it is deleted on Retake and when the screen is closed or destroyed,
 * once nothing reads it any more. Photos left by an earlier scan (e.g. the app was killed) are
 * deleted when the screen opens. Once a prescription is read on it, the photo goes with it to the
 * form (see [ScanUiState.read]).
 *
 * @param noticeSettings acknowledgment of the scan limits for the signed-in account
 * @param tipSettings whether to show the tip to hold the phone upright before the camera opens
 * @param draftFromScan reads the prescription on the photo
 */
class ScanViewModel(
    private val photoStore: ScanPhotoStore,
    private val tipSettings: ScanTipSettings,
    private val noticeSettings: ScanNoticeSettings,
    private val draftFromScan: DraftPrescriptionFromScan = DraftPrescriptionFromScan(),
) : ViewModel() {

  private val _uiState =
      MutableStateFlow(
          ScanUiState(
              showNotice = !noticeSettings.accepted,
              showUprightTip = tipSettings.showUprightTip,
          )
      )
  val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

  /** The user closed the screen: a photo that finishes after that must not be kept. */
  private var closed = false
  private var cameraAvailabilityVersion = 0L

  init {
    photoStore.clear()
  }

  /**
   * The user closed the tip to hold the phone upright; with [dontShowAgain] it never shows again on
   * this phone. The camera can now be asked for and opened.
   */
  fun onUprightTipDismissed(dontShowAgain: Boolean) {
    if (dontShowAgain) tipSettings.hideUprightTip()
    _uiState.update { it.copy(showUprightTip = false) }
  }

  /** Acknowledges the notice before the upright tip or camera can open. */
  fun onNoticeAccepted() {
    if (closed || !_uiState.value.showNotice) return
    val saved = noticeSettings.accept()
    _uiState.update { it.copy(showNotice = !saved, noticeSaveFailed = !saved) }
  }

  /** Android's permission dialog is about to be shown. */
  fun onPermissionRequested() {
    _uiState.update { it.copy(permissionRequested = true) }
  }

  /** The camera can be used: already allowed, allowed in the dialog or in the phone's settings. */
  fun onPermissionGranted() {
    _uiState.update { it.copy(permission = CameraPermission.GRANTED) }
  }

  /** The user refused the camera in Android's dialog. */
  fun onPermissionRefused() {
    _uiState.update { it.copy(permission = CameraPermission.REFUSED) }
  }

  /**
   * The camera is being turned on, e.g. again after the phone was rotated: no photo can be taken
   * until it's open.
   */
  fun onCameraStarting() {
    _uiState.update { it.copy(camera = CameraStatus.STARTING) }
  }

  /** The camera is open. */
  fun onCameraReady() {
    _uiState.update { it.copy(camera = CameraStatus.READY) }
  }

  /** The camera can't be used: it couldn't be turned on, or it failed. */
  fun onCameraUnavailable() {
    cameraAvailabilityVersion++
    _uiState.update { it.copy(camera = CameraStatus.UNAVAILABLE, captureFailed = false) }
  }

  /**
   * Takes a photo with [takePhoto], which writes it into the file it's given. Does nothing unless
   * [ScanUiState.canCapture]. If it fails, the unfinished file is deleted.
   */
  fun capture(takePhoto: suspend (File) -> Unit) {
    if (!_uiState.value.canCapture) return
    val file = photoStore.newPhotoFile()
    val availabilityVersion = cameraAvailabilityVersion
    _uiState.update { it.copy(isCapturing = true, captureFailed = false) }
    viewModelScope.launch {
      try {
        takePhoto(file)
        if (closed) {
          // Closed while the photo was being taken: it's not needed any more
          photoStore.delete(file)
          _uiState.update { it.copy(isCapturing = false) }
          return@launch
        }
        // Shown to the user to check before it's used. The camera is turned off meanwhile, and
        // reports "open" again only once it has reopened after Retake
        _uiState.update {
          it.copy(isCapturing = false, photo = file, camera = CameraStatus.STARTING)
        }
      } catch (e: CancellationException) {
        photoStore.delete(file)
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Couldn't take the photo", e)
        photoStore.delete(file)
        // A lost camera invalidates its pending error, even if the camera has reopened since.
        _uiState.update {
          it.copy(
              isCapturing = false,
              captureFailed = availabilityVersion == cameraAvailabilityVersion,
          )
        }
      }
    }
  }

  /**
   * The user wants to use the photo: the prescription on it is read. Once read, [ScanUiState.read]
   * holds it with the photo; if nothing could be read, or reading failed in any way,
   * [ScanUiState.nothingRead]. Does nothing without a photo, while reading, or once nothing was
   * read on it.
   */
  fun usePhoto() {
    val state = _uiState.value
    val photo = state.photo ?: return
    if (state.isReading || state.nothingRead != null) return
    _uiState.update { it.copy(isReading = true) }
    viewModelScope.launch {
      val outcome =
          try {
            draftFromScan(photo)
          } catch (e: CancellationException) {
            if (!isActive) {
              // The screen is gone: the reading has let go of the photo, which is deleted now
              photoStore.delete(photo)
              throw e
            }
            // The scanner cancelling its task is a failure like any other, or the spinner would
            // never stop
            Log.w(TAG, "The scanner cancelled its reading", e)
            ScanOutcome.NoText
          } catch (e: Exception) {
            // Whatever failed, the patient retakes it or enters it manually, rather than
            // waiting for a reading that will never finish
            Log.w(TAG, "Couldn't read the prescription", e)
            ScanOutcome.NoText
          }
      when {
        closed -> {
          // Closed while reading: the photo isn't needed any more
          photoStore.delete(photo)
          _uiState.update { it.copy(isReading = false, photo = null) }
        }
        // The photo goes with the prescription: this screen no longer deletes it
        outcome is ScanOutcome.Read ->
            _uiState.update {
              it.copy(isReading = false, photo = null, read = ReadScan(outcome.prescription, photo))
            }
        else -> {
          val why =
              if (outcome == ScanOutcome.NotAPrescription) NothingRead.NOT_A_PRESCRIPTION
              else NothingRead.NO_TEXT
          _uiState.update { it.copy(isReading = false, nothingRead = why) }
        }
      }
    }
  }

  /** The screen opened the form with the prescription just read. */
  fun onReadOpened() {
    _uiState.update { it.copy(read = null) }
  }

  /** The photo isn't good enough: it's deleted and the camera is shown again. */
  fun retake() {
    if (_uiState.value.isReading) return
    deletePhoto()
    _uiState.update { it.copy(nothingRead = null) }
  }

  /**
   * The user closes the scan screen: the photo is deleted, and so is a photo still being taken once
   * it's finished. A photo being read is deleted once the reading has let go of it.
   */
  fun onClose() {
    closed = true
    if (!_uiState.value.isReading) deletePhoto()
  }

  // The screen is gone for good (e.g. Back, or Android cleared it): no photo must stay behind,
  // including one read but not opened yet. A photo being read is deleted by its reading, which is
  // cancelled with the screen, once it has let go of the photo
  override fun onCleared() {
    if (!_uiState.value.isReading) deletePhoto()
    _uiState.value.read?.let { photoStore.delete(it.photo) }
  }

  // There is at most one photo: the one being checked
  private fun deletePhoto() {
    _uiState.value.photo?.let(photoStore::delete)
    _uiState.update { it.copy(photo = null) }
  }

  private companion object {
    const val TAG = "ScanViewModel"
  }
}

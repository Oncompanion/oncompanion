// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription.scan

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.signedInUid
import com.github.se.oncompanion.model.medication.scan.PreferencesScanTipSettings
import com.github.se.oncompanion.model.medication.scan.ScanNoticeSettingsProvider
import com.github.se.oncompanion.model.medication.scan.ScanPhotoStore
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.appSettingsIntent
import com.github.se.oncompanion.ui.common.hasPermission
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.Spacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Scan a paper prescription with the camera (design: M3, "Scan · Camera"). The camera permission is
 * asked after the notice is acknowledged and the upright tip is closed: at app start, without
 * context, it is refused more often. If it's refused, the screen explains why the camera is needed
 * and offers to enter the prescription manually instead.
 *
 * @param onEnterManually opens the manual entry form
 * @param onBack leaves the scan screen
 * @param onRead opens the form with the prescription read on the photo, which is now its own
 * @param camera the camera; replaced by a fake in tests
 */
@Composable
fun ScanScreen(
    onEnterManually: () -> Unit,
    onBack: () -> Unit,
    onRead: (ReadScan) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ScanViewModel = scanViewModel(),
    camera: ScanCamera = remember { ScanCameraProvider.newCamera() },
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  // No camera permission, preview, or dark-camera styling exists behind the notice.
  if (uiState.showNotice) {
    val leave = {
      viewModel.onClose()
      onBack()
    }
    BackHandler(onBack = leave)
    ScanNoticeContent(viewModel::onNoticeAccepted, leave, modifier, uiState.noticeSaveFailed)
    return
  }

  // A prescription was read: the form opens with it, once
  LaunchedEffect(uiState.read) {
    uiState.read?.let {
      onRead(it)
      viewModel.onReadOpened()
    }
  }

  // Android's permission dialog; its answer goes to the view model
  val permissionLauncher =
      rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.onPermissionGranted() else viewModel.onPermissionRefused()
      }

  // Shows the dialog once, when the camera isn't allowed yet, after the tip to hold the phone
  // upright so the two don't show at once
  LaunchedEffect(uiState.showUprightTip) {
    if (uiState.showUprightTip) return@LaunchedEffect
    if (
        !context.hasPermission(Manifest.permission.CAMERA) &&
            !viewModel.uiState.value.permissionRequested
    ) {
      viewModel.onPermissionRequested()
      permissionLauncher.launch(Manifest.permission.CAMERA)
    }
  }

  // Each time the screen comes back (at start, or from the phone's settings): the camera may be
  // allowed by now
  LifecycleResumeEffect(Unit) {
    if (context.hasPermission(Manifest.permission.CAMERA)) viewModel.onPermissionGranted()
    onPauseOrDispose {}
  }

  // The scan screen is always dark: light status bar icons while it's shown, then back as before
  val view = LocalView.current
  DisposableEffect(view) {
    val controller =
        view.context.findActivity()?.window?.let { WindowCompat.getInsetsController(it, view) }
    val lightIconsBefore = controller?.isAppearanceLightStatusBars
    controller?.isAppearanceLightStatusBars = false
    onDispose {
      if (lightIconsBefore != null) controller.isAppearanceLightStatusBars = lightIconsBefore
    }
  }

  // Turns the camera on once it's allowed and passes on what it reports; leaving the screen stops
  // the collection, which turns the camera off. A new camera (e.g. after a rotation) starts again
  // from "starting", so no photo can be taken before it's open. Not before the tip is closed: it
  // shows before the camera opens. Off while a photo is checked: after Retake it starts again from
  // "starting", so the shutter waits for the camera to really reopen with the viewfinder (with the
  // camera left on, its "open" from before the photo enabled the shutter while it reconfigured)
  if (
      uiState.permission == CameraPermission.GRANTED &&
          !uiState.showUprightTip &&
          uiState.photo == null
  ) {
    LaunchedEffect(camera) {
      try {
        camera.open(context, lifecycleOwner).collect { status ->
          when (status) {
            CameraStatus.STARTING -> viewModel.onCameraStarting()
            CameraStatus.READY -> viewModel.onCameraReady()
            CameraStatus.UNAVAILABLE -> viewModel.onCameraUnavailable()
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Couldn't turn the camera on", e)
        viewModel.onCameraUnavailable()
      }
    }
  }

  ScanContent(
      uiState = uiState,
      onBack = {
        viewModel.onClose()
        onBack()
      },
      onEnterManually = {
        viewModel.onClose()
        onEnterManually()
      },
      onOpenSettings = { context.startActivity(appSettingsIntent(context)) },
      onCapture = { viewModel.capture { file -> camera.takePhoto(context, file) } },
      onRetake = viewModel::retake,
      onUsePhoto = viewModel::usePhoto,
      onUprightTipDismissed = viewModel::onUprightTipDismissed,
      viewfinder = { camera.Viewfinder(it) },
      modifier = modifier,
  )
}

/**
 * The scan view model, with its photos kept in the app's cache and its tip setting on the phone,
 * for the signed-in user.
 */
@Composable
private fun scanViewModel(): ScanViewModel {
  val context = LocalContext.current
  ScanNoticeSettingsProvider.install(context.applicationContext)
  return viewModel {
    ScanViewModel(
        ScanPhotoStore(context.cacheDir),
        noticeSettings =
            ScanNoticeSettingsProvider.forAccount(
                AuthRepositoryProvider.repository.signedInUid(TAG)
            ),
        tipSettings =
            PreferencesScanTipSettings(
                context.getSharedPreferences(SCAN_SETTINGS, Context.MODE_PRIVATE),
                AuthRepositoryProvider.repository.signedInUid(TAG),
            ),
    )
  }
}

// The phone's settings of the scan, apart from the account's data
private const val SCAN_SETTINGS = "scan_settings"

/**
 * Stateless content of the scan screen, so each state can be tested without a camera.
 *
 * @param onOpenSettings opens this app's page in the phone's settings, where the camera can be
 *   allowed after it was refused
 * @param onCapture takes a photo
 * @param onNoticeAccepted acknowledges the scan limits before continuing
 * @param onUprightTipDismissed closes the tip to hold the phone upright, never to show again when
 *   its checkbox is ticked
 * @param onRetake deletes the photo being checked and shows the camera again
 * @param onUsePhoto uses the photo being checked
 * @param viewfinder what the camera sees
 * @param photoDispatcher where the photo is read for the preview, off the main thread; tests pass
 *   their own to control when it's read
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanContent(
    uiState: ScanUiState,
    onBack: () -> Unit,
    onEnterManually: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onCapture: () -> Unit = {},
    onRetake: () -> Unit = {},
    onUsePhoto: () -> Unit = {},
    onUprightTipDismissed: (dontShowAgain: Boolean) -> Unit = {},
    onNoticeAccepted: () -> Unit = {},
    viewfinder: @Composable (Modifier) -> Unit = {},
    photoDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
  if (uiState.showNotice) {
    ScanNoticeContent(onNoticeAccepted, onBack, modifier, uiState.noticeSaveFailed)
    return
  }
  val cameraOff =
      uiState.permission == CameraPermission.REFUSED ||
          (uiState.permission == CameraPermission.GRANTED &&
              uiState.camera == CameraStatus.UNAVAILABLE)

  // A camera screen stays dark whatever the phone's theme: the photo is easier to
  // judge on a dark background
  OncompanionTheme(darkTheme = true) {
    if (uiState.showUprightTip) UprightTip(onUprightTipDismissed)
    Scaffold(
        modifier = modifier.testTag(C.Tag.prescription_scan_screen),
        topBar = {
          TopAppBar(
              title = {
                Text(
                    stringResource(
                        when {
                          uiState.isReading -> R.string.prescription_scan_reading_title
                          uiState.nothingRead == NothingRead.NO_TEXT ->
                              R.string.prescription_scan_nothing_read_title
                          uiState.nothingRead == NothingRead.NOT_A_PRESCRIPTION ->
                              R.string.prescription_scan_not_a_prescription_title
                          uiState.photo != null -> R.string.prescription_scan_check_title
                          else -> R.string.prescription_scan_title
                        }
                    )
                )
              },
              navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag(C.Tag.prescription_scan_close_button),
                ) {
                  Icon(
                      Icons.Filled.Close,
                      contentDescription = stringResource(R.string.prescription_scan_close),
                  )
                }
              },
          )
        },
        bottomBar = {
          // Ways forward when the camera can't be used; "Open settings" only helps after a refusal
          if (cameraOff) {
            CameraOffActions(
                onEnterManually = onEnterManually,
                onOpenSettings =
                    onOpenSettings.takeIf { uiState.permission == CameraPermission.REFUSED },
            )
          }
        },
    ) { padding ->
      val step = uiState.step()
      val content: @Composable (Modifier) -> Unit = {
        ScanStateContent(
            uiState,
            it,
            onEnterManually,
            onCapture,
            onRetake,
            onUsePhoto,
            viewfinder,
            photoDispatcher,
        )
      }
      if (step != null && isCompactHeight()) {
        // A phone held sideways has width to spare, not height: the steps go beside the photo,
        // which keeps its whole height to be checked
        Row(Modifier.fillMaxSize().padding(padding)) {
          ScanSteps(
              step,
              Modifier.verticalScroll(rememberScrollState())
                  .padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.sm),
              vertical = true,
          )
          content(Modifier.weight(1f).fillMaxHeight())
        }
      } else {
        Column(Modifier.fillMaxSize().padding(padding)) {
          step?.let {
            ScanSteps(
                it,
                Modifier.fillMaxWidth()
                    .padding(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        top = Spacing.xs,
                        bottom = Spacing.sm,
                    ),
            )
          }
          content(Modifier.weight(1f).fillMaxWidth())
        }
      }
    }
  }
}

/** What the scan shows with its steps in [uiState]: the camera, the photo, or why neither. */
@Composable
private fun ScanStateContent(
    uiState: ScanUiState,
    modifier: Modifier,
    onEnterManually: () -> Unit,
    onCapture: () -> Unit,
    onRetake: () -> Unit,
    onUsePhoto: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit,
    photoDispatcher: CoroutineDispatcher,
) {
  when {
    // Android's dialog is on top: nothing to show behind it. Behind the tip, the camera
    // being turned on
    uiState.permission == CameraPermission.UNKNOWN && !uiState.showUprightTip ->
        Box(modifier.testTag(C.Tag.prescription_scan_permission_pending))
    uiState.permission == CameraPermission.REFUSED ->
        CameraOff(
            modifier,
            R.string.prescription_scan_camera_off_title,
            R.string.prescription_scan_camera_off_explanation,
        )
    uiState.camera == CameraStatus.UNAVAILABLE ->
        CameraOff(
            modifier,
            R.string.prescription_scan_camera_unavailable_title,
            R.string.prescription_scan_camera_unavailable_explanation,
        )
    uiState.photo != null ->
        PhotoPreview(
            uiState.photo,
            photoDispatcher,
            modifier,
            dimmed = uiState.isReading,
            message = {
              when {
                uiState.isReading -> Reading()
                uiState.nothingRead != null -> NothingRead(uiState.nothingRead)
                else -> CheckPhoto()
              }
            },
            actions =
                when {
                  uiState.isReading -> null
                  uiState.nothingRead != null -> {
                    { NothingReadActions(onEnterManually, onRetake) }
                  }
                  else -> {
                    { CheckPhotoActions(onUsePhoto, onRetake) }
                  }
                },
        )
    else -> CameraView(uiState, onCapture, viewfinder, modifier)
  }
}

private const val TAG = "ScanScreen"

/** The activity showing this context, if any (Compose may wrap it). */
private fun Context.findActivity(): Activity? =
    when (this) {
      is Activity -> this
      is ContextWrapper -> baseContext.findActivity()
      else -> null
    }

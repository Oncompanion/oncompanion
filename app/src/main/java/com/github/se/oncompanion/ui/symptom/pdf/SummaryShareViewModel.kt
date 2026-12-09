// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What "Share as PDF" shows. */
sealed interface SummaryShareUiState {

  /** "Share as PDF" isn't open: no PDF is made or kept. */
  data object Closed : SummaryShareUiState

  /** The PDF is being made. */
  data object Making : SummaryShareUiState

  /**
   * The PDF is made, ready to preview and share.
   *
   * @property pdf the file, its page count and its first page
   */
  data class Ready(val pdf: SummaryPdfFile) : SummaryShareUiState

  /** The PDF couldn't be made: the screen offers to retry. */
  data object Failed : SummaryShareUiState
}

/**
 * Makes the PDF of the symptoms summary for "Share as PDF", and deletes it once the patient leaves:
 * the app keeps no copy of their health details. The PDF made survives a rotation with the
 * ViewModel, so it isn't made again.
 *
 * @param maker writes the PDF on the phone, so it works offline
 */
class SummaryShareViewModel(
    private val maker: SummaryPdfMaker = SummaryPdfMakerProvider.maker,
) : ViewModel() {

  private val _uiState = MutableStateFlow<SummaryShareUiState>(SummaryShareUiState.Closed)
  val uiState: StateFlow<SummaryShareUiState> = _uiState.asStateFlow()

  /** What the open "Share as PDF" makes, kept to make it again on [retry]. */
  private var pdf: SummaryPdf? = null

  private var making: Job? = null

  /**
   * Makes [summary]'s PDF when "Share as PDF" opens. Once open, it keeps the PDF it made, so a
   * rotation, which calls it again, doesn't make another.
   */
  fun open(summary: SummaryPdf) {
    if (_uiState.value != SummaryShareUiState.Closed) return
    pdf = summary
    make()
  }

  /** Makes the PDF again, after it couldn't be made. */
  fun retry() {
    if (pdf != null) make()
  }

  /** Closes "Share as PDF" and deletes its PDF. */
  fun close() {
    making?.cancel()
    pdf = null
    _uiState.value = SummaryShareUiState.Closed
    clear()
  }

  override fun onCleared() {
    // The patient left the summary without closing "Share as PDF" first
    clear()
  }

  private fun make() {
    val summary = pdf ?: return
    making?.cancel()
    _uiState.value = SummaryShareUiState.Making
    making = viewModelScope.launch {
      _uiState.value =
          maker
              .make(summary)
              .fold(
                  onSuccess = SummaryShareUiState::Ready,
                  onFailure = { SummaryShareUiState.Failed },
              )
    }
  }

  /**
   * Deletes the PDF, also when the ViewModel is cleared: the deletion isn't cancelled with its
   * scope, which a cleared ViewModel has already cancelled.
   */
  private fun clear() {
    viewModelScope.launch(NonCancellable) { maker.clear() }
  }
}

// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

/**
 * Runs [test] with `viewModelScope` on the test's virtual time, so what a ViewModel waits for there
 * (e.g. the next midnight) can be fast-forwarded with `advanceTimeBy`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun runTestOnVirtualMain(test: suspend TestScope.() -> Unit): TestResult = runTest {
  Dispatchers.setMain(StandardTestDispatcher(testScheduler))
  try {
    test()
  } finally {
    Dispatchers.resetMain()
  }
}

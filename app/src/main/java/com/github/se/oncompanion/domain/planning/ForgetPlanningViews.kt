// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.planning

import android.util.Log
import com.github.se.oncompanion.domain.auth.SessionMemory
import com.github.se.oncompanion.model.planning.PlanningViewRepositoryProvider

/**
 * Forgets the Planning view every account used last when signing out, so the next session, of any
 * account, opens Planning on the List. MainActivity registers it with the app's
 * [SignOut][com.github.se.oncompanion.domain.auth.SignOut]; being one object, registering it again
 * on each launch of the activity adds nothing. A view it can't forget never stops the sign-out.
 */
object ForgetPlanningViews : SessionMemory {
  private const val TAG = "ForgetPlanningViews"

  // The repository is read at sign-out, so it is the one installed at that moment
  override fun clear() {
    try {
      PlanningViewRepositoryProvider.repository.clear()
    } catch (e: Exception) {
      // Sign-out stops at a memory that throws, skipping its later stages (credentials, the
      // cache, reminders): a view name under a uid isn't worth that
      Log.w(TAG, "Planning views not forgotten: ${e.javaClass.simpleName}")
    }
  }
}

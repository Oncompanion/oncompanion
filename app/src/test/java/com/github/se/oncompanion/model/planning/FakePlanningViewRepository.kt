// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.planning

/** Shared [PlanningViewRepository] of tests, kept in memory like the phone's preferences. */
class FakePlanningViewRepository : PlanningViewRepository {
  /** The view name each account used last, by uid; a test seeds it directly. */
  val views = mutableMapOf<String, String>()
  /** Each save, in order, as uid to view name. */
  val saves = mutableListOf<Pair<String, String>>()
  /** [clear] throws and forgets nothing, like a store that fails. */
  var clearFails = false

  override fun lastView(uid: String): String? = views[uid]

  override fun save(uid: String, view: String) {
    saves += uid to view
    views[uid] = view
  }

  override fun clear() {
    check(!clearFails) { "Planning views not cleared" }
    views.clear()
  }
}

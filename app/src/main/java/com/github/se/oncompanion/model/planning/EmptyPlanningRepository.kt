// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.planning

import kotlinx.coroutines.flow.flowOf

/**
 * Empty source for the initial Planning tab until owning-feature repositories are connected. Emits
 * immediately without Firebase or sample appointments; Planning has no store of its own.
 */
val EmptyPlanningRepository = PlanningRepository { _, _, _ -> flowOf(emptyList()) }

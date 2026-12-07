// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.planning

import kotlinx.coroutines.flow.flowOf

/**
 * A Planning source with nothing in it that emits at once, without Firebase: for tests where
 * Planning's content doesn't matter (AppNavHostTest, PlanningNavigationTest).
 */
val EmptyPlanningRepository = PlanningRepository { _, _, _ -> flowOf(emptyList()) }

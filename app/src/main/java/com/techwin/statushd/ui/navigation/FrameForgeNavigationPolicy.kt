package com.techwin.statushd.ui.navigation

sealed interface NavigationTransitionResult {
    data class Updated(val state: FrameForgeNavigationState) : NavigationTransitionResult
    data class ConfirmActiveVideo(val targetDestination: FrameForgeDestination?, val targetWorkflow: CreateWorkflow?) : NavigationTransitionResult
    data class ConfirmActiveBatch(val targetDestination: FrameForgeDestination?, val targetWorkflow: CreateWorkflow?) : NavigationTransitionResult
    data object AllowSystemBack : NavigationTransitionResult
}

object FrameForgeNavigationPolicy {

    fun selectDestination(
        current: FrameForgeNavigationState,
        target: FrameForgeDestination,
        isVideoProcessing: Boolean,
        isBatchRunningOrStopping: Boolean
    ): NavigationTransitionResult {
        if (current.destination == target) {
            return NavigationTransitionResult.Updated(current)
        }
        if (current.destination == FrameForgeDestination.CREATE) {
            if (current.activeCreateWorkflow == CreateWorkflow.VIDEO && isVideoProcessing) {
                return NavigationTransitionResult.ConfirmActiveVideo(
                    targetDestination = target,
                    targetWorkflow = null
                )
            }
            if (current.activeCreateWorkflow == CreateWorkflow.BATCH && isBatchRunningOrStopping) {
                return NavigationTransitionResult.ConfirmActiveBatch(
                    targetDestination = target,
                    targetWorkflow = null
                )
            }
        }
        return NavigationTransitionResult.Updated(
            current.copy(
                destination = target,
                pendingToolNavigation = null
            )
        )
    }

    fun openCreateWorkflow(
        current: FrameForgeNavigationState,
        workflow: CreateWorkflow,
        isVideoProcessing: Boolean,
        isBatchRunningOrStopping: Boolean
    ): NavigationTransitionResult {
        if (current.destination == FrameForgeDestination.CREATE && current.activeCreateWorkflow == workflow) {
            return NavigationTransitionResult.Updated(current)
        }
        if (current.destination == FrameForgeDestination.CREATE) {
            if (current.activeCreateWorkflow == CreateWorkflow.VIDEO && isVideoProcessing) {
                return NavigationTransitionResult.ConfirmActiveVideo(
                    targetDestination = FrameForgeDestination.CREATE,
                    targetWorkflow = workflow
                )
            }
            if (current.activeCreateWorkflow == CreateWorkflow.BATCH && isBatchRunningOrStopping) {
                return NavigationTransitionResult.ConfirmActiveBatch(
                    targetDestination = FrameForgeDestination.CREATE,
                    targetWorkflow = workflow
                )
            }
        }
        return NavigationTransitionResult.Updated(
            current.copy(
                destination = FrameForgeDestination.CREATE,
                activeCreateWorkflow = workflow,
                pendingToolNavigation = null
            )
        )
    }

    fun selectLibrarySection(
        current: FrameForgeNavigationState,
        section: LibrarySection
    ): FrameForgeNavigationState {
        return current.copy(
            destination = FrameForgeDestination.LIBRARY,
            librarySection = section,
            pendingToolNavigation = null
        )
    }

    fun resolveToolRoute(
        tool: FrameForgeTool,
        context: ToolAvailabilityContext
    ): ToolRouteDecision {
        return when (tool) {
            FrameForgeTool.SMART_CROP -> {
                if (context.hasPreparedPhoto) {
                    ToolRouteDecision.OpenExistingWorkflow
                } else {
                    ToolRouteDecision.RequirePhotoSelection
                }
            }
            FrameForgeTool.VIDEO_TRIM -> {
                if (context.hasSelectedVideo) {
                    ToolRouteDecision.OpenExistingWorkflow
                } else {
                    ToolRouteDecision.RequireVideoSelection
                }
            }
            FrameForgeTool.CAPTION_STUDIO -> {
                if (context.isCaptionStudioIntegrated) {
                    ToolRouteDecision.OpenExistingWorkflow
                } else {
                    ToolRouteDecision.Unavailable
                }
            }
            FrameForgeTool.SEQUENCE_DECK -> {
                if (context.hasPreparedRecentOutputs) {
                    ToolRouteDecision.OpenExistingWorkflow
                } else {
                    ToolRouteDecision.RequireRecentSelection
                }
            }
            FrameForgeTool.PRIVACY_SAFE_SHARE -> {
                if (context.hasPreparedRecentOutputs) {
                    ToolRouteDecision.OpenExistingWorkflow
                } else {
                    ToolRouteDecision.RequireRecentSelection
                }
            }
        }
    }

    fun resolveBackNavigation(
        current: FrameForgeNavigationState,
        isVideoProcessing: Boolean,
        isBatchRunningOrStopping: Boolean
    ): NavigationTransitionResult {
        if (current.destination == FrameForgeDestination.CREATE && current.activeCreateWorkflow != null) {
            if (current.activeCreateWorkflow == CreateWorkflow.VIDEO && isVideoProcessing) {
                return NavigationTransitionResult.ConfirmActiveVideo(
                    targetDestination = FrameForgeDestination.CREATE,
                    targetWorkflow = null
                )
            }
            if (current.activeCreateWorkflow == CreateWorkflow.BATCH && isBatchRunningOrStopping) {
                return NavigationTransitionResult.ConfirmActiveBatch(
                    targetDestination = FrameForgeDestination.CREATE,
                    targetWorkflow = null
                )
            }
            return NavigationTransitionResult.Updated(
                current.copy(activeCreateWorkflow = null, pendingToolNavigation = null)
            )
        }
        if (current.destination != FrameForgeDestination.CREATE) {
            return NavigationTransitionResult.Updated(
                current.copy(destination = FrameForgeDestination.CREATE, pendingToolNavigation = null)
            )
        }
        return NavigationTransitionResult.AllowSystemBack
    }
}

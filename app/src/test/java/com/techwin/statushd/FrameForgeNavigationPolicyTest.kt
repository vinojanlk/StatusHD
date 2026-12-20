package com.techwin.statushd

import com.techwin.statushd.ui.navigation.CreateWorkflow
import com.techwin.statushd.ui.navigation.FrameForgeDestination
import com.techwin.statushd.ui.navigation.FrameForgeNavigationPolicy
import com.techwin.statushd.ui.navigation.FrameForgeNavigationState
import com.techwin.statushd.ui.navigation.FrameForgeTool
import com.techwin.statushd.ui.navigation.LibrarySection
import com.techwin.statushd.ui.navigation.NavigationTransitionResult
import com.techwin.statushd.ui.navigation.ToolAvailabilityContext
import com.techwin.statushd.ui.navigation.ToolRequestPhase
import com.techwin.statushd.ui.navigation.ToolRouteDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameForgeNavigationPolicyTest {

    @Test
    fun defaultDestinationIsCreateWithNoDuplicateDestinations() {
        val state = FrameForgeNavigationState()
        assertEquals(FrameForgeDestination.CREATE, state.destination)
        assertNull(state.activeCreateWorkflow)
        assertEquals(LibrarySection.RECENT_CREATIONS, state.librarySection)
        assertEquals(3, FrameForgeDestination.entries.size)
        assertEquals(
            listOf(FrameForgeDestination.CREATE, FrameForgeDestination.LIBRARY, FrameForgeDestination.TOOLS),
            FrameForgeDestination.entries
        )
    }

    @Test
    fun createWorkflowRoutingOpensPhotoBatchAndVideo() {
        val initial = FrameForgeNavigationState()
        val photo = FrameForgeNavigationPolicy.openCreateWorkflow(initial, CreateWorkflow.PHOTO, false, false)
        assertEquals(
            NavigationTransitionResult.Updated(initial.copy(activeCreateWorkflow = CreateWorkflow.PHOTO)),
            photo
        )
        val batch = FrameForgeNavigationPolicy.openCreateWorkflow(initial, CreateWorkflow.BATCH, false, false)
        assertEquals(
            NavigationTransitionResult.Updated(initial.copy(activeCreateWorkflow = CreateWorkflow.BATCH)),
            batch
        )
        val video = FrameForgeNavigationPolicy.openCreateWorkflow(initial, CreateWorkflow.VIDEO, false, false)
        assertEquals(
            NavigationTransitionResult.Updated(initial.copy(activeCreateWorkflow = CreateWorkflow.VIDEO)),
            video
        )
    }

    @Test
    fun librarySectionRoutingSelectsRecentAndSaved() {
        val initial = FrameForgeNavigationState()
        val saved = FrameForgeNavigationPolicy.selectLibrarySection(initial, LibrarySection.SAVED_STATUSES)
        assertEquals(FrameForgeDestination.LIBRARY, saved.destination)
        assertEquals(LibrarySection.SAVED_STATUSES, saved.librarySection)

        val recent = FrameForgeNavigationPolicy.selectLibrarySection(saved, LibrarySection.RECENT_CREATIONS)
        assertEquals(FrameForgeDestination.LIBRARY, recent.destination)
        assertEquals(LibrarySection.RECENT_CREATIONS, recent.librarySection)
    }

    @Test
    fun toolsDestinationSelectionWorks() {
        val initial = FrameForgeNavigationState()
        val res = FrameForgeNavigationPolicy.selectDestination(initial, FrameForgeDestination.TOOLS, false, false)
        assertEquals(NavigationTransitionResult.Updated(initial.copy(destination = FrameForgeDestination.TOOLS)), res)
    }

    @Test
    fun smartCropRequiresPreparedPhotoContext() {
        assertEquals(
            ToolRouteDecision.RequirePhotoSelection,
            FrameForgeNavigationPolicy.resolveToolRoute(FrameForgeTool.SMART_CROP, ToolAvailabilityContext(hasPreparedPhoto = false))
        )
        assertEquals(
            ToolRouteDecision.OpenExistingWorkflow,
            FrameForgeNavigationPolicy.resolveToolRoute(FrameForgeTool.SMART_CROP, ToolAvailabilityContext(hasPreparedPhoto = true))
        )
    }

    @Test
    fun videoTrimRequiresSelectedVideoContext() {
        assertEquals(
            ToolRouteDecision.RequireVideoSelection,
            FrameForgeNavigationPolicy.resolveToolRoute(FrameForgeTool.VIDEO_TRIM, ToolAvailabilityContext(hasSelectedVideo = false))
        )
        assertEquals(
            ToolRouteDecision.OpenExistingWorkflow,
            FrameForgeNavigationPolicy.resolveToolRoute(FrameForgeTool.VIDEO_TRIM, ToolAvailabilityContext(hasSelectedVideo = true))
        )
    }

    @Test
    fun captionStudioIsUnavailableWhenNotIntegrated() {
        assertEquals(
            ToolRouteDecision.Unavailable,
            FrameForgeNavigationPolicy.resolveToolRoute(FrameForgeTool.CAPTION_STUDIO, ToolAvailabilityContext(isCaptionStudioIntegrated = false))
        )
    }

    @Test
    fun sequenceDeckAndPrivacySafeShareRequirePreparedRecentOutputs() {
        assertEquals(
            ToolRouteDecision.RequireRecentSelection,
            FrameForgeNavigationPolicy.resolveToolRoute(FrameForgeTool.SEQUENCE_DECK, ToolAvailabilityContext(hasPreparedRecentOutputs = false))
        )
        assertEquals(
            ToolRouteDecision.OpenExistingWorkflow,
            FrameForgeNavigationPolicy.resolveToolRoute(FrameForgeTool.SEQUENCE_DECK, ToolAvailabilityContext(hasPreparedRecentOutputs = true))
        )
        assertEquals(
            ToolRouteDecision.RequireRecentSelection,
            FrameForgeNavigationPolicy.resolveToolRoute(FrameForgeTool.PRIVACY_SAFE_SHARE, ToolAvailabilityContext(hasPreparedRecentOutputs = false))
        )
        assertEquals(
            ToolRouteDecision.OpenExistingWorkflow,
            FrameForgeNavigationPolicy.resolveToolRoute(FrameForgeTool.PRIVACY_SAFE_SHARE, ToolAvailabilityContext(hasPreparedRecentOutputs = true))
        )
    }

    @Test
    fun backFromPhotoBatchVideoReturnsToCreateLanding() {
        listOf(CreateWorkflow.PHOTO, CreateWorkflow.BATCH, CreateWorkflow.VIDEO).forEach { workflow ->
            val state = FrameForgeNavigationState(destination = FrameForgeDestination.CREATE, activeCreateWorkflow = workflow)
            val back = FrameForgeNavigationPolicy.resolveBackNavigation(state, isVideoProcessing = false, isBatchRunningOrStopping = false)
            assertEquals(
                NavigationTransitionResult.Updated(state.copy(activeCreateWorkflow = null)),
                back
            )
        }
    }

    @Test
    fun backFromLibraryOrToolsReturnsToCreateAndBackFromCreateLandingAllowsSystemBack() {
        val libState = FrameForgeNavigationState(destination = FrameForgeDestination.LIBRARY, librarySection = LibrarySection.SAVED_STATUSES)
        val libBack = FrameForgeNavigationPolicy.resolveBackNavigation(libState, false, false)
        assertEquals(
            NavigationTransitionResult.Updated(libState.copy(destination = FrameForgeDestination.CREATE)),
            libBack
        )

        val toolsState = FrameForgeNavigationState(destination = FrameForgeDestination.TOOLS)
        val toolsBack = FrameForgeNavigationPolicy.resolveBackNavigation(toolsState, false, false)
        assertEquals(
            NavigationTransitionResult.Updated(toolsState.copy(destination = FrameForgeDestination.CREATE)),
            toolsBack
        )

        val rootCreate = FrameForgeNavigationState(destination = FrameForgeDestination.CREATE, activeCreateWorkflow = null)
        assertEquals(
            NavigationTransitionResult.AllowSystemBack,
            FrameForgeNavigationPolicy.resolveBackNavigation(rootCreate, false, false)
        )
    }

    @Test
    fun activeVideoAndBatchProtectionInterceptDestinationAndBackTransitions() {
        val activeVideo = FrameForgeNavigationState(destination = FrameForgeDestination.CREATE, activeCreateWorkflow = CreateWorkflow.VIDEO)
        assertEquals(
            NavigationTransitionResult.ConfirmActiveVideo(FrameForgeDestination.LIBRARY, null),
            FrameForgeNavigationPolicy.selectDestination(activeVideo, FrameForgeDestination.LIBRARY, isVideoProcessing = true, isBatchRunningOrStopping = false)
        )
        assertEquals(
            NavigationTransitionResult.ConfirmActiveVideo(FrameForgeDestination.CREATE, null),
            FrameForgeNavigationPolicy.resolveBackNavigation(activeVideo, isVideoProcessing = true, isBatchRunningOrStopping = false)
        )

        val activeBatch = FrameForgeNavigationState(destination = FrameForgeDestination.CREATE, activeCreateWorkflow = CreateWorkflow.BATCH)
        assertEquals(
            NavigationTransitionResult.ConfirmActiveBatch(FrameForgeDestination.TOOLS, null),
            FrameForgeNavigationPolicy.selectDestination(activeBatch, FrameForgeDestination.TOOLS, isVideoProcessing = false, isBatchRunningOrStopping = true)
        )
        assertEquals(
            NavigationTransitionResult.ConfirmActiveBatch(FrameForgeDestination.CREATE, null),
            FrameForgeNavigationPolicy.resolveBackNavigation(activeBatch, isVideoProcessing = false, isBatchRunningOrStopping = true)
        )
    }

    @Test
    fun navigationStateContainsNoUriOrPlatformFieldsAndRetainsPrimitives() {
        val fieldTypes = FrameForgeNavigationState::class.java.declaredFields.map { it.type.name }
        assertFalse(fieldTypes.any { it.contains("Uri") || it.contains("Bitmap") || it.contains("Context") || it.contains("Activity") })
        assertTrue(fieldTypes.isNotEmpty())
    }

    @Test
    fun startToolRequestAndToolRequestTransitionsWork() {
        val initial = FrameForgeNavigationState(destination = FrameForgeDestination.TOOLS)
        val result = FrameForgeNavigationPolicy.startToolRequest(
            current = initial,
            tool = FrameForgeTool.SMART_CROP,
            decision = ToolRouteDecision.RequirePhotoSelection
        )
        assertTrue(result is NavigationTransitionResult.Updated)
        val state = (result as NavigationTransitionResult.Updated).state
        assertEquals(FrameForgeDestination.CREATE, state.destination)
        assertEquals(CreateWorkflow.PHOTO, state.activeCreateWorkflow)
        assertNotNull(state.pendingToolRequest)
        assertEquals(FrameForgeTool.SMART_CROP, state.pendingToolRequest?.tool)
        assertEquals(FrameForgeDestination.TOOLS, state.pendingToolRequest?.origin)
        assertEquals(ToolRequestPhase.AWAITING_SELECTION, state.pendingToolRequest?.phase)

        // On media selected
        val selectedState = FrameForgeNavigationPolicy.onMediaSelectedForTool(state)
        assertEquals(ToolRequestPhase.READY_TO_OPEN, selectedState.pendingToolRequest?.phase)

        // Clear tool request
        val clearedState = FrameForgeNavigationPolicy.clearPendingToolRequest(selectedState)
        assertNull(clearedState.pendingToolRequest)

        // Cancel tool request
        val canceledState = FrameForgeNavigationPolicy.onMediaSelectionCanceled(state)
        assertEquals(FrameForgeDestination.TOOLS, canceledState.destination)
        assertNull(canceledState.activeCreateWorkflow)
        assertNull(canceledState.pendingToolRequest)
    }

    @Test
    fun resolveBackNavigationWithPendingToolRequestCancelsToOrigin() {
        val initial = FrameForgeNavigationState(destination = FrameForgeDestination.TOOLS)
        val result = FrameForgeNavigationPolicy.startToolRequest(
            current = initial,
            tool = FrameForgeTool.VIDEO_TRIM,
            decision = ToolRouteDecision.RequireVideoSelection
        )
        val state = (result as NavigationTransitionResult.Updated).state
        val backResult = FrameForgeNavigationPolicy.resolveBackNavigation(state, false, false)
        assertTrue(backResult is NavigationTransitionResult.Updated)
        val backState = (backResult as NavigationTransitionResult.Updated).state
        assertEquals(FrameForgeDestination.TOOLS, backState.destination)
        assertNull(backState.activeCreateWorkflow)
        assertNull(backState.pendingToolRequest)
    }
}

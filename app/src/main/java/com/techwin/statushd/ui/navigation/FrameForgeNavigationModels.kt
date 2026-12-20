package com.techwin.statushd.ui.navigation

enum class FrameForgeDestination(
    val navLabel: String,
    val contentDescription: String
) {
    CREATE(navLabel = "Create", contentDescription = "Create tab"),
    LIBRARY(navLabel = "Library", contentDescription = "Library tab"),
    TOOLS(navLabel = "Tools", contentDescription = "Tools tab")
}

enum class CreateWorkflow {
    PHOTO,
    BATCH,
    VIDEO
}

enum class LibrarySection(val label: String) {
    RECENT_CREATIONS("Recent Creations"),
    SAVED_STATUSES("Saved Statuses")
}

enum class FrameForgeTool {
    SMART_CROP,
    VIDEO_TRIM,
    CAPTION_STUDIO,
    SEQUENCE_DECK,
    PRIVACY_SAFE_SHARE
}

sealed interface ToolRouteDecision {
    data object OpenExistingWorkflow : ToolRouteDecision
    data object RequirePhotoSelection : ToolRouteDecision
    data object RequireVideoSelection : ToolRouteDecision
    data object RequireRecentSelection : ToolRouteDecision
    data object Unavailable : ToolRouteDecision
}

data class ToolAvailabilityContext(
    val hasPreparedPhoto: Boolean = false,
    val hasSelectedVideo: Boolean = false,
    val hasPreparedRecentOutputs: Boolean = false,
    val isCaptionStudioIntegrated: Boolean = false
)

enum class ToolRequestPhase {
    AWAITING_SELECTION,
    READY_TO_OPEN
}

data class PendingToolRequest(
    val tool: FrameForgeTool,
    val origin: FrameForgeDestination,
    val phase: ToolRequestPhase
) : java.io.Serializable

data class FrameForgeNavigationState(
    val destination: FrameForgeDestination = FrameForgeDestination.CREATE,
    val activeCreateWorkflow: CreateWorkflow? = null,
    val librarySection: LibrarySection = LibrarySection.RECENT_CREATIONS,
    val pendingToolNavigation: FrameForgeTool? = null,
    val pendingToolRequest: PendingToolRequest? = null
)

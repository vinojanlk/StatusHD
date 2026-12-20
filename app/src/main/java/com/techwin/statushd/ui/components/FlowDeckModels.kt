package com.techwin.statushd.ui.components

import androidx.compose.runtime.Immutable
import com.techwin.statushd.PhotoQualityMode
import com.techwin.statushd.QualityMode
import com.techwin.statushd.VideoSharingHelper
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType

enum class FlowDeckDestination(val tabIndex: Int, val navLabel: String) {
    VIDEO(0, "Video"),
    PHOTO(1, "Photo"),
    SAVED(2, "Saved");

    companion object {
        fun fromTabIndex(index: Int): FlowDeckDestination {
            return entries.firstOrNull { it.tabIndex == index } ?: VIDEO
        }
    }
}

enum class FlowDeckArtworkType {
    VIDEO_FRAMES,
    PHOTO_FRAMES,
    SAVED_DISCONNECTED,
    SAVED_CONNECTED,
    SAVED_EXPIRED
}

enum class FlowDeckTone {
    PRIMARY,
    SECONDARY,
    TERTIARY,
    ERROR
}

enum class SavedPortalVisualState {
    LOADING,
    DISCONNECTED,
    CONNECTED,
    EXPIRED,
    ERROR
}

@Immutable
data class FlowDeckHeaderState(
    val destination: FlowDeckDestination,
    val label: String,
    val title: String,
    val supportingText: String,
    val actionLabel: String?,
    val tone: FlowDeckTone,
    val artworkType: FlowDeckArtworkType,
    val itemCountHint: Int = 0,
    val isBusy: Boolean = false
)

@Immutable
data class FlowDeckModeOption<T>(
    val value: T,
    val title: String,
    val badgeText: String,
    val primaryBenefit: String,
    val detailText: String,
    val estimateText: String = "",
    val isSelected: Boolean,
    val contentDescription: String? = null
)

@Immutable
data class RecentCreationRibbonItem(
    val id: String,
    val mediaType: RecentCreationMediaType,
    val displayTitle: String,
    val outputUri: String,
    val badgeText: String,
    val detailText: String
)

object FlowDeckPolicy {

    const val MAX_RIBBON_ITEMS = 3

    fun headerStateFor(
        destination: FlowDeckDestination,
        savedPortalState: SavedPortalVisualState = SavedPortalVisualState.DISCONNECTED,
        savedItemCount: Int = 0,
        isRefreshing: Boolean = false
    ): FlowDeckHeaderState {
        return when (destination) {
            FlowDeckDestination.VIDEO -> FlowDeckHeaderState(
                destination = FlowDeckDestination.VIDEO,
                label = "VIDEO",
                title = "Make every frame count",
                supportingText = "Prepare and split an existing video while keeping more visible detail.",
                actionLabel = "Choose video",
                tone = FlowDeckTone.PRIMARY,
                artworkType = FlowDeckArtworkType.VIDEO_FRAMES
            )
            FlowDeckDestination.PHOTO -> FlowDeckHeaderState(
                destination = FlowDeckDestination.PHOTO,
                label = "PHOTO",
                title = "Sharper photos, lighter files",
                supportingText = "Resize an existing JPEG without stretching or cropping.",
                actionLabel = "Choose photo",
                tone = FlowDeckTone.SECONDARY,
                artworkType = FlowDeckArtworkType.PHOTO_FRAMES
            )
            FlowDeckDestination.SAVED -> when (savedPortalState) {
                SavedPortalVisualState.CONNECTED -> FlowDeckHeaderState(
                    destination = FlowDeckDestination.SAVED,
                    label = "SAVED",
                    title = "Folder connected",
                    supportingText = if (savedItemCount > 0) {
                        "$savedItemCount ${if (savedItemCount == 1) "item" else "items"} ready to keep or optimize."
                    } else {
                        "View a status in the messaging app, then refresh."
                    },
                    actionLabel = if (savedItemCount > 0) "Refresh" else null,
                    tone = FlowDeckTone.PRIMARY,
                    artworkType = FlowDeckArtworkType.SAVED_CONNECTED,
                    itemCountHint = savedItemCount,
                    isBusy = isRefreshing
                )
                SavedPortalVisualState.EXPIRED -> FlowDeckHeaderState(
                    destination = FlowDeckDestination.SAVED,
                    label = "SAVED",
                    title = "Folder access expired",
                    supportingText = "Choose the folder again to restore access.",
                    actionLabel = "Choose folder again",
                    tone = FlowDeckTone.ERROR,
                    artworkType = FlowDeckArtworkType.SAVED_EXPIRED
                )
                SavedPortalVisualState.LOADING -> FlowDeckHeaderState(
                    destination = FlowDeckDestination.SAVED,
                    label = "SAVED",
                    title = "Checking status folder",
                    supportingText = "Verifying your authorized folder connection.",
                    actionLabel = null,
                    tone = FlowDeckTone.TERTIARY,
                    artworkType = FlowDeckArtworkType.SAVED_DISCONNECTED,
                    isBusy = true
                )
                SavedPortalVisualState.ERROR -> FlowDeckHeaderState(
                    destination = FlowDeckDestination.SAVED,
                    label = "SAVED",
                    title = "Could not open folder",
                    supportingText = "Try refreshing or choosing the status folder again.",
                    actionLabel = "Retry",
                    tone = FlowDeckTone.ERROR,
                    artworkType = FlowDeckArtworkType.SAVED_EXPIRED
                )
                SavedPortalVisualState.DISCONNECTED -> FlowDeckHeaderState(
                    destination = FlowDeckDestination.SAVED,
                    label = "SAVED",
                    title = "No statuses loaded",
                    supportingText = "Tap retry to load available status media.",
                    actionLabel = "Retry",
                    tone = FlowDeckTone.TERTIARY,
                    artworkType = FlowDeckArtworkType.SAVED_DISCONNECTED
                )
            }
        }
    }

    fun videoModeOptions(
        selectedMode: QualityMode,
        durationMs: Long = 0L
    ): List<FlowDeckModeOption<QualityMode>> {
        val hasDuration = durationMs > 0L
        val fullHdParts = if (hasDuration) {
            VideoSharingHelper.calculatePartCount(durationMs, QualityMode.FULL_HD.splitTime)
        } else 0
        val hdLongParts = if (hasDuration) {
            VideoSharingHelper.calculatePartCount(durationMs, QualityMode.HD_LONG.splitTime)
        } else 0

        return listOf(
            FlowDeckModeOption(
                value = QualityMode.FULL_HD,
                title = "Full HD Detail",
                badgeText = "1080p",
                primaryBenefit = if (hasDuration) "More detail" else "Best for fine detail",
                detailText = if (hasDuration) "Up to 30 sec per part" else "30-second parts",
                estimateText = if (hasDuration && selectedMode == QualityMode.FULL_HD) {
                    "Estimated output: $fullHdParts ${if (fullHdParts == 1) "part" else "parts"}"
                } else "",
                isSelected = selectedMode == QualityMode.FULL_HD
            ),
            FlowDeckModeOption(
                value = QualityMode.HD_LONG,
                title = "HD Longer",
                badgeText = "720p",
                primaryBenefit = if (hasDuration) "Fewer parts" else "Best for fewer parts",
                detailText = if (hasDuration) "Up to 60 sec per part" else "60-second parts",
                estimateText = if (hasDuration && selectedMode == QualityMode.HD_LONG) {
                    "Estimated output: $hdLongParts ${if (hdLongParts == 1) "part" else "parts"}"
                } else "",
                isSelected = selectedMode == QualityMode.HD_LONG
            )
        )
    }

    fun photoModeOptions(
        selectedMode: PhotoQualityMode,
        impactPreview: com.techwin.statushd.ModeImpactPreview? = null
    ): List<FlowDeckModeOption<PhotoQualityMode>> {
        if (impactPreview != null) {
            return impactPreview.options.map { option ->
                val primaryBen = when (option.mode) {
                    PhotoQualityMode.STATUS_HD -> "Optimized for Status • Crisp detail"
                    PhotoQualityMode.SMALLER_FILE -> "Faster sharing • Reduced file size"
                }
                val cd = if (option.noUpscaleApplied) {
                    "${option.title}. Original dimensions preserved at ${option.outputWidth} by ${option.outputHeight} pixels. Quality ${option.jpegQuality}."
                } else {
                    "${option.title}. Output ${option.outputWidth} by ${option.outputHeight} pixels. Quality ${option.jpegQuality}."
                }
                FlowDeckModeOption(
                    value = option.mode,
                    title = option.title,
                    badgeText = "Quality ${option.jpegQuality}",
                    primaryBenefit = primaryBen,
                    detailText = "",
                    isSelected = selectedMode == option.mode,
                    contentDescription = cd
                )
            }
        }
        return listOf(
            FlowDeckModeOption(
                value = PhotoQualityMode.STATUS_HD,
                title = "Status HD",
                badgeText = "Quality 90",
                primaryBenefit = "Optimized for Status • Crisp detail",
                detailText = "",
                isSelected = selectedMode == PhotoQualityMode.STATUS_HD
            ),
            FlowDeckModeOption(
                value = PhotoQualityMode.SMALLER_FILE,
                title = "Smaller File",
                badgeText = "Quality 80",
                primaryBenefit = "Faster sharing • Reduced file size",
                detailText = "",
                isSelected = selectedMode == PhotoQualityMode.SMALLER_FILE
            )
        )
    }

    fun selectRecentRibbonItems(
        creations: List<RecentCreation>,
        maxCount: Int = MAX_RIBBON_ITEMS
    ): List<RecentCreationRibbonItem> {
        if (maxCount <= 0) return emptyList()
        return creations
            .asSequence()
            .filter { it.availability == RecentCreationAvailability.AVAILABLE }
            .take(maxCount)
            .map { creation ->
                val isPhoto = creation.mediaType == RecentCreationMediaType.PHOTO
                val safeTitle = sanitizeDisplayName(creation.displayName, creation.mediaType)
                val badge = if (isPhoto) {
                    "Photo"
                } else if (creation.videoPartIndex != null && (creation.videoPartCount ?: 0) > 1) {
                    "Part ${creation.videoPartIndex}/${creation.videoPartCount}"
                } else {
                    "Video"
                }
                val detail = when {
                    creation.durationMs != null && creation.durationMs > 0 -> {
                        val sec = (creation.durationMs + 500) / 1000
                        "${sec}s"
                    }
                    creation.width != null && creation.height != null && creation.width > 0 && creation.height > 0 -> {
                        "${creation.width} × ${creation.height}"
                    }
                    else -> creation.outputMode.replace("_", " ")
                }
                RecentCreationRibbonItem(
                    id = creation.id,
                    mediaType = creation.mediaType,
                    displayTitle = safeTitle,
                    outputUri = creation.outputUri,
                    badgeText = badge,
                    detailText = detail
                )
            }
            .toList()
    }

    fun sanitizeDisplayName(rawName: String?, mediaType: RecentCreationMediaType): String {
        val fallback = if (mediaType == RecentCreationMediaType.PHOTO) "Prepared photo" else "Prepared video"
        val trimmed = rawName?.trim().orEmpty()
        if (trimmed.isEmpty()) return fallback
        val lower = trimmed.lowercase()
        val hasUnsafePathOrUri =
            lower.contains("content://") ||
                lower.contains("file://") ||
                lower.contains("/storage/") ||
                lower.contains("/emulated/") ||
                lower.contains("primary:") ||
                lower.contains("com.whatsapp") ||
                trimmed.contains('\\')
        return if (hasUnsafePathOrUri) fallback else trimmed
    }
}

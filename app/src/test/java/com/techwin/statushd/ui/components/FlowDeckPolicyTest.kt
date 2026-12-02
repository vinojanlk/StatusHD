package com.techwin.statushd.ui.components

import com.techwin.statushd.PhotoQualityMode
import com.techwin.statushd.QualityMode
import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowDeckPolicyTest {

    @Test
    fun destinationFromTabIndex_mapsThreeDestinationsAndFallsBackToVideo() {
        assertEquals(FlowDeckDestination.VIDEO, FlowDeckDestination.fromTabIndex(0))
        assertEquals(FlowDeckDestination.PHOTO, FlowDeckDestination.fromTabIndex(1))
        assertEquals(FlowDeckDestination.SAVED, FlowDeckDestination.fromTabIndex(2))
        assertEquals(FlowDeckDestination.VIDEO, FlowDeckDestination.fromTabIndex(-1))
        assertEquals(FlowDeckDestination.VIDEO, FlowDeckDestination.fromTabIndex(3))
    }

    @Test
    fun headerStateFor_videoAndPhotoReturnExpectedCopyAndTones() {
        val video = FlowDeckPolicy.headerStateFor(FlowDeckDestination.VIDEO)
        assertEquals("VIDEO", video.label)
        assertEquals("Make every frame count", video.title)
        assertEquals("Choose video", video.actionLabel)
        assertEquals(FlowDeckTone.PRIMARY, video.tone)
        assertEquals(FlowDeckArtworkType.VIDEO_FRAMES, video.artworkType)

        val photo = FlowDeckPolicy.headerStateFor(FlowDeckDestination.PHOTO)
        assertEquals("PHOTO", photo.label)
        assertEquals("Sharper photos, lighter files", photo.title)
        assertEquals("Choose photo", photo.actionLabel)
        assertEquals(FlowDeckTone.SECONDARY, photo.tone)
        assertEquals(FlowDeckArtworkType.PHOTO_FRAMES, photo.artworkType)
    }

    @Test
    fun headerStateFor_savedCoversAllPortalStates() {
        val disconnected = FlowDeckPolicy.headerStateFor(
            destination = FlowDeckDestination.SAVED,
            savedPortalState = SavedPortalVisualState.DISCONNECTED
        )
        assertEquals("Connect your status folder", disconnected.title)
        assertEquals("Choose folder", disconnected.actionLabel)
        assertEquals(FlowDeckArtworkType.SAVED_DISCONNECTED, disconnected.artworkType)

        val connectedEmpty = FlowDeckPolicy.headerStateFor(
            destination = FlowDeckDestination.SAVED,
            savedPortalState = SavedPortalVisualState.CONNECTED,
            savedItemCount = 0
        )
        assertEquals("Folder connected", connectedEmpty.title)
        assertNull(connectedEmpty.actionLabel)
        assertEquals(FlowDeckArtworkType.SAVED_CONNECTED, connectedEmpty.artworkType)

        val connectedOne = FlowDeckPolicy.headerStateFor(
            destination = FlowDeckDestination.SAVED,
            savedPortalState = SavedPortalVisualState.CONNECTED,
            savedItemCount = 1,
            isRefreshing = true
        )
        assertEquals("1 item ready to keep or optimize.", connectedOne.supportingText)
        assertEquals("Refresh", connectedOne.actionLabel)
        assertTrue(connectedOne.isBusy)

        val connectedMany = FlowDeckPolicy.headerStateFor(
            destination = FlowDeckDestination.SAVED,
            savedPortalState = SavedPortalVisualState.CONNECTED,
            savedItemCount = 4
        )
        assertEquals("4 items ready to keep or optimize.", connectedMany.supportingText)

        val expired = FlowDeckPolicy.headerStateFor(
            destination = FlowDeckDestination.SAVED,
            savedPortalState = SavedPortalVisualState.EXPIRED
        )
        assertEquals("Folder access expired", expired.title)
        assertEquals("Choose folder again", expired.actionLabel)
        assertEquals(FlowDeckTone.ERROR, expired.tone)
        assertEquals(FlowDeckArtworkType.SAVED_EXPIRED, expired.artworkType)

        val loading = FlowDeckPolicy.headerStateFor(
            destination = FlowDeckDestination.SAVED,
            savedPortalState = SavedPortalVisualState.LOADING
        )
        assertNull(loading.actionLabel)
        assertTrue(loading.isBusy)

        val error = FlowDeckPolicy.headerStateFor(
            destination = FlowDeckDestination.SAVED,
            savedPortalState = SavedPortalVisualState.ERROR
        )
        assertEquals("Retry", error.actionLabel)
        assertEquals(FlowDeckTone.ERROR, error.tone)
    }

    @Test
    fun videoModeOptions_idleAndDurationSelectedExposeExpectedMetadata() {
        val idle = FlowDeckPolicy.videoModeOptions(selectedMode = QualityMode.FULL_HD, durationMs = 0L)
        assertEquals(2, idle.size)
        assertEquals("Full HD Detail", idle[0].title)
        assertEquals("1080p", idle[0].badgeText)
        assertEquals("Best for fine detail", idle[0].primaryBenefit)
        assertEquals("30-second parts", idle[0].detailText)
        assertTrue(idle[0].isSelected)
        assertFalse(idle[1].isSelected)

        val selected = FlowDeckPolicy.videoModeOptions(selectedMode = QualityMode.HD_LONG, durationMs = 95_000L)
        assertFalse(selected[0].isSelected)
        assertEquals("", selected[0].estimateText)
        assertTrue(selected[1].isSelected)
        assertEquals("Estimated output: 2 parts", selected[1].estimateText)
    }

    @Test
    fun photoModeOptions_tracksSelectedMode() {
        val statusHd = FlowDeckPolicy.photoModeOptions(PhotoQualityMode.STATUS_HD)
        assertEquals(2, statusHd.size)
        assertTrue(statusHd[0].isSelected)
        assertEquals("Quality 90", statusHd[0].badgeText)
        assertFalse(statusHd[1].isSelected)
        assertEquals("Quality 80", statusHd[1].badgeText)

        val smaller = FlowDeckPolicy.photoModeOptions(PhotoQualityMode.SMALLER_FILE)
        assertFalse(smaller[0].isSelected)
        assertTrue(smaller[1].isSelected)
    }

    @Test
    fun selectRecentRibbonItems_filtersMissingCapsAtThreeAndFormatsItems() {
        val creations = listOf(
            sampleCreation(
                id = "missing",
                name = "Missing.jpg",
                availability = RecentCreationAvailability.MISSING
            ),
            sampleCreation(
                id = "1",
                name = "content://media/external/images/1",
                type = RecentCreationMediaType.PHOTO,
                width = 1440,
                height = 1920
            ),
            sampleCreation(
                id = "2",
                name = "Clip_Part_1.mp4",
                type = RecentCreationMediaType.VIDEO,
                durationMs = 29_800L,
                partIndex = 1,
                partCount = 2
            ),
            sampleCreation(
                id = "3",
                name = "SingleClip.mp4",
                type = RecentCreationMediaType.VIDEO,
                durationMs = 12_000L,
                partIndex = 1,
                partCount = 1
            ),
            sampleCreation(
                id = "4",
                name = "Fourth.jpg",
                type = RecentCreationMediaType.PHOTO
            )
        )

        val ribbon = FlowDeckPolicy.selectRecentRibbonItems(creations)
        assertEquals(3, ribbon.size)
        assertEquals(listOf("1", "2", "3"), ribbon.map { it.id })

        assertEquals("Prepared photo", ribbon[0].displayTitle)
        assertEquals("Photo", ribbon[0].badgeText)
        assertEquals("1440 × 1920", ribbon[0].detailText)

        assertEquals("Clip_Part_1.mp4", ribbon[1].displayTitle)
        assertEquals("Part 1/2", ribbon[1].badgeText)
        assertEquals("30s", ribbon[1].detailText)

        assertEquals("SingleClip.mp4", ribbon[2].displayTitle)
        assertEquals("Video", ribbon[2].badgeText)
        assertEquals("12s", ribbon[2].detailText)
    }

    @Test
    fun sanitizeDisplayName_masksUrisPathsAndPackageIds() {
        assertEquals(
            "Prepared photo",
            FlowDeckPolicy.sanitizeDisplayName("/storage/emulated/0/Pictures/a.jpg", RecentCreationMediaType.PHOTO)
        )
        assertEquals(
            "Prepared video",
            FlowDeckPolicy.sanitizeDisplayName("file:///sdcard/Status.mp4", RecentCreationMediaType.VIDEO)
        )
        assertEquals(
            "Prepared photo",
            FlowDeckPolicy.sanitizeDisplayName("primary:Android/media/com.whatsapp/.Statuses/1.jpg", RecentCreationMediaType.PHOTO)
        )
        assertEquals(
            "Prepared photo",
            FlowDeckPolicy.sanitizeDisplayName("C:\\temp\\photo.jpg", RecentCreationMediaType.PHOTO)
        )
        assertEquals(
            "Prepared video",
            FlowDeckPolicy.sanitizeDisplayName("   ", RecentCreationMediaType.VIDEO)
        )
        assertEquals(
            "IMG_StatusHD_01.jpg",
            FlowDeckPolicy.sanitizeDisplayName("IMG_StatusHD_01.jpg", RecentCreationMediaType.PHOTO)
        )
    }

    @Test
    fun resolveDuration_returnsZeroWhenReducedMotionEnabled() {
        assertEquals(320, FlowDeckMotion.resolveDuration(320, reducedMotion = false))
        assertEquals(0, FlowDeckMotion.resolveDuration(320, reducedMotion = true))
        assertEquals(0, FlowDeckMotion.resolveDuration(850, reducedMotion = true))
    }

    private fun sampleCreation(
        id: String,
        name: String,
        type: RecentCreationMediaType = RecentCreationMediaType.PHOTO,
        availability: RecentCreationAvailability = RecentCreationAvailability.AVAILABLE,
        width: Int? = null,
        height: Int? = null,
        durationMs: Long? = null,
        partIndex: Int? = null,
        partCount: Int? = null
    ): RecentCreation {
        return RecentCreation(
            id = id,
            outputUri = "content://media/external/file/$id",
            mediaType = type,
            origin = if (type == RecentCreationMediaType.PHOTO) RecentCreationOrigin.SINGLE_PHOTO else RecentCreationOrigin.VIDEO,
            outputMode = "STATUS_HD",
            mimeType = if (type == RecentCreationMediaType.PHOTO) "image/jpeg" else "video/mp4",
            displayName = name,
            sizeBytes = 1024L,
            width = width,
            height = height,
            durationMs = durationMs,
            videoPartIndex = partIndex,
            videoPartCount = partCount,
            createdAtEpochMs = 1_700_000_000_000L,
            availability = availability
        )
    }
}

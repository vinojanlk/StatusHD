package com.techwin.statushd.feature.privacy

import com.techwin.statushd.PhotoQualityMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class PrivacySafeSharePolicyTest {

    @Test
    fun requestValidation_acceptsPreparedContentUriAndRejectsInvalidOrSourceUri() {
        val preparedPhoto = "content://media/external/images/media/101"
        val sourcePhoto = "content://media/external/images/media/99"

        assertTrue(PrivacySafeSharePolicy.isValidPreparedOutputIdentifier(preparedPhoto, sourcePhoto))
        assertFalse(PrivacySafeSharePolicy.isValidPreparedOutputIdentifier(preparedPhoto, preparedPhoto))
        assertFalse(PrivacySafeSharePolicy.isValidPreparedOutputIdentifier(null))
        assertFalse(PrivacySafeSharePolicy.isValidPreparedOutputIdentifier("   "))
        assertFalse(PrivacySafeSharePolicy.isValidPreparedOutputIdentifier("content://"))
        assertFalse(PrivacySafeSharePolicy.isValidPreparedOutputIdentifier("file:///sdcard/DCIM/a.jpg"))
        assertFalse(PrivacySafeSharePolicy.isValidPreparedOutputIdentifier("/storage/emulated/0/Pictures/a.jpg"))
        assertFalse(PrivacySafeSharePolicy.isValidPreparedOutputIdentifier("C:\\temp\\a.jpg"))
        assertFalse(PrivacySafeSharePolicy.isValidPreparedOutputIdentifier("content://media/external/../secret/1"))
        assertFalse(PrivacySafeSharePolicy.isValidPreparedOutputIdentifier("content://media\\secret\\1"))
    }

    @Test
    fun createRequest_routesPhotoAndVideoWithAuthoritativeQualityAndMime() {
        val photoHd = PrivacySafeSharePolicy.createRequest(
            outputIdentifier = "content://media/external/images/media/200",
            mediaType = PrivacySafeMediaType.PHOTO,
            outputMode = PhotoQualityMode.STATUS_HD.name
        )
        assertNotNull(photoHd)
        assertEquals(PrivacySafeMediaType.PHOTO, photoHd!!.mediaType)
        assertEquals("image/jpeg", photoHd.mimeType)
        assertEquals(90, photoHd.jpegQuality)

        val photoSmaller = PrivacySafeSharePolicy.createRequest(
            outputIdentifier = "content://media/external/images/media/201",
            mediaType = PrivacySafeMediaType.PHOTO,
            outputMode = PhotoQualityMode.SMALLER_FILE.title
        )
        assertNotNull(photoSmaller)
        assertEquals(80, photoSmaller!!.jpegQuality)

        val photoDefault = PrivacySafeSharePolicy.createRequest(
            outputIdentifier = "content://media/external/images/media/202",
            mediaType = PrivacySafeMediaType.PHOTO,
            outputMode = null
        )
        assertNotNull(photoDefault)
        assertEquals(90, photoDefault!!.jpegQuality)

        val videoReq = PrivacySafeSharePolicy.createRequest(
            outputIdentifier = "content://media/external/video/media/300",
            mediaType = PrivacySafeMediaType.VIDEO,
            outputMode = "FULL_HD"
        )
        assertNotNull(videoReq)
        assertEquals(PrivacySafeMediaType.VIDEO, videoReq!!.mediaType)
        assertEquals("video/mp4", videoReq.mimeType)
        assertNull(videoReq.jpegQuality)

        val rejectedSource = PrivacySafeSharePolicy.createRequest(
            outputIdentifier = "content://media/external/video/media/300",
            mediaType = PrivacySafeMediaType.VIDEO,
            sourceIdentifier = "content://media/external/video/media/300"
        )
        assertNull(rejectedSource)
    }

    @Test
    fun opaqueFilename_enforcesUuidAndExtensionOnly() {
        val uuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")
        val photoName = PrivacySafeSharePolicy.generateOpaqueFileName(PrivacySafeMediaType.PHOTO, uuid)
        val videoName = PrivacySafeSharePolicy.generateOpaqueFileName(PrivacySafeMediaType.VIDEO, uuid)

        assertEquals("123e4567-e89b-12d3-a456-426614174000.jpg", photoName)
        assertEquals("123e4567-e89b-12d3-a456-426614174000.mp4", videoName)
        assertTrue(PrivacySafeSharePolicy.isOpaqueTemporaryFileName(photoName))
        assertTrue(PrivacySafeSharePolicy.isOpaqueTemporaryFileName(videoName))

        assertFalse(PrivacySafeSharePolicy.isOpaqueTemporaryFileName("vacation_IMG_1234.jpg"))
        assertFalse(PrivacySafeSharePolicy.isOpaqueTemporaryFileName("123e4567-e89b-12d3-a456-426614174000.png"))
        assertFalse(PrivacySafeSharePolicy.isOpaqueTemporaryFileName("../123e4567-e89b-12d3-a456-426614174000.jpg"))
        assertFalse(PrivacySafeSharePolicy.isOpaqueTemporaryFileName("sub/123e4567-e89b-12d3-a456-426614174000.jpg"))
        assertFalse(PrivacySafeSharePolicy.isOpaqueTemporaryFileName(""))
    }

    @Test
    fun staleThreshold_is24Hours() {
        val now = 1_700_000_000_000L
        val maxAge = 24L * 60L * 60L * 1000L
        assertEquals(maxAge, PrivacySafeSharePolicy.STALE_MAX_AGE_MS)

        assertFalse(PrivacySafeSharePolicy.isStale(now - maxAge + 1L, now))
        assertFalse(PrivacySafeSharePolicy.isStale(now - 60_000L, now))
        assertTrue(PrivacySafeSharePolicy.isStale(now - maxAge, now))
        assertTrue(PrivacySafeSharePolicy.isStale(now - maxAge - 1_000L, now))
    }

    @Test
    fun copyWording_containsRequiredCopyAndNoForbiddenClaims() {
        val allStrings = listOf(
            PrivacySafeShareCopy.TITLE,
            PrivacySafeShareCopy.DESCRIPTION,
            PrivacySafeShareCopy.ACTION_PREPARE_AND_SHARE,
            PrivacySafeShareCopy.ACTION_CANCEL,
            PrivacySafeShareCopy.ACTION_RETRY,
            PrivacySafeShareCopy.STATUS_PREPARING,
            PrivacySafeShareCopy.ERROR_UNAVAILABLE,
            PrivacySafeShareCopy.ERROR_PREPARATION_FAILED,
            PrivacySafeShareCopy.ERROR_NO_SHARE_APP
        )

        allStrings.forEach { text ->
            assertFalse(
                "Forbidden claim found in: $text",
                PrivacySafeSharePolicy.containsForbiddenClaims(text)
            )
        }

        assertTrue(PrivacySafeSharePolicy.containsForbiddenClaims("Share anonymous photo"))
        assertTrue(PrivacySafeSharePolicy.containsForbiddenClaims("Guaranteed private output"))
        assertTrue(PrivacySafeSharePolicy.containsForbiddenClaims("All metadata removed forever"))
        assertTrue(PrivacySafeSharePolicy.containsForbiddenClaims("Uses secure deletion"))
    }

    @Test
    fun videoRemuxCommand_usesStreamCopyAndMetadataStripFlags() {
        val cmd = PrivacySafeVideoCopier.buildRemuxCommand("/tmp/in.mp4", "/tmp/out.mp4").toList()
        assertTrue(cmd.contains("-c"))
        assertEquals("copy", cmd[cmd.indexOf("-c") + 1])
        assertTrue(cmd.contains("-map_metadata"))
        assertEquals("-1", cmd[cmd.indexOf("-map_metadata") + 1])
        assertTrue(cmd.contains("-map_chapters"))
        assertEquals("-1", cmd[cmd.indexOf("-map_chapters") + 1])
        assertTrue(cmd.contains("+faststart"))
    }
}

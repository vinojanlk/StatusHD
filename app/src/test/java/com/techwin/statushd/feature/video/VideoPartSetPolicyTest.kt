package com.techwin.statushd.feature.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPartSetPolicyTest {

    // 1. one-part result
    @Test
    fun test01_onePartResult() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput(
                    outputIdentifier = "content://media/external/video/media/101",
                    durationMs = 24_000L,
                    sizeBytes = 4_200_000L,
                    isAvailable = true
                )
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertEquals(1, partSet!!.totalParts)
        assertEquals(1, partSet.availableParts)
        assertEquals(0, partSet.unavailableParts)
        assertEquals("Full HD Detail", partSet.modeLabel)
        assertEquals(1, partSet.parts.size)
        assertEquals(1, partSet.parts.first().ordinal)
        assertEquals(1, partSet.parts.first().total)
        assertEquals(VideoPartAvailability.AVAILABLE, partSet.parts.first().availability)
    }

    // 2. multiple parts preserve authoritative order
    @Test
    fun test02_multiplePartsPreserveAuthoritativeOrder() {
        val authoritativeIds = listOf(
            "content://media/external/video/media/900",
            "content://media/external/video/media/12",
            "content://media/external/video/media/505",
            "content://media/external/video/media/3"
        )

        val partSet = VideoPartSetPolicy.build(
            outputs = authoritativeIds.map { VideoPartInput(it, durationMs = 30_000L, sizeBytes = 1_000_000L) },
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertEquals(authoritativeIds, partSet!!.parts.map { it.outputIdentifier })
    }

    // 3. ordinals are 1 through N
    @Test
    fun test03_ordinalsAreOneThroughN() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/10"),
                VideoPartInput("content://media/external/video/media/20"),
                VideoPartInput("content://media/external/video/media/30"),
                VideoPartInput("content://media/external/video/media/40")
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertEquals(listOf(1, 2, 3, 4), partSet!!.parts.map { it.ordinal })
        assertTrue(partSet.parts.all { it.total == 4 })
    }

    // 4. duplicate output identifier appears once
    @Test
    fun test04_duplicateOutputIdentifierAppearsOnce() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/10", durationMs = 30_000L),
                VideoPartInput("content://media/external/video/media/20", durationMs = 30_000L),
                VideoPartInput("content://media/external/video/media/10", durationMs = 15_000L),
                VideoPartInput("content://media/external/video/media/30", durationMs = 16_000L)
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertEquals(3, partSet!!.totalParts)
        assertEquals(
            listOf(
                "content://media/external/video/media/10",
                "content://media/external/video/media/20",
                "content://media/external/video/media/30"
            ),
            partSet.parts.map { it.outputIdentifier }
        )
        assertEquals(30_000L, partSet.parts[0].durationMs)
        assertEquals(listOf(1, 2, 3), partSet.parts.map { it.ordinal })
    }

    // 5. blank identifier excluded
    @Test
    fun test05_blankIdentifierExcluded() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput(""),
                VideoPartInput("content://media/external/video/media/11"),
                VideoPartInput("   "),
                VideoPartInput("content://media/external/video/media/22")
            ),
            modeLabel = "HD Longer"
        )

        assertNotNull(partSet)
        assertEquals(2, partSet!!.totalParts)
        assertEquals(listOf(1, 2), partSet.parts.map { it.ordinal })
        assertEquals(
            listOf(
                "content://media/external/video/media/11",
                "content://media/external/video/media/22"
            ),
            partSet.parts.map { it.outputIdentifier }
        )
    }

    // 6. non-content identifier excluded when required
    @Test
    fun test06_nonContentIdentifierExcludedWhenRequired() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("file:///storage/emulated/0/Movies/part1.mp4"),
                VideoPartInput("/storage/emulated/0/Movies/part2.mp4"),
                VideoPartInput("https://example.com/part3.mp4"),
                VideoPartInput("content://media/external/video/media/33")
            ),
            modeLabel = "Full HD Detail",
            requireContentScheme = true
        )

        assertNotNull(partSet)
        assertEquals(1, partSet!!.totalParts)
        assertEquals("content://media/external/video/media/33", partSet.parts.first().outputIdentifier)
    }

    // 7. unavailable part retained and marked unavailable
    @Test
    fun test07_unavailablePartRetainedAndMarkedUnavailable() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/1", durationMs = 30_000L, sizeBytes = 8_000_000L, isAvailable = true),
                VideoPartInput("content://media/external/video/media/2", durationMs = 30_000L, sizeBytes = 8_000_000L, isAvailable = false),
                VideoPartInput("content://media/external/video/media/3", durationMs = 16_000L, sizeBytes = 4_500_000L, isAvailable = true)
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertEquals(3, partSet!!.totalParts)
        assertEquals(VideoPartAvailability.AVAILABLE, partSet.parts[0].availability)
        assertEquals(VideoPartAvailability.UNAVAILABLE, partSet.parts[1].availability)
        assertEquals(VideoPartAvailability.AVAILABLE, partSet.parts[2].availability)
        assertEquals(2, partSet.parts[1].ordinal)
        assertEquals(3, partSet.parts[1].total)
        assertNull(partSet.parts[1].durationMs)
        assertNull(partSet.parts[1].sizeBytes)
    }

    // 8. available count
    @Test
    fun test08_availableCount() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/1", isAvailable = true),
                VideoPartInput("content://media/external/video/media/2", isAvailable = false),
                VideoPartInput("content://media/external/video/media/3", isAvailable = true),
                VideoPartInput("content://media/external/video/media/4", isAvailable = true)
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertEquals(3, partSet!!.availableParts)
    }

    // 9. unavailable count
    @Test
    fun test09_unavailableCount() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/1", isAvailable = true),
                VideoPartInput("content://media/external/video/media/2", isAvailable = false),
                VideoPartInput("content://media/external/video/media/3", isAvailable = false)
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertEquals(2, partSet!!.unavailableParts)
    }

    // 10. all-known duration total
    @Test
    fun test10_allKnownDurationTotal() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/1", durationMs = 30_000L),
                VideoPartInput("content://media/external/video/media/2", durationMs = 30_000L),
                VideoPartInput("content://media/external/video/media/3", durationMs = 16_000L)
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertEquals(76_000L, partSet!!.totalDurationMs)
    }

    // 11. missing duration makes aggregate null
    @Test
    fun test11_missingDurationMakesAggregateNull() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/1", durationMs = 30_000L),
                VideoPartInput("content://media/external/video/media/2", durationMs = null),
                VideoPartInput("content://media/external/video/media/3", durationMs = 16_000L)
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertNull(partSet!!.totalDurationMs)
    }

    // 12. overflow-safe duration aggregation
    @Test
    fun test12_overflowSafeDurationAggregation() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/1", durationMs = Long.MAX_VALUE - 500L),
                VideoPartInput("content://media/external/video/media/2", durationMs = 1_000L)
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertNull(partSet!!.totalDurationMs)
    }

    // 13. all-known byte total
    @Test
    fun test13_allKnownByteTotal() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/1", sizeBytes = 8_400_000L),
                VideoPartInput("content://media/external/video/media/2", sizeBytes = 8_100_000L),
                VideoPartInput("content://media/external/video/media/3", sizeBytes = 4_500_000L)
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertEquals(21_000_000L, partSet!!.totalBytes)
    }

    // 14. missing size makes aggregate null
    @Test
    fun test14_missingSizeMakesAggregateNull() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/1", sizeBytes = 8_400_000L),
                VideoPartInput("content://media/external/video/media/2", sizeBytes = 0L),
                VideoPartInput("content://media/external/video/media/3", sizeBytes = 4_500_000L)
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertNull(partSet!!.totalBytes)
    }

    // 15. overflow-safe byte aggregation
    @Test
    fun test15_overflowSafeByteAggregation() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/1", sizeBytes = Long.MAX_VALUE - 10L),
                VideoPartInput("content://media/external/video/media/2", sizeBytes = 100L)
            ),
            modeLabel = "Full HD Detail"
        )

        assertNotNull(partSet)
        assertNull(partSet!!.totalBytes)
    }

    // 16. source identifier never included
    @Test
    fun test16_sourceIdentifierNeverIncluded() {
        val source = "content://media/external/video/media/source_999"
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput(source, durationMs = 60_000L),
                VideoPartInput("content://media/external/video/media/part_1", durationMs = 30_000L),
                VideoPartInput("content://media/external/video/media/part_2", durationMs = 30_000L)
            ),
            modeLabel = "Full HD Detail",
            sourceIdentifier = source
        )

        assertNotNull(partSet)
        assertEquals(2, partSet!!.totalParts)
        assertFalse(partSet.parts.any { it.outputIdentifier == source })
        assertEquals(
            listOf(
                "content://media/external/video/media/part_1",
                "content://media/external/video/media/part_2"
            ),
            partSet.parts.map { it.outputIdentifier }
        )
    }

    // 17. empty successful result rejected
    @Test
    fun test17_emptySuccessfulResultRejected() {
        assertNull(VideoPartSetPolicy.build(emptyList(), modeLabel = "Full HD Detail"))
        assertNull(VideoPartSetPolicy.build(listOf(VideoPartInput(""), VideoPartInput("   ")), modeLabel = "Full HD Detail"))
        assertNull(
            VideoPartSetPolicy.build(
                listOf(VideoPartInput("file:///tmp/out.mp4")),
                modeLabel = "Full HD Detail",
                requireContentScheme = true
            )
        )
        assertNull(
            VideoPartSetPolicy.build(
                listOf(VideoPartInput("content://media/external/video/media/src")),
                modeLabel = "Full HD Detail",
                sourceIdentifier = "content://media/external/video/media/src"
            )
        )
    }

    // 18. immutable returned list
    @Test
    fun test18_immutableReturnedList() {
        val mutableSource = mutableListOf(
            VideoPartInput("content://media/external/video/media/1"),
            VideoPartInput("content://media/external/video/media/2")
        )
        val partSet = VideoPartSetPolicy.build(mutableSource, modeLabel = "Full HD Detail")!!

        mutableSource.clear()
        assertEquals(2, partSet.parts.size)

        @Suppress("UNCHECKED_CAST")
        val asMutable = partSet.parts as MutableList<VideoPartItem>
        assertThrows(UnsupportedOperationException::class.java) {
            asMutable.add(partSet.parts.first())
        }

        val shareIds = VideoPartSetPolicy.shareableOutputIdentifiers(partSet)
        @Suppress("UNCHECKED_CAST")
        val shareAsMutable = shareIds as MutableList<String>
        assertThrows(UnsupportedOperationException::class.java) {
            shareAsMutable.add("content://media/external/video/media/99")
        }
    }

    // 19. duration format under one minute
    @Test
    fun test19_durationFormatUnderOneMinute() {
        assertEquals("00:16", VideoDurationFormatter.format(16_000L))
        assertEquals("00:16", VideoDurationFormatter.format(16_999L))
        assertEquals("00:30", VideoDurationFormatter.format(30_000L))
        assertEquals("00:59", VideoDurationFormatter.format(59_000L))
    }

    // 20. duration format over one minute
    @Test
    fun test20_durationFormatOverOneMinute() {
        assertEquals("01:00", VideoDurationFormatter.format(60_000L))
        assertEquals("01:01", VideoDurationFormatter.format(61_000L))
        assertEquals("59:59", VideoDurationFormatter.format(3_599_000L))
    }

    // 21. duration format over one hour
    @Test
    fun test21_durationFormatOverOneHour() {
        assertEquals("1:00:00", VideoDurationFormatter.format(3_600_000L))
        assertEquals("1:01:01", VideoDurationFormatter.format(3_661_000L))
        assertEquals("10:05:09", VideoDurationFormatter.format(36_309_000L))
    }

    // 22. null duration
    @Test
    fun test22_nullAndNonPositiveDuration() {
        assertNull(VideoDurationFormatter.format(null))
        assertNull(VideoDurationFormatter.format(0L))
        assertNull(VideoDurationFormatter.format(-5_000L))
        assertNull(VideoDurationFormatter.format(500L))
    }

    // 23. ordered shareable URI list
    @Test
    fun test23_orderedShareableUriList() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/90"),
                VideoPartInput("content://media/external/video/media/10"),
                VideoPartInput("content://media/external/video/media/50")
            ),
            modeLabel = "Full HD Detail"
        )!!

        assertEquals(
            listOf(
                "content://media/external/video/media/90",
                "content://media/external/video/media/10",
                "content://media/external/video/media/50"
            ),
            VideoPartSetPolicy.shareableOutputIdentifiers(partSet)
        )
    }

    // 24. unavailable outputs excluded from share list
    @Test
    fun test24_unavailableOutputsExcludedFromShareList() {
        val initial = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/1", isAvailable = true),
                VideoPartInput("content://media/external/video/media/2", isAvailable = false),
                VideoPartInput("content://media/external/video/media/3", isAvailable = true),
                VideoPartInput("content://media/external/video/media/4", isAvailable = true)
            ),
            modeLabel = "Full HD Detail"
        )!!

        assertEquals(
            listOf(
                "content://media/external/video/media/1",
                "content://media/external/video/media/3",
                "content://media/external/video/media/4"
            ),
            VideoPartSetPolicy.shareableOutputIdentifiers(initial)
        )

        val updated = VideoPartSetPolicy.markUnavailable(
            initial,
            setOf("content://media/external/video/media/3")
        )
        assertEquals(2, updated.availableParts)
        assertEquals(2, updated.unavailableParts)
        assertEquals(
            listOf(
                "content://media/external/video/media/1",
                "content://media/external/video/media/4"
            ),
            VideoPartSetPolicy.shareableOutputIdentifiers(updated)
        )
    }

    // 25. one available part hides aggregate Share
    @Test
    fun test25_oneAvailablePartHidesAggregateShare() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(VideoPartInput("content://media/external/video/media/101")),
            modeLabel = "Full HD Detail"
        )!!

        val policy = VideoPartSetPolicy.uiActionPolicy(partSet)
        assertFalse(policy.showAggregateShare)
        assertEquals(0, policy.aggregateSharePartCount)
    }

    // 26. two available parts show Share all 2 parts
    @Test
    fun test26_twoAvailablePartsShowShareAll2Parts() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/101"),
                VideoPartInput("content://media/external/video/media/102")
            ),
            modeLabel = "Full HD Detail"
        )!!

        val policy = VideoPartSetPolicy.uiActionPolicy(partSet)
        assertTrue(policy.showAggregateShare)
        assertEquals(2, policy.aggregateSharePartCount)
    }

    // 27. three available parts show Share all 3 parts
    @Test
    fun test27_threeAvailablePartsShowShareAll3Parts() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/101"),
                VideoPartInput("content://media/external/video/media/102"),
                VideoPartInput("content://media/external/video/media/103")
            ),
            modeLabel = "Full HD Detail"
        )!!

        val policy = VideoPartSetPolicy.uiActionPolicy(partSet)
        assertTrue(policy.showAggregateShare)
        assertEquals(3, policy.aggregateSharePartCount)
    }

    // 28. multiple original parts but one available part hides aggregate Share
    @Test
    fun test28_multipleOriginalPartsWithOneAvailableHidesAggregateShare() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/101", isAvailable = true),
                VideoPartInput("content://media/external/video/media/102", isAvailable = false),
                VideoPartInput("content://media/external/video/media/103", isAvailable = false)
            ),
            modeLabel = "Full HD Detail"
        )!!

        val policy = VideoPartSetPolicy.uiActionPolicy(partSet)
        assertEquals(3, partSet.totalParts)
        assertEquals(1, partSet.availableParts)
        assertFalse(policy.showAggregateShare)
        assertEquals(0, policy.aggregateSharePartCount)
    }

    // 29. zero available parts hides aggregate Share
    @Test
    fun test29_zeroAvailablePartsHidesAggregateShare() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(
                VideoPartInput("content://media/external/video/media/101", isAvailable = false),
                VideoPartInput("content://media/external/video/media/102", isAvailable = false)
            ),
            modeLabel = "Full HD Detail"
        )!!

        val policy = VideoPartSetPolicy.uiActionPolicy(partSet)
        assertEquals(0, partSet.availableParts)
        assertFalse(policy.showAggregateShare)
        assertEquals(0, policy.aggregateSharePartCount)
    }

    // 30. row-level Share remains for one part
    @Test
    fun test30_rowLevelShareRemainsForOnePart() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(VideoPartInput("content://media/external/video/media/101", isAvailable = true)),
            modeLabel = "Full HD Detail"
        )!!

        val rowPolicy = VideoPartSetPolicy.rowActionPolicy(partSet.parts.single())
        assertTrue(rowPolicy.showOpen)
        assertTrue(rowPolicy.showShare)
    }

    // 31. Privacy-Safe Share remains for one part
    @Test
    fun test31_privacySafeShareRemainsForOnePart() {
        val partSet = VideoPartSetPolicy.build(
            outputs = listOf(VideoPartInput("content://media/external/video/media/101", isAvailable = true)),
            modeLabel = "Full HD Detail"
        )!!

        val rowPolicy = VideoPartSetPolicy.rowActionPolicy(partSet.parts.single())
        assertTrue(rowPolicy.showPrivacySafeShare)
    }

    // 32. part ordering unchanged across policy evaluation
    @Test
    fun test32_partOrderingUnchangedAcrossActionPolicyEvaluation() {
        val authoritativeIds = listOf(
            "content://media/external/video/media/901",
            "content://media/external/video/media/102",
            "content://media/external/video/media/503"
        )
        val partSet = VideoPartSetPolicy.build(
            outputs = authoritativeIds.map { VideoPartInput(it, isAvailable = true) },
            modeLabel = "Full HD Detail"
        )!!

        val policy = VideoPartSetPolicy.uiActionPolicy(partSet)
        assertTrue(policy.showAggregateShare)
        assertEquals(3, policy.aggregateSharePartCount)
        assertEquals(authoritativeIds, partSet.parts.map { it.outputIdentifier })
        assertEquals(authoritativeIds, VideoPartSetPolicy.shareableOutputIdentifiers(partSet))
        assertEquals(listOf(1, 2, 3), partSet.parts.map { it.ordinal })
    }
}

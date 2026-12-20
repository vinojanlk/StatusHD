package com.techwin.statushd.feature.sequence

import com.techwin.statushd.feature.recent.RecentCreation
import com.techwin.statushd.feature.recent.RecentCreationAvailability
import com.techwin.statushd.feature.recent.RecentCreationMediaType
import com.techwin.statushd.feature.recent.RecentCreationOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Direct state-machine coverage for the Sequence Deck. Each test targets the audit
 * requirement it names. The deck is always fed real [RecentCreation] inputs (which carry
 * an outputUri) and the assertions confirm the deck keeps only stable ids.
 */
class SequenceDeckViewModelTest {

    private lateinit var viewModel: SequenceDeckViewModel

    @Before
    fun setup() {
        viewModel = SequenceDeckViewModel()
    }

    private fun creation(
        id: String,
        mediaType: RecentCreationMediaType = RecentCreationMediaType.PHOTO,
        durationMs: Long? = null,
        availability: RecentCreationAvailability = RecentCreationAvailability.AVAILABLE
    ) = RecentCreation(
        id = id,
        outputUri = "content://media/external/file/$id",
        mediaType = mediaType,
        origin = RecentCreationOrigin.SINGLE_PHOTO,
        outputMode = "test",
        mimeType = if (mediaType == RecentCreationMediaType.PHOTO) "image/jpeg" else "video/mp4",
        displayName = "File_$id",
        sizeBytes = 1000L,
        width = 1920,
        height = 1080,
        durationMs = durationMs,
        videoPartIndex = null,
        videoPartCount = null,
        createdAtEpochMs = 12345L,
        availability = availability
    )

    private fun ids() = viewModel.uiState.value.items.map { it.id }

    // 1. initial Board state
    @Test
    fun `initial state is empty board`() {
        val state = viewModel.uiState.value
        assertEquals(SequenceDeckMode.BOARD, state.mode)
        assertTrue(state.items.isEmpty())
        assertEquals(-1, state.previewIndex)
        assertFalse(state.noAvailableNotice)
    }

    // 2. selected visible order
    @Test
    fun `initialize preserves selected visible order`() {
        viewModel.initialize(listOf(creation("A"), creation("B"), creation("C")))
        assertEquals(listOf("A", "B", "C"), ids())
    }

    // 3. maximum 20
    @Test
    fun `initialize caps the deck at twenty items`() {
        viewModel.initialize(List(40) { creation("id_$it") })
        assertEquals(20, viewModel.uiState.value.items.size)
    }

    // 4. 21st excluded
    @Test
    fun `the twenty-first item is excluded`() {
        val items = List(21) { creation("id_$it") }
        viewModel.initialize(items)
        assertEquals(20, viewModel.uiState.value.items.size)
        assertFalse(ids().contains("id_20"))
    }

    // 5. duplicate creation ID excluded
    @Test
    fun `duplicate creation id is excluded`() {
        viewModel.initialize(listOf(creation("A"), creation("A"), creation("B")))
        assertEquals(listOf("A", "B"), ids())
    }

    // 6. state item contains no URI field
    @Test
    fun `deck item has no uri path or authority field`() {
        viewModel.initialize(listOf(creation("A")))
        val fieldNames = com.techwin.statushd.feature.sequence.SequenceMediaItem::class.java.declaredFields
            .filterNot { it.isSynthetic || java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { it.name }
        assertTrue(
            "Deck item must expose stable id, media type, duration, availability and ordinal",
            fieldNames.containsAll(
                listOf("id", "mediaType", "durationMs", "availability", "ordinal")
            )
        )
        fieldNames.forEach { name ->
            val lower = name.lowercase()
            assertFalse("Deck item must not expose $name", lower.contains("uri"))
            assertFalse("Deck item must not expose $name", lower.contains("path"))
            assertFalse("Deck item must not expose $name", lower.contains("authority"))
            assertFalse("Deck item must not expose $name", lower.contains("filename"))
        }
    }

    // 7. move earlier
    @Test
    fun `move earlier reorders an item up`() {
        viewModel.initialize(listOf(creation("A"), creation("B"), creation("C")))
        viewModel.moveEarlier("B")
        assertEquals(listOf("B", "A", "C"), ids())
    }

    // 8. move later
    @Test
    fun `move later reorders an item down`() {
        viewModel.initialize(listOf(creation("A"), creation("B"), creation("C")))
        viewModel.moveLater("B")
        assertEquals(listOf("A", "C", "B"), ids())
    }

    // 9. move to beginning
    @Test
    fun `move to beginning sends an item to the top`() {
        viewModel.initialize(listOf(creation("A"), creation("B"), creation("C")))
        viewModel.moveToBeginning("C")
        assertEquals(listOf("C", "A", "B"), ids())
    }

    // 10. move to end
    @Test
    fun `move to end sends an item to the bottom`() {
        viewModel.initialize(listOf(creation("A"), creation("B"), creation("C")))
        viewModel.moveToEnd("A")
        assertEquals(listOf("B", "C", "A"), ids())
    }

    // 11. first boundary no-op
    @Test
    fun `moving the first item earlier is a no-op`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.moveEarlier("A")
        viewModel.moveToBeginning("A")
        assertEquals(listOf("A", "B"), ids())
    }

    // 12. last boundary no-op
    @Test
    fun `moving the last item later is a no-op`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.moveLater("B")
        viewModel.moveToEnd("B")
        assertEquals(listOf("A", "B"), ids())
    }

    // 13. invalid ID no-op
    @Test
    fun `unknown id is a no-op for every move`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.moveEarlier("NOPE")
        viewModel.moveLater("NOPE")
        viewModel.moveToBeginning("NOPE")
        viewModel.moveToEnd("NOPE")
        viewModel.remove("NOPE")
        assertEquals(listOf("A", "B"), ids())
    }

    // 14. remove affects Deck only
    @Test
    fun `remove only touches the deck and not the source list`() {
        val source = listOf(creation("A"), creation("B"), creation("C"))
        viewModel.initialize(source)
        viewModel.remove("B")
        assertEquals(listOf("A", "C"), ids())
        // The caller-owned Recent Creations list is untouched.
        assertEquals(3, source.size)
        assertEquals(listOf("A", "B", "C"), source.map { it.id })
    }

    // 15. photo duration 3 seconds
    @Test
    fun `two photos at three seconds total six seconds`() {
        viewModel.initialize(listOf(creation("P1"), creation("P2")))
        viewModel.setPhotoDuration(3)
        assertEquals(6000L, viewModel.uiState.value.totalDurationMs)
    }

    // 16. photo duration 5 seconds
    @Test
    fun `two photos at five seconds total ten seconds`() {
        viewModel.initialize(listOf(creation("P1"), creation("P2")))
        viewModel.setPhotoDuration(5)
        assertEquals(10_000L, viewModel.uiState.value.totalDurationMs)
    }

    // 17. photo duration 7 seconds
    @Test
    fun `two photos at seven seconds total fourteen seconds`() {
        viewModel.initialize(listOf(creation("P1"), creation("P2")))
        viewModel.setPhotoDuration(7)
        assertEquals(14_000L, viewModel.uiState.value.totalDurationMs)
    }

    // 18. known duration total
    @Test
    fun `known video duration is added to the photo total`() {
        viewModel.initialize(
            listOf(
                creation("P1"),
                creation("V1", RecentCreationMediaType.VIDEO, durationMs = 2000L)
            )
        )
        viewModel.setPhotoDuration(3)
        assertTrue(viewModel.uiState.value.isAllAuthoritative)
        assertEquals(5000L, viewModel.uiState.value.totalDurationMs)
    }

    // 19. unknown duration total
    @Test
    fun `unknown video duration counts as zero and is not authoritative`() {
        viewModel.initialize(
            listOf(
                creation("P1"),
                creation("V1", RecentCreationMediaType.VIDEO, durationMs = null)
            )
        )
        assertFalse(viewModel.uiState.value.isAllAuthoritative)
        assertEquals(3000L, viewModel.uiState.value.totalDurationMs)
    }

    // 20. overflow-safe total
    @Test
    fun `total duration saturates instead of overflowing`() {
        val big = Long.MAX_VALUE / 2 + 100
        viewModel.initialize(
            listOf(
                creation("V1", RecentCreationMediaType.VIDEO, durationMs = big),
                creation("V2", RecentCreationMediaType.VIDEO, durationMs = big)
            )
        )
        assertEquals(Long.MAX_VALUE, viewModel.uiState.value.totalDurationMs)
    }

    // 21. Preview starts at first available
    @Test
    fun `preview starts at the first available item`() {
        viewModel.initialize(
            listOf(
                creation("A", availability = RecentCreationAvailability.MISSING),
                creation("B"),
                creation("C")
            )
        )
        viewModel.startPreview()
        assertEquals(SequenceDeckMode.PREVIEW, viewModel.uiState.value.mode)
        assertEquals(1, viewModel.uiState.value.previewIndex)
        assertEquals("B", viewModel.uiState.value.currentPreviewItem?.id)
    }

    // 22. Preview next available
    @Test
    fun `preview next skips an unavailable item`() {
        viewModel.initialize(
            listOf(
                creation("A"),
                creation("B", availability = RecentCreationAvailability.MISSING),
                creation("C")
            )
        )
        viewModel.startPreview()
        viewModel.previewNext()
        assertEquals("C", viewModel.uiState.value.currentPreviewItem?.id)
    }

    // 23. Preview previous available
    @Test
    fun `preview previous skips an unavailable item`() {
        viewModel.initialize(
            listOf(
                creation("A"),
                creation("B", availability = RecentCreationAvailability.MISSING),
                creation("C")
            )
        )
        viewModel.startPreview()
        viewModel.previewNext()
        viewModel.previewPrevious()
        assertEquals("A", viewModel.uiState.value.currentPreviewItem?.id)
    }

    // 24. Preview cannot exceed lastIndex
    @Test
    fun `preview next never produces an index past the last item`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.startPreview()
        viewModel.previewNext()
        viewModel.previewNext()
        viewModel.previewNext()
        assertEquals(1, viewModel.uiState.value.previewIndex)
        assertNotEquals(viewModel.uiState.value.items.size, viewModel.uiState.value.previewIndex)
    }

    // 25. Preview cannot go below zero
    @Test
    fun `preview previous never goes below zero`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.startPreview()
        viewModel.previewPrevious()
        viewModel.previewPrevious()
        assertEquals(0, viewModel.uiState.value.previewIndex)
    }

    // Boundary: zero items
    @Test
    fun `preview with zero items shows a notice and does not start`() {
        viewModel.startPreview()
        assertEquals(SequenceDeckMode.BOARD, viewModel.uiState.value.mode)
        assertTrue(viewModel.uiState.value.noAvailableNotice)
    }

    // Boundary: one item
    @Test
    fun `preview with a single item stays on it`() {
        viewModel.initialize(listOf(creation("A")))
        viewModel.startPreview()
        assertEquals(0, viewModel.uiState.value.previewIndex)
        viewModel.previewNext()
        viewModel.previewPrevious()
        assertEquals(0, viewModel.uiState.value.previewIndex)
    }

    // Boundary: unavailable first item
    @Test
    fun `preview skips an unavailable first item`() {
        viewModel.initialize(
            listOf(
                creation("A", availability = RecentCreationAvailability.MISSING),
                creation("B")
            )
        )
        viewModel.startPreview()
        assertEquals("B", viewModel.uiState.value.currentPreviewItem?.id)
    }

    // Boundary: unavailable middle item stays on board with original ordinal
    @Test
    fun `unavailable middle item keeps its ordinal on the board`() {
        viewModel.initialize(
            listOf(
                creation("A"),
                creation("B", availability = RecentCreationAvailability.MISSING),
                creation("C")
            )
        )
        val middle = viewModel.uiState.value.items.first { it.id == "B" }
        assertEquals(SequenceAvailability.UNAVAILABLE, middle.availability)
        assertEquals(1, middle.ordinal)
        assertEquals(3, viewModel.uiState.value.items.size)
    }

    // 26. all-unavailable Preview rejection
    @Test
    fun `preview is rejected when every item is unavailable`() {
        viewModel.initialize(
            listOf(
                creation("A", availability = RecentCreationAvailability.MISSING),
                creation("B", availability = RecentCreationAvailability.MISSING)
            )
        )
        viewModel.startPreview()
        assertEquals(SequenceDeckMode.BOARD, viewModel.uiState.value.mode)
        assertTrue(viewModel.uiState.value.noAvailableNotice)
    }

    // 27. current item becomes unavailable
    @Test
    fun `current item becoming unavailable shows unavailable and can seek onward`() {
        viewModel.initialize(
            listOf(creation("A"), creation("B"), creation("C"))
        )
        viewModel.startPreview()
        viewModel.previewNext()
        assertEquals("B", viewModel.uiState.value.currentPreviewItem?.id)

        viewModel.reconcileAvailability(
            listOf(
                creation("A"),
                creation("B", availability = RecentCreationAvailability.MISSING),
                creation("C")
            )
        )
        assertEquals(
            SequenceAvailability.UNAVAILABLE,
            viewModel.uiState.value.currentPreviewItem?.availability
        )
        viewModel.previewNext()
        assertEquals("C", viewModel.uiState.value.currentPreviewItem?.id)
    }

    // 28. Back exits Preview
    @Test
    fun `back exits preview to the board`() {
        viewModel.initialize(listOf(creation("A")))
        viewModel.startPreview()
        val handled = viewModel.handleBackPress()
        assertTrue(handled)
        assertEquals(SequenceDeckMode.BOARD, viewModel.uiState.value.mode)
        assertEquals(-1, viewModel.uiState.value.previewIndex)
    }

    // 29. Guided Share starts at first available
    @Test
    fun `guided share starts at the first available item`() {
        viewModel.initialize(
            listOf(
                creation("A", availability = RecentCreationAvailability.MISSING),
                creation("B"),
                creation("C")
            )
        )
        viewModel.startGuidedShare()
        assertEquals(SequenceDeckMode.GUIDED_SHARE, viewModel.uiState.value.mode)
        assertEquals(1, viewModel.uiState.value.guidedShareIndex)
        assertEquals("B", viewModel.uiState.value.currentGuidedShareItem?.id)
    }

    // 30. chooser launch does not complete
    @Test
    fun `launching the chooser does not mark the item complete`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.startGuidedShare()
        viewModel.markChooserActive(true)
        assertTrue(viewModel.uiState.value.chooserActive)
        assertTrue(viewModel.uiState.value.completedIds.isEmpty())
        assertEquals(0, viewModel.uiState.value.guidedShareIndex)
        assertFalse(viewModel.uiState.value.isGuidedShareComplete)
    }

    // 31. Done continue
    @Test
    fun `done continue marks complete and advances`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.startGuidedShare()
        viewModel.markChooserActive(true)
        viewModel.markCurrentCompleteAndContinue()
        assertTrue("A" in viewModel.uiState.value.completedIds)
        assertEquals(1, viewModel.uiState.value.guidedShareIndex)
        assertFalse(viewModel.uiState.value.chooserActive)
    }

    // 32. Share again
    @Test
    fun `share again stays on the current item`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.startGuidedShare()
        viewModel.markChooserActive(true)
        viewModel.shareCurrentAgain()
        assertFalse(viewModel.uiState.value.chooserActive)
        assertEquals(0, viewModel.uiState.value.guidedShareIndex)
        assertTrue(viewModel.uiState.value.completedIds.isEmpty())
    }

    // 33. Skip
    @Test
    fun `skip marks skipped and advances`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.startGuidedShare()
        viewModel.skipCurrentItem()
        assertTrue("A" in viewModel.uiState.value.skippedIds)
        assertEquals(1, viewModel.uiState.value.guidedShareIndex)
    }

    // 34. unavailable current item
    @Test
    fun `unavailable current item is recorded and skipped forward`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.startGuidedShare()
        viewModel.markCurrentUnavailable()
        assertTrue("A" in viewModel.uiState.value.unavailableIds)
        assertEquals(1, viewModel.uiState.value.guidedShareIndex)
    }

    // 35. completion counts
    @Test
    fun `completion tracks shared skipped and unavailable counts`() {
        viewModel.initialize(listOf(creation("A"), creation("B"), creation("C")))
        viewModel.startGuidedShare()

        viewModel.markChooserActive(true)
        viewModel.markCurrentCompleteAndContinue() // A shared
        viewModel.skipCurrentItem() // B skipped
        viewModel.markCurrentUnavailable() // C unavailable

        val state = viewModel.uiState.value
        assertTrue(state.isGuidedShareComplete)
        assertEquals(1, state.completedIds.size)
        assertEquals(1, state.skippedIds.size)
        assertEquals(1, state.unavailableIds.size)
    }

    // 36. exit preserves Deck
    @Test
    fun `exiting guided share keeps the board order and items`() {
        viewModel.initialize(listOf(creation("A"), creation("B"), creation("C")))
        viewModel.startGuidedShare()
        viewModel.skipCurrentItem()
        viewModel.exitGuidedShare()
        assertEquals(SequenceDeckMode.BOARD, viewModel.uiState.value.mode)
        assertEquals(listOf("A", "B", "C"), ids())
        assertEquals(-1, viewModel.uiState.value.guidedShareIndex)
    }

    // 37. configuration-friendly stable-ID state
    @Test
    fun `state is stable id based and retains order across reads`() {
        viewModel.initialize(listOf(creation("A"), creation("B"), creation("C")))
        viewModel.moveEarlier("C")
        viewModel.setPhotoDuration(5)

        // A configuration change keeps the same ViewModel instance: state is intact.
        val firstRead = ids()
        val secondRead = ids()
        assertEquals(firstRead, secondRead)
        assertEquals(listOf("A", "C", "B"), firstRead)
        assertEquals(5, viewModel.uiState.value.photoDurationSeconds)
        // Items are identified purely by stable creation ids.
        assertTrue(viewModel.uiState.value.items.all { it.id.isNotBlank() })
    }

    // 38. process-death reset contract
    @Test
    fun `a fresh view model starts empty after process death`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        assertEquals(2, viewModel.uiState.value.items.size)

        val recreated = SequenceDeckViewModel()
        assertEquals(SequenceDeckMode.BOARD, recreated.uiState.value.mode)
        assertTrue(recreated.uiState.value.items.isEmpty())
        assertNull(recreated.uiState.value.currentPreviewItem)
    }

    // 39. Text Card addition and 10-card limit
    @Test
    fun `saveTextCard adds cards up to 10 limit`() {
        repeat(10) { i ->
            val added = viewModel.saveTextCard(null, "Card $i", TextCardStyle.SIGNAL)
            assertTrue("Card $i should be added", added)
        }
        assertEquals(10, viewModel.uiState.value.textCardCount)
        assertEquals(10, viewModel.uiState.value.items.size)

        // 11th text card is rejected by limit
        val added11th = viewModel.saveTextCard(null, "Card 11", TextCardStyle.SIGNAL)
        assertFalse("11th card should be rejected", added11th)
        assertEquals(10, viewModel.uiState.value.textCardCount)
    }

    // 40. Text Card 20-total item limit
    @Test
    fun `saveTextCard rejects when deck total is 20 items`() {
        viewModel.initialize(List(20) { creation("M_$it") })
        assertEquals(20, viewModel.uiState.value.items.size)

        val added = viewModel.saveTextCard(null, "Over Capacity", TextCardStyle.SIGNAL)
        assertFalse("Should not add card when deck is full at 20 items", added)
        assertEquals(20, viewModel.uiState.value.items.size)
    }

    // 41. Edit Text Card
    @Test
    fun `saveTextCard updates title for existing card`() {
        viewModel.saveTextCard(null, "Original Title", TextCardStyle.SIGNAL)
        val card = viewModel.uiState.value.items.first() as SequenceTextCardItem
        assertEquals("Original Title", card.title)

        val edited = viewModel.saveTextCard(card.id, "Updated Title", TextCardStyle.SIGNAL)
        assertTrue(edited)
        val updatedCard = viewModel.uiState.value.items.first() as SequenceTextCardItem
        assertEquals(card.id, updatedCard.id)
        assertEquals("Updated Title", updatedCard.title)
    }

    // 42. Mixed reordering with Text Cards
    @Test
    fun `mixed reordering correctly repositions text cards and media items`() {
        viewModel.initialize(listOf(creation("Media1")))
        viewModel.saveTextCard(null, "Text Card 1", TextCardStyle.SIGNAL)
        val cardId = viewModel.uiState.value.items[1].id

        viewModel.moveEarlier(cardId)
        assertEquals(listOf(cardId, "Media1"), ids())

        viewModel.moveLater(cardId)
        assertEquals(listOf("Media1", cardId), ids())
    }

    // 43. Duration aggregation with Text Cards (5000ms per text card)
    @Test
    fun `total duration adds 5000ms for each text card`() {
        viewModel.initialize(listOf(creation("Photo1"))) // 3000ms default
        viewModel.saveTextCard(null, "Card 1", TextCardStyle.SIGNAL) // 5000ms
        assertEquals(8000L, viewModel.uiState.value.totalDurationMs)
    }

    // 44. Style switch preserves ID, ordinal, title, and URI-free contract
    @Test
    fun `style switch preserves card ID, ordinal, title, and remains URI-free`() {
        viewModel.saveTextCard(null, "Mixed Casing Title", TextCardStyle.SIGNAL)
        val initialCard = viewModel.uiState.value.items.first() as SequenceTextCardItem
        val initialId = initialCard.id
        val initialOrdinal = initialCard.ordinal

        // Switch to JOURNAL
        viewModel.saveTextCard(initialId, "Mixed Casing Title", TextCardStyle.JOURNAL)
        val journalCard = viewModel.uiState.value.items.first() as SequenceTextCardItem
        assertEquals(initialId, journalCard.id)
        assertEquals(initialOrdinal, journalCard.ordinal)
        assertEquals("Mixed Casing Title", journalCard.title)
        assertEquals(TextCardStyle.JOURNAL, journalCard.style)

        // Switch to TERMINAL
        viewModel.saveTextCard(initialId, "Mixed Casing Title", TextCardStyle.TERMINAL)
        val terminalCard = viewModel.uiState.value.items.first() as SequenceTextCardItem
        assertEquals(initialId, terminalCard.id)
        assertEquals(initialOrdinal, terminalCard.ordinal)
        assertEquals("Mixed Casing Title", terminalCard.title)
        assertEquals(TextCardStyle.TERMINAL, terminalCard.style)

        // Verify state object remains URI-free
        assertFalse(terminalCard.toString().contains("content://"))
        assertFalse(terminalCard.toString().contains("/storage/"))
    }

    // 45. Per-item caption update
    @Test
    fun `updateItemCaption updates caption for target item`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.updateItemCaption("A", "First story caption")
        assertEquals("First story caption", viewModel.uiState.value.captions["A"])
        assertNull(viewModel.uiState.value.captions["B"])
    }

    // 46. Reset guided share progress
    @Test
    fun `resetGuidedShareProgress resets completed and skipped ids`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.startGuidedShare()
        viewModel.markCurrentCompleteAndContinue()
        assertTrue(viewModel.uiState.value.completedIds.contains("A"))

        viewModel.resetGuidedShareProgress()
        assertTrue(viewModel.uiState.value.completedIds.isEmpty())
        assertTrue(viewModel.uiState.value.skippedIds.isEmpty())
        assertEquals(0, viewModel.uiState.value.guidedShareIndex)
    }

    // 47. Add imported media items
    @Test
    fun `addMediaItems appends new media items to deck`() {
        viewModel.initialize(listOf(creation("A")))
        val newItem = SequenceMediaItem(
            id = "imported_1",
            ordinal = 1,
            mediaType = SequenceMediaType.PHOTO,
            durationMs = null,
            availability = SequenceAvailability.AVAILABLE
        )
        viewModel.addMediaItems(listOf(newItem))
        assertEquals(listOf("A", "imported_1"), ids())
    }

    // 48. Sequence deck state persistence codec
    @Test
    fun `SequenceDeckCodec encodes and decodes persisted state correctly`() {
        viewModel.initialize(listOf(creation("A"), creation("B")))
        viewModel.updateItemCaption("A", "Caption A")

        val state = viewModel.uiState.value
        val persistedState = SequenceDeckPersistedState(
            items = state.items,
            captions = state.captions,
            photoDurationSeconds = state.photoDurationSeconds,
            mode = state.mode,
            guidedShareIndex = state.guidedShareIndex,
            completedIds = state.completedIds,
            skippedIds = state.skippedIds,
            unavailableIds = state.unavailableIds
        )

        val encoded = SequenceDeckCodec.encode(persistedState)
        assertTrue(encoded.isNotBlank())

        val decoded = SequenceDeckCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(2, decoded!!.items.size)
        assertEquals("Caption A", decoded.captions["A"])
    }
}

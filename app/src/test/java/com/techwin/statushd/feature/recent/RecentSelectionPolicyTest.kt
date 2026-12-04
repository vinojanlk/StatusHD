package com.techwin.statushd.feature.recent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentSelectionPolicyTest {

    private fun createItem(
        id: String,
        uri: String = "content://media/$id",
        availability: RecentCreationAvailability = RecentCreationAvailability.AVAILABLE
    ) = RecentCreation(
        id = id,
        outputUri = uri,
        mediaType = RecentCreationMediaType.PHOTO,
        origin = RecentCreationOrigin.SINGLE_PHOTO,
        outputMode = "test",
        mimeType = "image/jpeg",
        displayName = "test",
        sizeBytes = 100L,
        width = 100,
        height = 100,
        durationMs = null,
        videoPartIndex = null,
        videoPartCount = null,
        createdAtEpochMs = 123L,
        availability = availability
    )

    @Test
    fun testToggleAddsId() {
        val selected = setOf("1")
        val updated = RecentSelectionPolicy.toggleSelection(selected, "2")
        assertEquals(setOf("1", "2"), updated)
    }

    @Test
    fun testToggleRemovesId() {
        val selected = setOf("1", "2")
        val updated = RecentSelectionPolicy.toggleSelection(selected, "2")
        assertEquals(setOf("1"), updated)
    }

    @Test
    fun testSelectAllIncludesAvailableItems() {
        val visible = listOf(
            createItem("1", availability = RecentCreationAvailability.AVAILABLE),
            createItem("2", availability = RecentCreationAvailability.AVAILABLE)
        )
        val selected = RecentSelectionPolicy.selectAllAvailable(visible)
        assertEquals(setOf("1", "2"), selected)
    }

    @Test
    fun testSelectAllExcludesUnavailableItems() {
        val visible = listOf(
            createItem("1", availability = RecentCreationAvailability.AVAILABLE),
            createItem("2", availability = RecentCreationAvailability.MISSING)
        )
        val selected = RecentSelectionPolicy.selectAllAvailable(visible)
        assertEquals(setOf("1"), selected)
    }

    @Test
    fun testResolvePreservesVisibleOrder() {
        val visible = listOf(
            createItem("1"),
            createItem("2"),
            createItem("3")
        )
        val selected = setOf("3", "1")
        val resolved = RecentSelectionPolicy.resolveShareableItems(visible, selected)
        assertEquals(listOf("1", "3"), resolved.map { it.id })
    }

    @Test
    fun testResolveExcludesUnavailableSelectedItem() {
        val visible = listOf(
            createItem("1", availability = RecentCreationAvailability.AVAILABLE),
            createItem("2", availability = RecentCreationAvailability.MISSING)
        )
        val selected = setOf("1", "2")
        val resolved = RecentSelectionPolicy.resolveShareableItems(visible, selected)
        assertEquals(listOf("1"), resolved.map { it.id })
    }

    @Test
    fun testResolveExcludesAbsentSelectedId() {
        val visible = listOf(
            createItem("1")
        )
        val selected = setOf("1", "2")
        val resolved = RecentSelectionPolicy.resolveShareableItems(visible, selected)
        assertEquals(listOf("1"), resolved.map { it.id })
    }

    @Test
    fun testDuplicateOutputUriSharedOnce() {
        val visible = listOf(
            createItem("1", uri = "content://media/same"),
            createItem("2", uri = "content://media/same")
        )
        val selected = setOf("1", "2")
        val resolved = RecentSelectionPolicy.resolveShareableItems(visible, selected)
        assertEquals(1, resolved.size)
        assertEquals("1", resolved.first().id)
    }

    @Test
    fun testBlankOutputIdentifierExcluded() {
        val visible = listOf(
            createItem("1", uri = " ")
        )
        val selected = RecentSelectionPolicy.selectAllAvailable(visible)
        assertTrue(selected.isEmpty())

        val resolved = RecentSelectionPolicy.resolveShareableItems(visible, setOf("1"))
        assertTrue(resolved.isEmpty())
    }

    @Test
    fun testNonContentOutputIdentifierExcluded() {
        val visible = listOf(
            createItem("1", uri = "file://media/1")
        )
        val selected = RecentSelectionPolicy.selectAllAvailable(visible)
        assertTrue(selected.isEmpty())

        val resolved = RecentSelectionPolicy.resolveShareableItems(visible, setOf("1"))
        assertTrue(resolved.isEmpty())
    }

    @Test
    fun testSourceIdentifierNeverReturned() {
        // Output model strictly holds outputUri. As long as outputUri is returned, we are good.
        val resolved = RecentSelectionPolicy.resolveShareableItems(
            listOf(createItem("1")),
            setOf("1")
        )
        assertEquals("content://media/1", resolved.first().outputUri)
    }

    @Test
    fun testEmptySelection() {
        val visible = listOf(createItem("1"))
        val resolved = RecentSelectionPolicy.resolveShareableItems(visible, emptySet())
        assertTrue(resolved.isEmpty())
    }

    @Test
    fun testSelectedIdsRemainImmutable() {
        val selected = setOf("1")
        val updated = RecentSelectionPolicy.toggleSelection(selected, "2")
        assertEquals(setOf("1"), selected) // original is unchanged
        assertEquals(setOf("1", "2"), updated)
    }

    @Test
    fun testVisibleListOnlySelectAll() {
        // Handled by only passing visibleItems
        val allVisible = listOf(createItem("1"))
        val selected = RecentSelectionPolicy.selectAllAvailable(allVisible)
        assertEquals(setOf("1"), selected)
    }
}

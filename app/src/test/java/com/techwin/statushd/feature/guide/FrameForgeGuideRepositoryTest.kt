package com.techwin.statushd.feature.guide

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FrameForgeGuideRepositoryTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    private lateinit var repository: FrameForgeGuideRepository

    @Before
    fun setUp() {
        val dataStoreFile = File(tmpFolder.root, "test_guide.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            produceFile = { dataStoreFile }
        )
        repository = FrameForgeGuideRepository(dataStore)
    }

    @Test
    fun initialGuideStateIsUnseen(): Unit = runBlocking {
        assertFalse(repository.createGuideSeen.first())
        assertFalse(repository.trimGuideSeen.first())
        assertFalse(repository.batchGuideSeen.first())
        assertFalse(repository.libraryGuideSeen.first())
    }

    @Test
    fun setGuideSeenPersistsOneTimeDismissal(): Unit = runBlocking {
        repository.setGuideSeen("library", true)
        assertTrue(repository.libraryGuideSeen.first())
        assertFalse(repository.createGuideSeen.first())
    }

    @Test
    fun resetAllGuidesClearsAllFlags(): Unit = runBlocking {
        repository.setGuideSeen("library", true)
        repository.setGuideSeen("create", true)
        assertTrue(repository.libraryGuideSeen.first())
        assertTrue(repository.createGuideSeen.first())

        repository.resetAllGuides()
        assertFalse(repository.libraryGuideSeen.first())
        assertFalse(repository.createGuideSeen.first())
    }
}

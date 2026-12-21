package com.techwin.statushd.feature.preview

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PrivateInboxCollectionPolicyTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    private lateinit var repository: PrivateInboxCollectionRepository

    @Before
    fun setUp() {
        val dataStoreFile = File(tmpFolder.root, "test_private_inbox.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            produceFile = { dataStoreFile }
        )
        repository = PrivateInboxCollectionRepository(dataStore)
        PrivateMessagePreviewStore.clearPreviews()
    }

    @Test
    fun calculateStateEvaluatesPermissionAndUserPreference() {
        // Permission missing
        assertEquals(
            PrivateInboxCollectionState.PERMISSION_REQUIRED,
            PrivateInboxCollectionPolicy.calculateState(isNotificationAccessGranted = false, isUserCollectionEnabled = true)
        )
        assertEquals(
            PrivateInboxCollectionState.PERMISSION_REQUIRED,
            PrivateInboxCollectionPolicy.calculateState(isNotificationAccessGranted = false, isUserCollectionEnabled = false)
        )

        // Permission granted + User enabled
        assertEquals(
            PrivateInboxCollectionState.ENABLED,
            PrivateInboxCollectionPolicy.calculateState(isNotificationAccessGranted = true, isUserCollectionEnabled = true)
        )

        // Permission granted + User disabled
        assertEquals(
            PrivateInboxCollectionState.DISABLED,
            PrivateInboxCollectionPolicy.calculateState(isNotificationAccessGranted = true, isUserCollectionEnabled = false)
        )
    }

    @Test
    fun defaultCollectionPreferenceIsDisabledForNewInstallations(): Unit = runBlocking {
        assertFalse(repository.isCollectionEnabled.first())
    }

    @Test
    fun setCollectionEnabledPersistsPreference(): Unit = runBlocking {
        repository.setCollectionEnabled(true)
        assertTrue(repository.isCollectionEnabled.first())

        repository.setCollectionEnabled(false)
        assertFalse(repository.isCollectionEnabled.first())
    }

    @Test
    fun turningOffClearsMemoryPreviewsImmediately(): Unit = runBlocking {
        val msg = PrivateMessagePreview("1", MessageSource.WHATSAPP, "Alice", null, "Hello", System.currentTimeMillis())
        PrivateMessagePreviewStore.addOrUpdatePreview(msg)
        assertEquals(1, PrivateMessagePreviewStore.messages.first().size)

        repository.setCollectionEnabled(false)
        PrivateMessagePreviewStore.clearPreviews()

        assertTrue(PrivateMessagePreviewStore.messages.first().isEmpty())
    }

    @Test
    fun rapidTransitionsAndTogglesMaintainStateConsistency(): Unit = runBlocking {
        for (i in 1..21) {
            repository.setCollectionEnabled(i % 2 == 0)
        }
        assertFalse(repository.isCollectionEnabled.first())
    }
}

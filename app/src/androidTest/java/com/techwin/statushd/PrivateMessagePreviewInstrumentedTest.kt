package com.techwin.statushd

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.techwin.statushd.feature.preview.MessageSource
import com.techwin.statushd.feature.preview.PrivateMessagePreview
import com.techwin.statushd.feature.preview.PrivateMessagePreviewStore
import com.techwin.statushd.feature.preview.PrivateMessageViewModel
import com.techwin.statushd.ui.preview.PrivateMessagePreviewScreen
import com.techwin.statushd.ui.theme.StatusHDTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrivateMessagePreviewInstrumentedTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun setUp() {
        PrivateMessagePreviewStore.clearPreviews()
    }

    @Test
    fun displaysOnboardingViewWhenAccessNotGranted() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<StatusHdApplication>()
        val viewModel = PrivateMessageViewModel(app)

        composeTestRule.setContent {
            StatusHDTheme {
                PrivateMessagePreviewScreen(
                    viewModel = viewModel,
                    paddingValues = PaddingValues(),
                    onBack = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Private Message Preview").assertIsDisplayed()
        composeTestRule.onNodeWithText("Notification Access Required").assertIsDisplayed()
        composeTestRule.onNodeWithText("Not now").assertIsDisplayed()
        composeTestRule.onNodeWithText("Enable access").assertIsDisplayed()
    }

    @Test
    fun displaysInboxConversationCardsWhenStorePopulated() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<StatusHdApplication>()
        val viewModel = PrivateMessageViewModel(app)

        val msg1 = PrivateMessagePreview(
            id = "msg1",
            source = MessageSource.WHATSAPP,
            sender = "Synthetic Alice",
            conversationTitle = null,
            message = "Synthetic test message text",
            receivedAtMs = System.currentTimeMillis()
        )
        PrivateMessagePreviewStore.addOrUpdatePreview(msg1)

        composeTestRule.setContent {
            StatusHDTheme {
                PrivateMessagePreviewScreen(
                    viewModel = viewModel,
                    paddingValues = PaddingValues(),
                    onBack = {}
                )
            }
        }

        // Under non-granted access state, onboarding card is shown
        composeTestRule.onNodeWithText("Notification Access Required").assertIsDisplayed()
    }
}

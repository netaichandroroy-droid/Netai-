package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.example.data.CloudSyncUiState
import com.example.model.Member
import com.example.model.ReportCategory
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MemberHomeScreen
import com.example.ui.screens.MemberListScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.theme.HisabKhataTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LoadingAndScaleUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleMembers = (1..120).map { i ->
        Member(
            id = "m_$i",
            name = "Member $i",
            designation = if (i % 10 == 0) "AM" else "MPO",
            phone = "01700${i.toString().padStart(6, '0')}",
            depot = if (i % 2 == 0) "Dhaka" else "Rangpur",
            code = "C-${100 + i}",
            area = if (i % 2 == 0) "North" else "South",
            isActive = true
        )
    }

    @Test
    fun `homeScreen shows dashboard and home loading indicators while syncing without banned strings`() {
        composeRule.setContent {
            HisabKhataTheme {
                HomeScreen(
                    transactions = emptyList(),
                    members = sampleMembers,
                    cloudSyncState = CloudSyncUiState(
                        isConnected = true,
                        isSyncing = true
                    ),
                    isLoading = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_unified_card").assertIsDisplayed()
        composeRule.onNodeWithTag("firestore_net_balance_card").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_balance_card").assertIsDisplayed()
        composeRule.onNodeWithTag("home_firebase_loading_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_firebase_loading_indicator").assertIsDisplayed()
        composeRule.onNodeWithText("Firebase", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("Gemini", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("Twilio", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("OpenAI", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `memberHomeScreen shows loading indicator when loading`() {
        composeRule.setContent {
            HisabKhataTheme {
                MemberHomeScreen(
                    member = sampleMembers.first(),
                    submissions = emptyList(),
                    onOpenTakaJomaForm = {},
                    isLoading = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("member_dashboard_firebase_loading_indicator").assertIsDisplayed()
        composeRule.onNodeWithText("Firebase", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `memberListScreen shows loading indicator and virtualized 120 member table`() {
        composeRule.setContent {
            HisabKhataTheme {
                MemberListScreen(
                    members = sampleMembers,
                    onSaveMember = { _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleActive = { _, _ -> },
                    onDeleteMember = {},
                    isLoading = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("members_firebase_loading_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("member_row_m_102").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("member_row_m_10"))
        composeRule.onNodeWithTag("member_row_m_10").assertIsDisplayed()
        composeRule.onNodeWithText("Firebase", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `reportsScreen shows loading indicator in overview and detail modes`() {
        composeRule.setContent {
            HisabKhataTheme {
                ReportsScreen(
                    transactions = emptyList(),
                    selectedMonth = "2026-11",
                    onShiftMonth = {},
                    onExportPicture = {},
                    members = sampleMembers,
                    selectedCategory = ReportCategory.MPO_WISE,
                    isDetailOpen = false,
                    isLoading = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reports_firebase_loading_indicator").assertIsDisplayed()
        composeRule.onNodeWithText("Firebase", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `reportsScreen shows loading indicator in detail mode`() {
        composeRule.setContent {
            HisabKhataTheme {
                ReportsScreen(
                    transactions = emptyList(),
                    selectedMonth = "2026-11",
                    onShiftMonth = {},
                    onExportPicture = {},
                    members = sampleMembers,
                    selectedCategory = ReportCategory.MPO_WISE,
                    isDetailOpen = true,
                    isLoading = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reports_firebase_loading_indicator").assertIsDisplayed()
        composeRule.onNodeWithText("Firebase", substring = true, ignoreCase = true).assertDoesNotExist()
    }
}

package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AppLockCredentialStore
import com.example.auth.PasswordHasher
import com.example.data.AiCallCenterPrefsStore
import com.example.data.AppUpdatePrefsStore
import com.example.data.LocalTransactionStore
import com.example.data.MemberStore
import com.example.data.MemberTakaJomaStore
import com.example.data.MonthlySalesStore
import com.example.model.BanglaFormatters
import com.example.model.HisabTransaction
import com.example.model.Member
import com.example.model.MemberTakaJoma
import com.example.model.MonthlySalesRecord
import com.example.model.TakaJomaStatus
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        AppLockCredentialStore(context).logout()
        AppUpdatePrefsStore(context).setAutoUpdateEnabled(false)
    }

    @Test
    fun `launch MainActivity logged out renders login screen`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("login_depot_title").assertIsDisplayed()
            composeRule.onNodeWithText("RANGPUR DEPOT").assertIsDisplayed()
            composeRule.onNodeWithTag("app_login_id_input").assertIsDisplayed()
            composeRule.onNodeWithTag("app_login_submit_button")
                .performScrollTo()
                .assertIsDisplayed()
        }
    }

    @Test
    @Config(sdk = [24])
    fun `launch MainActivity on Android 7 API 24 renders cleanly`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("app_login_id_input").assertIsDisplayed()
            val store = AppLockCredentialStore(context)
            assertTrue(store.verifyCredentials("rangpur", "rangpur"))
        }
    }

    @Test
    fun `launch MainActivity with missing member falls back safely to login screen`() {
        AppLockCredentialStore(context).loginAsMember("non_existent_member")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("app_login_id_input").assertIsDisplayed()
        }
    }

    @Test
    fun `launch MainActivity as admin renders home screen and switches all tabs safely`() {
        MemberStore(context).saveAll(
            listOf(
                Member(
                    id = "m1",
                    name = "TestMember",
                    designation = "SR",
                    phone = "01700000000",
                    depot = "Dhaka",
                    code = "M-101",
                    isActive = true
                )
            )
        )
        LocalTransactionStore(context).saveAll(
            listOf(
                HisabTransaction(
                    id = "tx1",
                    userId = "local_rafiqul",
                    type = "income",
                    amount = 1500.0,
                    category = "বিক্রয়",
                    note = "নোট",
                    date = "2026-11-22",
                    account = "cash"
                )
            )
        )
        MemberTakaJomaStore(context).saveAll(
            listOf(
                MemberTakaJoma(
                    id = "j1",
                    memberId = "m1",
                    name = "TestMember",
                    code = "M-101",
                    depot = "Dhaka",
                    amount = 500.0,
                    date = "2026-11-22",
                    approvalStatus = TakaJomaStatus.PENDING.wireValue
                )
            )
        )
        MonthlySalesStore(context).saveAll(
            listOf(
                MonthlySalesRecord(
                    id = "s1",
                    yearMonth = "2026-11",
                    code = "M-101",
                    name = "TestMember",
                    tpSales = 1800.0,
                    tpPlusVat = 2000.0
                )
            )
        )
        AppLockCredentialStore(context).login("rangpur", "rangpur")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_home").assertIsSelected()
            composeRule.onNodeWithTag("nav_reports").assertIsNotSelected()
            composeRule.onNodeWithTag("firestore_net_balance_card").assertIsDisplayed()
            composeRule.onNodeWithTag("hero_balance_card").assertIsDisplayed()
            composeRule.onNodeWithText("Rafiqul Islam").assertIsDisplayed()

            composeRule.onNodeWithTag("nav_transactions").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_reports").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_reports").assertIsSelected()
            composeRule.onNodeWithTag("nav_home").assertIsNotSelected()
            composeRule.onNodeWithTag("reports_nav_popup_menu").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_report_popup_monthly").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_report_popup_mpo_wise").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_report_popup_am_wise").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_report_popup_region_wise").assertIsDisplayed()

            composeRule.onNodeWithTag("nav_report_popup_mpo_wise").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_reports").assertIsSelected()
            composeRule.onNodeWithTag("report_full_page_card_mpo_wise").assertIsDisplayed()
            composeRule.onNodeWithTag("mpo_report_total_row").assertIsDisplayed()

            composeRule.onNodeWithTag("nav_reports").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_report_popup_am_wise").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("report_full_page_card_am_wise").assertIsDisplayed()
            composeRule.onNodeWithTag("grouped_report_total_row_am_wise").assertIsDisplayed()

            composeRule.onNodeWithTag("nav_reports").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_report_popup_region_wise").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("report_full_page_card_region_wise").assertIsDisplayed()
            composeRule.onNodeWithTag("grouped_report_total_row_region_wise").assertIsDisplayed()

            composeRule.onNodeWithTag("nav_reports").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_report_popup_monthly").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("report_full_page_card_monthly").assertIsDisplayed()
            composeRule.onNodeWithTag("report_subpage_back_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("report_selection_screen").assertIsDisplayed()

            composeRule.onNodeWithTag("nav_accounts").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("accounts_total_hero_card").assertIsDisplayed()
            composeRule.onNodeWithTag("accounts_member_payment_methods_header").assertIsDisplayed()

            composeRule.onNodeWithTag("nav_settings").performClick()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `launch MainActivity as member renders member home screen`() {
        MemberStore(context).saveAll(
            listOf(
                Member(
                    id = "m1",
                    name = "TestMember",
                    designation = "SR",
                    phone = "01700000000",
                    depot = "Dhaka",
                    code = "M-101",
                    isActive = true
                )
            )
        )
        AppLockCredentialStore(context).loginAsMember("m1")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("member_home_hero_card").assertIsDisplayed()
        }
    }

    @Test
    fun `passwordHasher fallback produces identical PBKDF2 output to JCE`() {
        val hash = PasswordHasher.hashPassword("rangpur", minLength = 4)
        assertTrue(PasswordHasher.verifyPassword("rangpur", hash))

        val method = PasswordHasher::class.java.getDeclaredMethod(
            "derivePbkdf2HmacSha256Fallback",
            CharArray::class.java,
            ByteArray::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType
        )
        method.isAccessible = true
        val parts = hash.split('$')
        val decoder = java.util.Base64.getDecoder()
        val salt = decoder.decode(parts[2])
        val expected = decoder.decode(parts[3])
        val actual = method.invoke(
            PasswordHasher,
            "rangpur".toCharArray(),
            salt,
            parts[1].toInt(),
            expected.size
        ) as ByteArray
        assertTrue(expected.contentEquals(actual))
    }

    @Test
    fun `homeScreen renders top firestore net balance summary card above hero card`() {
        MemberStore(context).saveAll(
            listOf(
                Member(
                    id = "m1",
                    name = "TestMember",
                    designation = "SR",
                    phone = "01700000000",
                    depot = "Dhaka",
                    code = "M-101",
                    salesAmount = 500.0,
                    isActive = true
                )
            )
        )
        MemberTakaJomaStore(context).saveAll(
            listOf(
                MemberTakaJoma(
                    id = "j1",
                    memberId = "m1",
                    name = "TestMember",
                    code = "M-101",
                    depot = "Dhaka",
                    amount = 3500.0,
                    date = "2026-11-22",
                    approvalStatus = TakaJomaStatus.APPROVED.wireValue
                )
            )
        )
        MonthlySalesStore(context).saveAll(
            listOf(
                MonthlySalesRecord(
                    id = "s1",
                    yearMonth = "2026-11",
                    code = "M-101",
                    name = "TestMember",
                    tpSales = 1800.0,
                    tpPlusVat = 2000.0
                )
            )
        )
        AppLockCredentialStore(context).login("rangpur", "rangpur")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("firestore_net_balance_card").assertIsDisplayed()
            composeRule.onNodeWithTag("firestore_net_balance_amount").assertIsDisplayed()
            composeRule.onNodeWithTag("firestore_total_sales_value").assertIsDisplayed()
            composeRule.onNodeWithTag("firestore_total_deposits_value").assertIsDisplayed()
            composeRule.onNodeWithTag("firestore_net_balance_status").assertIsDisplayed()
            composeRule.onNodeWithTag("hero_balance_card").assertIsDisplayed()
            composeRule.onNodeWithTag("firestore_net_balance_amount").assertTextEquals("৳ 2,500")
            composeRule.onNodeWithTag("firestore_total_sales_value").assertTextEquals("৳ 2,500")
            composeRule.onNodeWithTag("firestore_total_deposits_value").assertTextEquals("৳ 3,500")
            composeRule.onNodeWithText("All MPO TP+VAT").assertIsDisplayed()
            composeRule.onNodeWithText("Total Sales (TP+VAT)").assertIsDisplayed()
            composeRule.onNodeWithText("Sales & Dues")
                .performScrollTo()
                .assertIsDisplayed()
        }
    }

    @Test
    fun `member deposit tab displays 3d form with photo upload options and profile shows auto update card`() {
        MemberStore(context).saveAll(
            listOf(
                Member(
                    id = "m1",
                    name = "TestMember",
                    designation = "SR",
                    phone = "01700000000",
                    depot = "Dhaka",
                    code = "M-101",
                    isActive = true
                )
            )
        )
        AppLockCredentialStore(context).loginAsMember("m1")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("member_nav_taka_joma").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_3d_form_card").assertIsDisplayed()
            composeRule.onNodeWithTag("taka_joma_photo_upload_section")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("taka_joma_pick_photo_button")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("taka_joma_camera_button")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("taka_joma_submit_button")
                .performScrollTo()
                .assertIsDisplayed()

            composeRule.onNodeWithTag("member_nav_profile").performClick()
            composeRule.waitForIdle()
            composeRule.onNode(hasScrollAction())
                .performScrollToNode(hasTestTag("app_auto_update_card"))
            composeRule.onNodeWithTag("app_auto_update_card")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("app_auto_update_switch")
                .performScrollTo()
                .assertIsDisplayed()
        }
    }

    @Test
    fun `submitting member deposit displays successful message banners`() {
        MemberStore(context).saveAll(
            listOf(
                Member(
                    id = "m1",
                    name = "TestMember",
                    designation = "SR",
                    phone = "01700000000",
                    depot = "Dhaka",
                    code = "M-101",
                    isActive = true
                )
            )
        )
        AppLockCredentialStore(context).loginAsMember("m1")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("member_nav_taka_joma").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_amount_input")
                .performScrollTo()
                .performTextInput("2500")
            composeRule.onNodeWithTag("taka_joma_payment_dropdown")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("taka_joma_dropdown_menu")
                .performScrollTo()
            composeRule.onNodeWithTag("bank_row_CASH")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_submit_button")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("app_success_banner").assertIsDisplayed()
            composeRule.onNodeWithTag("taka_joma_success_banner")
                .performScrollTo()
                .assertIsDisplayed()
        }
    }

    @Test
    fun `settings AI Call Center opens Monday dues queue without third party text`() {
        MemberStore(context).saveAll(
            listOf(
                Member(
                    id = "m_due_ui",
                    name = "DueMember",
                    designation = "SR",
                    phone = "01799001122",
                    depot = "Rangpur",
                    code = "D-201",
                    salesAmount = 4200.0,
                    isActive = true
                )
            )
        )
        AiCallCenterPrefsStore(context).setLastRunMondayKey(
            AiCallCenterPrefsStore.currentCycleKey()
        )
        AppLockCredentialStore(context).login("rangpur", "rangpur")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_settings").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_ai_call_center_item")
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("ai_call_center_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_call_monday_switch").assertIsDisplayed()
            composeRule.onNodeWithText("Nadia (Female)").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Sadia (Female)").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("ai_call_sim_dial_switch")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("ai_call_start_queue_button")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("ai_call_center_screen")
                .performScrollToNode(hasTestTag("ai_call_center_queue_card"))
            composeRule.onNodeWithTag("ai_call_center_queue_card").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_call_center_screen")
                .performScrollToNode(hasTestTag("ai_call_queue_item_m_due_ui"))
            composeRule.onNodeWithTag("ai_call_queue_item_m_due_ui").assertIsDisplayed()
            composeRule.onNodeWithText("Free AI Call").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Gemini", substring = true, ignoreCase = true).assertDoesNotExist()
            composeRule.onNodeWithText("Firebase", substring = true, ignoreCase = true).assertDoesNotExist()
            composeRule.onNodeWithText("Twilio", substring = true, ignoreCase = true).assertDoesNotExist()
            composeRule.onNodeWithText("OpenAI", substring = true, ignoreCase = true).assertDoesNotExist()
        }
    }

    @Test
    fun `website portal actions appear ONLY in admin mode and stay hidden on login and member screens`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("app_login_mode_website").assertDoesNotExist()
            composeRule.onNodeWithTag("app_login_mode_mobile").assertDoesNotExist()
            composeRule.onNodeWithTag("app_login_website_button").assertDoesNotExist()

            // Sign in as Admin right from the login screen and verify Admin Home opens cleanly
            composeRule.onNodeWithTag("app_login_id_input").performTextInput("rangpur")
            composeRule.onNodeWithTag("app_login_password_input").performTextInput("rangpur")
            composeRule.onNodeWithTag("app_login_submit_button")
                .performScrollTo()
                .performClick()

            composeRule.waitUntil(timeoutMillis = 8_000) {
                composeRule.onAllNodes(hasTestTag("top_header_website_mode_button"))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }

            composeRule.onNodeWithTag("top_header_website_mode_button")
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("website_portal_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("website_switch_mobile_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_settings").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_open_website_item")
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_copy_website_link_button").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_share_website_link_button").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_website_url_input")
                .performScrollTo()
                .performTextInput("https://portal.rangpurdepot.com")
            composeRule.onNodeWithTag("settings_save_website_url_button")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_launch_inapp_website_button")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("website_portal_screen").assertIsDisplayed()
            composeRule.onNodeWithText("https://portal.rangpurdepot.com").assertIsDisplayed()
        }
    }

    @Test
    fun `settings Distribution Member and Member Form Sales vs Distribution switches work end to end`() {
        MemberStore(context).saveAll(
            listOf(
                Member(
                    id = "m_sales_ui",
                    name = "Rafiqul Sales",
                    designation = "MPO",
                    phone = "01711112222",
                    depot = "Rangpur",
                    code = "S-501",
                    salesAmount = 3200.0,
                    memberCategory = Member.CATEGORY_SALES,
                    isActive = true
                )
            )
        )
        AppLockCredentialStore(context).login("rangpur", "rangpur")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_settings").performClick()
            composeRule.waitForIdle()

            // Verify Distribution Member entry in Settings
            composeRule.onNodeWithTag("settings_distribution_members_item")
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()

            // Initially opens on Distribution tab (empty) -> switch to Sales shows Name + Sales
            composeRule.onNodeWithTag("member_filter_sales_switch")
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Rafiqul Sales").assertIsDisplayed()
            composeRule.onNodeWithTag("member_sales_value_m_sales_ui").assertIsDisplayed()

            // Switch to Distribution and open form to add a Distribution Member
            composeRule.onNodeWithTag("member_filter_distribution_switch")
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("empty_add_distribution_member_button")
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()

            // Inside Member Form: Sales switch displays Name & Sales preview; Distribution switch prepares Distribution add
            composeRule.onNodeWithTag("member_category_sales_switch").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("member_form_sales_preview_card").assertIsDisplayed()
            composeRule.onNodeWithText("Rafiqul Sales").assertIsDisplayed()

            composeRule.onNodeWithTag("member_category_distribution_switch").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("member_code_input").performTextInput("D-701")
            composeRule.onNodeWithTag("member_name_input").performTextInput("Kamal Driver")
            composeRule.onNodeWithTag("member_designation_chip_driver")
                .performScrollTo()
                .performClick()
            composeRule.onNodeWithTag("save_member_button")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithText("Kamal Driver").assertIsDisplayed()
            val savedDist = MemberStore(context).loadAll().first { it.code == "D-701" }
            assertTrue(savedDist.isDistributionMember)
        }
    }

    @Test
    fun `depotWiseReport shows MPO names and total sales above ASM and RSM`() {
        MemberStore(context).saveAll(
            listOf(
                Member(
                    id = "m_rsm",
                    name = "Kamrul RSM",
                    designation = "RSM",
                    phone = "01744444444",
                    depot = "Dhaka",
                    code = "RSM-01",
                    area = "",
                    isActive = true
                ),
                Member(
                    id = "m_asm",
                    name = "Tariq ASM",
                    designation = "ASM",
                    phone = "01733333333",
                    depot = "Dhaka",
                    code = "ASM-01",
                    area = "",
                    isActive = true
                ),
                Member(
                    id = "m_mpo1",
                    name = "Karim MPO",
                    designation = "MPO",
                    phone = "01711111111",
                    depot = "Dhaka",
                    code = "M-101",
                    area = "Mirpur",
                    isActive = true
                ),
                Member(
                    id = "m_mpo2",
                    name = "Hasan MPO",
                    designation = "MPO",
                    phone = "01722222222",
                    depot = "Dhaka",
                    code = "M-102",
                    area = "Uttara",
                    isActive = true
                )
            )
        )
        val currentMonth = com.example.model.BanglaFormatters.todayIso().take(7)
        MonthlySalesStore(context).saveAll(
            listOf(
                MonthlySalesRecord("s_mpo1", currentMonth, "M-101", "Karim MPO", 10_000.0, 11_500.0),
                MonthlySalesRecord("s_mpo2", currentMonth, "M-102", "Hasan MPO", 5_000.0, 5_750.0)
            )
        )
        AppLockCredentialStore(context).login("rangpur", "rangpur")

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_reports").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_report_popup_asm_depot_wise").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("report_full_page_card_asm_depot_wise").assertIsDisplayed()
            composeRule.onNodeWithTag("depot_wise_team_card_ASM_DEPOT:dhaka").assertExists()
            composeRule.onNodeWithTag("reports_detail_lazy_column")
                .performScrollToNode(hasTestTag("depot_team_section_ASM_DEPOT:dhaka"))
            composeRule.onNodeWithTag("depot_team_section_ASM_DEPOT:dhaka").assertIsDisplayed()
            composeRule.onNodeWithText("Karim MPO").assertIsDisplayed()
            composeRule.onNodeWithText("Hasan MPO").assertIsDisplayed()

            composeRule.onNodeWithTag("reports_detail_lazy_column")
                .performScrollToNode(hasText("Download ASM Depot Report (PNG)"))
            composeRule.onNodeWithTag("depot_mpo_total_row_ASM_DEPOT:dhaka").assertIsDisplayed()
            assertTrue(composeRule.onAllNodesWithText("৳ 17,250").fetchSemanticsNodes().isNotEmpty())

            composeRule.onNodeWithTag("depot_leaders_section_ASM_DEPOT:dhaka").assertIsDisplayed()
            composeRule.onNodeWithText("Tariq ASM").assertIsDisplayed()
            composeRule.onNodeWithText("Kamrul RSM").assertIsDisplayed()

            val teamTop = composeRule
                .onNodeWithTag("depot_team_section_ASM_DEPOT:dhaka")
                .fetchSemanticsNode()
                .boundsInRoot
                .top
            val leadersTop = composeRule
                .onNodeWithTag("depot_leaders_section_ASM_DEPOT:dhaka")
                .fetchSemanticsNode()
                .boundsInRoot
                .top
            assertTrue("Expected ASM & RSM section below team members", leadersTop > teamTop)
        }
    }

    @Test
    fun `distribution excluded from sales and dues and DA sees area MPO sales with 2 percent`() {
        val currentMonth = com.example.model.BanglaFormatters.todayIso().take(7)
        val members = listOf(
            Member(
                id = "m_mpo_1",
                name = "Karim MPO",
                designation = "MPO",
                phone = "01711111111",
                depot = "Rangpur",
                code = "M-101",
                area = "Sadar",
                memberCategory = Member.CATEGORY_SALES,
                isActive = true
            ),
            Member(
                id = "m_mpo_2",
                name = "Hasan MPO",
                designation = "MPO",
                phone = "01722222222",
                depot = "Rangpur",
                code = "M-102",
                area = "Sadar",
                memberCategory = Member.CATEGORY_SALES,
                isActive = true
            ),
            Member(
                id = "m_mpo_other",
                name = "Uttara MPO",
                designation = "MPO",
                phone = "01733333333",
                depot = "Dhaka",
                code = "M-201",
                area = "Uttara",
                memberCategory = Member.CATEGORY_SALES,
                isActive = true
            ),
            Member(
                id = "m_da_1",
                name = "Babul DA",
                designation = "DA",
                phone = "01744444444",
                depot = "Rangpur",
                code = "D-301",
                area = "Sadar",
                memberCategory = Member.CATEGORY_DISTRIBUTION,
                isActive = true
            ),
            Member(
                id = "m_dic_1",
                name = "Salam DIC",
                designation = "DIC",
                phone = "01755555555",
                depot = "Rangpur",
                code = "D-302",
                area = "Sadar",
                memberCategory = Member.CATEGORY_DISTRIBUTION,
                isActive = true
            )
        )
        MemberStore(context).saveAll(members)
        MonthlySalesStore(context).saveAll(
            listOf(
                MonthlySalesRecord("s_1", currentMonth, "M-101", "Karim MPO", 8000.0, 10000.0),
                MonthlySalesRecord("s_2", currentMonth, "M-102", "Hasan MPO", 4000.0, 5000.0),
                MonthlySalesRecord("s_other", currentMonth, "M-201", "Uttara MPO", 40000.0, 50000.0)
            )
        )

        // 1) Admin Home: Sales & Dues sheet must exclude Distribution members (DA / DIC)
        AppLockCredentialStore(context).login("rangpur", "rangpur")
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("admin_member_sales_dues_card").assertExists()
            composeRule.onNodeWithText("Karim MPO").assertExists()
            composeRule.onNodeWithText("Babul DA").assertDoesNotExist()
            composeRule.onNodeWithText("Salam DIC").assertDoesNotExist()

            // Navigate to Distribution Members tab in Settings
            composeRule.onNodeWithTag("nav_settings").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_distribution_members_item")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            // Verify DA summary strip appears on Distribution tab with Total 2% (300 of 15,000)
            composeRule.onNodeWithTag("distribution_da_commission_summary_card").assertIsDisplayed()
            composeRule.onNodeWithTag("dist_da_summary_row_m_da_1")
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()

            // Verify Profile Detail sheet shows DA Area MPO Sales & 2% without personal Sales row
            composeRule.onNodeWithTag("da_profile_commission_card")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("da_profile_mpo_row_m_mpo_1")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("da_profile_total_commission_row")
                .performScrollTo()
                .assertIsDisplayed()
            assertTrue(composeRule.onAllNodesWithText("৳ 300").fetchSemanticsNodes().isNotEmpty())

            // Verify Distribution form shows DIC, Asst:DIC, and DA designation chips
            composeRule.onNodeWithText("Edit")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("member_designation_chip_dic").assertExists()
            composeRule.onNodeWithTag("member_designation_chip_asst_dic").assertExists()
            composeRule.onNodeWithTag("member_designation_chip_da").assertExists()
        }

        // 2) Logged in as DA: sees Sadar MPOs' sales (TP+VAT) and 2%, not Uttara MPO
        AppLockCredentialStore(context).logout()
        AppLockCredentialStore(context).loginAsMember("m_da_1")
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("da_area_sales_commission_card")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("da_mpo_sales_row_m_mpo_1")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("da_mpo_sales_row_m_mpo_2")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("da_mpo_total_commission_row")
                .performScrollTo()
                .assertIsDisplayed()
            assertTrue(composeRule.onAllNodesWithText("৳ 15,000").fetchSemanticsNodes().isNotEmpty())
            assertTrue(composeRule.onAllNodesWithText("৳ 300").fetchSemanticsNodes().isNotEmpty())
            composeRule.onNodeWithTag("da_mpo_sales_row_m_mpo_other").assertDoesNotExist()
        }
    }

    @Test
    fun `DA AM RSM deposit form credits entered member code`() {
        val mpo = Member(
            id = "m_mpo_target",
            name = "Karim MPO",
            designation = "MPO",
            phone = "01711111111",
            depot = "Rangpur",
            code = "M-101",
            area = "Sadar",
            memberCategory = Member.CATEGORY_SALES,
            isActive = true
        )
        val da = Member(
            id = "m_da_collector",
            name = "Babul DA",
            designation = "DA",
            phone = "01722222222",
            depot = "Rangpur",
            code = "DA-01",
            area = "Sadar",
            memberCategory = Member.CATEGORY_DISTRIBUTION,
            isActive = true
        )
        val am = Member(
            id = "m_am_collector",
            name = "Jamal AM",
            designation = "AM",
            phone = "01733333333",
            depot = "Rangpur",
            code = "AM-01",
            area = "Sadar",
            memberCategory = Member.CATEGORY_SALES,
            isActive = true
        )
        MemberStore(context).saveAll(listOf(mpo, da, am))

        // 1) DA logs in, opens Deposit Form, types M-101 -> auto-fills Karim MPO & saves to m_mpo_target
        AppLockCredentialStore(context).loginAsMember("m_da_collector")
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("member_nav_taka_joma").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_member_chips_row")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("taka_joma_code_input")
                .performScrollTo()
                .performTextInput("M-101")
            composeRule.waitForIdle()
            assertTrue(
                composeRule.onAllNodesWithText("Karim MPO", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            )

            composeRule.onNodeWithTag("taka_joma_amount_input")
                .performScrollTo()
                .performTextInput("2500")
            composeRule.onNodeWithTag("taka_joma_payment_dropdown")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("taka_joma_dropdown_menu")
                .performScrollTo()
            composeRule.onNodeWithTag("bank_row_CASH")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_submit_button")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_success_banner")
                .performScrollTo()
                .assertIsDisplayed()
        }

        val afterDa = MemberTakaJomaStore(context).loadAll()
        assertTrue(afterDa.any { it.memberId == "m_mpo_target" && it.code == "M-101" && it.amount == 2500.0 })

        // 2) AM logs in, opens Deposit Form, taps MPO chip M-101 -> credits m_mpo_target (not m_am_collector)
        AppLockCredentialStore(context).logout()
        AppLockCredentialStore(context).loginAsMember("m_am_collector")
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("member_nav_taka_joma").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_member_chip_m_mpo_target")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()
            assertTrue(
                composeRule.onAllNodesWithText("Karim MPO", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            )

            composeRule.onNodeWithTag("taka_joma_amount_input")
                .performScrollTo()
                .performTextInput("1500")
            composeRule.onNodeWithTag("taka_joma_payment_dropdown")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("taka_joma_dropdown_menu")
                .performScrollTo()
            composeRule.onNodeWithTag("bank_row_CASH")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_submit_button")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_success_banner")
                .performScrollTo()
                .assertIsDisplayed()
        }

        val afterAm = MemberTakaJomaStore(context).loadAll()
        assertTrue(afterAm.any { it.memberId == "m_mpo_target" && it.code == "M-101" && it.amount == 1500.0 })
        assertTrue(afterAm.none { it.memberId == "m_am_collector" })
    }

    @Test
    fun `Delivery Man sees DA area MPO dashboard and any member can select MPO code to credit MPO`() {
        val mpo = Member(
            id = "m_mpo_target",
            name = "Karim MPO",
            designation = "MPO",
            phone = "01711111111",
            depot = "Rangpur",
            code = "M-101",
            area = "Sadar",
            salesAmount = 10000.0,
            memberCategory = Member.CATEGORY_SALES,
            isActive = true
        )
        val deliveryMan = Member(
            id = "m_dm_user",
            name = "Babul Delivery",
            designation = "Delivery Man",
            phone = "01722222222",
            depot = "Rangpur",
            code = "DM-01",
            area = "Sadar",
            memberCategory = Member.CATEGORY_DISTRIBUTION,
            isActive = true
        )
        val dic = Member(
            id = "m_dic_user",
            name = "Kamal DIC",
            designation = "DIC",
            phone = "01733333333",
            depot = "Rangpur",
            code = "DIC-01",
            area = "Sadar",
            memberCategory = Member.CATEGORY_DISTRIBUTION,
            isActive = true
        )
        MemberStore(context).saveAll(listOf(mpo, deliveryMan, dic))
        MonthlySalesStore(context).saveAll(
            listOf(
                MonthlySalesRecord(
                    id = "s_mpo",
                    yearMonth = BanglaFormatters.currentYearMonth(),
                    code = "M-101",
                    name = "Karim MPO",
                    tpSales = 8000.0,
                    tpPlusVat = 10000.0
                )
            )
        )

        // 1) Delivery Man logs in -> sees DA Area MPO Sales & 2% dashboard on Home
        AppLockCredentialStore(context).loginAsMember("m_dm_user")
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("da_area_sales_commission_card")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("da_mpo_sales_row_m_mpo_target")
                .performScrollTo()
                .assertIsDisplayed()
        }

        // 2) Any member (DIC) logs in -> Deposit Form displays MPO code chip row, picks M-101 & submits -> credits m_mpo_target
        AppLockCredentialStore(context).logout()
        AppLockCredentialStore(context).loginAsMember("m_dic_user")
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("member_nav_taka_joma").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_member_chips_row")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("taka_joma_member_chip_m_mpo_target")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_amount_input")
                .performScrollTo()
                .performTextInput("4000")
            composeRule.onNodeWithTag("taka_joma_payment_dropdown")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("taka_joma_dropdown_menu")
                .performScrollTo()
            composeRule.onNodeWithTag("bank_row_CASH")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_submit_button")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("taka_joma_success_banner")
                .performScrollTo()
                .assertIsDisplayed()
        }

        val saved = MemberTakaJomaStore(context).loadAll()
        assertTrue(saved.any { it.memberId == "m_mpo_target" && it.code == "M-101" && it.amount == 4000.0 })
        assertTrue(saved.none { it.memberId == "m_dic_user" })
    }

    @Test
    fun `member login opens home directly, hides website view, and places logout at bottom of profile`() {
        MemberStore(context).saveAll(
            listOf(
                Member(
                    id = "m_login_fast",
                    name = "Fast Member",
                    designation = "MPO",
                    phone = "01733334444",
                    depot = "Rangpur",
                    code = "F-101",
                    passwordHash = PasswordHasher.hashPassword("F-101", minLength = 1),
                    isDefaultPassword = true,
                    isActive = true
                )
            )
        )

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("app_login_website_button").assertDoesNotExist()

            composeRule.onNodeWithTag("app_login_id_input").performTextInput("F-101")
            composeRule.onNodeWithTag("app_login_password_input").performTextInput("F-101")
            composeRule.onNodeWithTag("app_login_submit_button")
                .performScrollTo()
                .performClick()

            composeRule.waitUntil(timeoutMillis = 8_000) {
                composeRule.onAllNodes(hasTestTag("member_home_hero_card"))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }

            // No website option in Member top bar
            composeRule.onNodeWithTag("member_top_website_mode_button").assertDoesNotExist()
            composeRule.onNodeWithTag("top_header_website_mode_button").assertDoesNotExist()

            // Navigate to Member Profile -> verify no website option and Log Out is below AppAutoUpdateCard
            composeRule.onNodeWithTag("member_nav_profile").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("member_open_website_button").assertDoesNotExist()

            composeRule.onNodeWithTag("member_profile_list")
                .performScrollToNode(hasTestTag("app_auto_update_card"))
            composeRule.onNodeWithTag("app_auto_update_card").assertIsDisplayed()

            composeRule.onNodeWithTag("member_profile_list")
                .performScrollToNode(hasTestTag("member_logout_button"))
            composeRule.onNodeWithTag("member_logout_button").assertIsDisplayed()
            val autoUpdateBottom = composeRule.onNodeWithTag("app_auto_update_card")
                .getUnclippedBoundsInRoot().bottom
            val logoutTop = composeRule.onNodeWithTag("member_logout_button")
                .getUnclippedBoundsInRoot().top

            assertTrue("Log Out should sit below AppAutoUpdateCard at the bottom", logoutTop >= autoUpdateBottom)

            composeRule.onNodeWithTag("member_logout_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("app_login_id_input").assertIsDisplayed()
        }
    }
}




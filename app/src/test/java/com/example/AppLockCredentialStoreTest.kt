package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AppLockCredentialStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppLockCredentialStoreTest {

    @Test
    fun defaultCredentials_rangpur_succeed_and_passwordCanBeChanged() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = AppLockCredentialStore(context)

        assertEquals("rangpur", store.getLoginId())
        assertTrue(store.isUsingDefaultPassword())
        assertFalse(store.isLoggedIn())
        assertTrue(store.verifyCredentials("rangpur", "rangpur"))
        assertTrue(store.verifyCredentials("RANGPUR", "rangpur"))
        assertFalse(store.verifyCredentials("rangpur", "wrongpass"))
        assertFalse(store.verifyCredentials("other", "rangpur"))

        // Reject wrong current password on change
        val badChange = store.changePassword("wrongpass", "newpass123")
        assertTrue(badChange.isFailure)
        assertTrue(store.verifyCredentials("rangpur", "rangpur"))

        // Change password successfully
        val goodChange = store.changePassword("rangpur", "newpass123")
        assertTrue(goodChange.isSuccess)
        assertFalse(store.isUsingDefaultPassword())

        // Old password no longer works; new password works
        assertFalse(store.verifyCredentials("rangpur", "rangpur"))
        assertTrue(store.verifyCredentials("rangpur", "newpass123"))
    }

    @Test
    fun loginSession_persistsAcrossInstances_untilExplicitLogout() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = AppLockCredentialStore(context)

        assertFalse(store.isLoggedIn())
        assertFalse(store.login("rangpur", "wrong"))
        assertFalse(store.isLoggedIn())

        assertTrue(store.login("rangpur", "rangpur"))
        assertTrue(store.isLoggedIn())

        // Simulate app restart with a fresh AppLockCredentialStore instance
        val restartedStore = AppLockCredentialStore(context)
        assertTrue(restartedStore.isLoggedIn())

        // Explicit logout clears session and persists
        restartedStore.logout()
        assertFalse(restartedStore.isLoggedIn())
        val afterLogoutStore = AppLockCredentialStore(context)
        assertFalse(afterLogoutStore.isLoggedIn())
        assertEquals(com.example.auth.AppSession.LoggedOut, afterLogoutStore.getActiveSession())
    }

    @Test
    fun memberSession_persistsAcrossInstances_untilExplicitLogout() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = AppLockCredentialStore(context)

        store.loginAsMember("m_netai")
        assertTrue(store.isLoggedIn())
        assertEquals(com.example.auth.AppSession.MemberUser("m_netai"), store.getActiveSession())

        val restarted = AppLockCredentialStore(context)
        assertEquals(com.example.auth.AppSession.MemberUser("m_netai"), restarted.getActiveSession())

        restarted.logout()
        assertEquals(com.example.auth.AppSession.LoggedOut, AppLockCredentialStore(context).getActiveSession())
    }

    @Test
    fun legacyDefaultCredentials_migrateToRangpur_whileCustomPasswordIsPreserved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("hisab_app_auth_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("login_id", "rafiqul")
            .putString("password_hash", com.example.auth.PasswordHasher.hashPassword("rafiqul", minLength = 4))
            .putBoolean("is_default_password", true)
            .commit()

        val store = AppLockCredentialStore(context)
        assertEquals("rangpur", store.getLoginId())
        assertTrue(store.verifyCredentials("rangpur", "rangpur"))
        assertFalse(store.verifyCredentials("rafiqul", "rafiqul"))
        assertTrue(store.needsCloudCredentialPush())

        // Stale pre-epoch-2 cloud document (even with isDefaultPassword = false) must not overwrite pending rangpur reset
        store.applySyncedCredentials(
            loginId = "old_custom_admin",
            passwordHash = com.example.auth.PasswordHasher.hashPassword("oldSecret99", minLength = 4),
            isDefaultPassword = false
        )
        assertEquals("rangpur", store.getLoginId())
        assertTrue(store.verifyCredentials("rangpur", "rangpur"))

        // Once cloud sync finishes clearing the pending push flag, custom password changes persist & sync normally
        store.clearNeedsCloudCredentialPush()
        assertFalse(store.needsCloudCredentialPush())

        assertTrue(store.changePassword("rangpur", "customPass99", "custom_admin").isSuccess)
        val afterCustom = AppLockCredentialStore(context)
        assertEquals("custom_admin", afterCustom.getLoginId())
        assertTrue(afterCustom.verifyCredentials("custom_admin", "customPass99"))
    }

    @Test
    fun preEpoch2CustomizedInstall_migratesOnceToRangpurOnUpgrade() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("hisab_app_auth_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("login_id", "rafiqul_old")
            .putString("password_hash", com.example.auth.PasswordHasher.hashPassword("oldpass99", minLength = 4))
            .putBoolean("is_default_password", false)
            .commit()

        val upgradedStore = AppLockCredentialStore(context)
        assertEquals("rangpur", upgradedStore.getLoginId())
        assertTrue(upgradedStore.isUsingDefaultPassword())
        assertTrue(upgradedStore.needsCloudCredentialPush())
        assertTrue(upgradedStore.login("rangpur", "rangpur"))
        assertFalse(upgradedStore.verifyCredentials("rafiqul_old", "oldpass99"))

        // Changing password after epoch-2 upgrade stays preserved across subsequent instances
        assertTrue(upgradedStore.changePassword("rangpur", "newDepot2026", "rangpur_admin").isSuccess)
        val nextLaunch = AppLockCredentialStore(context)
        assertEquals("rangpur_admin", nextLaunch.getLoginId())
        assertTrue(nextLaunch.verifyCredentials("rangpur_admin", "newDepot2026"))
        assertFalse(nextLaunch.verifyCredentials("rangpur", "rangpur"))
    }
}

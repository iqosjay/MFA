package com.roy.android.mfa

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.RootMatchers.isPlatformPopup
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.button.MaterialButtonToggleGroup
import com.roy.android.mfa.account.QRCodeShareActivity
import com.roy.android.mfa.scanner.ScannerActivity
import com.roy.android.mfa.theme.ThemeActivity
import com.roy.android.mfa.theme.palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
  @Test
  fun stableRouteKeysNeedOnlyTheAccountId() {
    val share = QRCodeShareActivity("example")
    val route = MFARoutes.key(share)
    assertFalse(MFARoutes.supports(route, Bundle.EMPTY))
    assertTrue(MFARoutes.supports(route, share.args))
    assertEquals(setOf(QRCodeShareActivity.ACCOUNT_ID), share.args.keySet())
    assertTrue(MFARoutes.restore(route, share.args) is QRCodeShareActivity)
    assertTrue(ScannerActivity().args.isEmpty)
    assertTrue(ThemeActivity().args.isEmpty)
    assertFalse(MFARoutes.supports("unknown", Bundle.EMPTY))
  }

  @Test
  fun firstLaunchBackAndThemeSurviveRecreationInOneSecureWindow() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    // Never replace an existing user's consent, settings or account data.
    assumeFalse("Use a clean emulator for this test", MainViewModel.acceptedPrivacy(context))
    val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    assumeFalse(prefs.contains("night_mode"))
    try {
      ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
        onView(withText(R.string.privacy_title)).inRoot(isDialog()).check(matches(isDisplayed()))
        scenario.onActivity {
          assertTrue(0 != (it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE))
          assertFalse(it.findViewById<View>(R.id.content).isShown)
        }
        scenario.recreate()
        // After recreation the new base window may be registered after its dialog.
        onView(withText(R.string.privacy_accept)).inRoot(isDialog()).perform(click())
        await(scenario) { it.hasWindowFocus() && it.findViewById<View>(R.id.menu_fab).isShown }
        onView(withId(R.id.menu_fab)).perform(click())
        await(scenario) { it.findViewById<View>(R.id.menu_manual)?.isShown == true }
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        await(scenario) { !it.findViewById<View>(R.id.menu_manual).isShown }
        onView(withId(R.id.main_overflow_button)).perform(click())
        onView(withText(R.string.app_theme)).inRoot(isPlatformPopup()).perform(click())
        await(scenario) { !it.findViewById<View>(R.id.content).isShown }
        val systemMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val expectedDark = Configuration.UI_MODE_NIGHT_YES != systemMode
        val mode = if (expectedDark) { 2 } else { 0 }
        lateinit var host: LauncherActivity
        scenario.onActivity {
          host = it
          it.findViewById<MaterialButtonToggleGroup>(R.id.theme_modes).getChildAt(mode).performClick()
        }
        await(scenario) { it.findViewById<View>(R.id.theme_modes)?.context?.palette()?.dark == expectedDark }
        scenario.recreate()
        await(scenario) { it.findViewById<View>(R.id.theme_modes)?.isShown == true }
        scenario.onActivity {
          assertNotSame(host, it)
          val choices = it.findViewById<MaterialButtonToggleGroup>(R.id.theme_modes)
          assertEquals(choices.getChildAt(mode).id, choices.checkedButtonId)
          assertEquals(expectedDark, choices.context.palette().dark)
          it.onBackPressedDispatcher.onBackPressed()
        }
        await(scenario) { null == it.findViewById<View>(R.id.theme_toolbar) }
        scenario.onActivity {
          assertTrue(it.findViewById<View>(R.id.menu_fab).isShown)
          assertEquals(expectedDark, it.findViewById<View>(R.id.toolbar).context.palette().dark)
        }
      }
    } finally {
      context.getSharedPreferences("privacy", Context.MODE_PRIVATE).edit(commit = true) { remove("accepted") }
      prefs.edit(commit = true) { remove("night_mode") }
    }
  }

  private fun await(scenario: ActivityScenario<LauncherActivity>, ready: (LauncherActivity) -> Boolean) {
    val deadline = SystemClock.uptimeMillis() + 5_000L
    do {
      var done = false
      scenario.onActivity { done = ready(it) }
      if (done) {
        return
      }
      SystemClock.sleep(16L)
    } while (SystemClock.uptimeMillis() < deadline)
    throw AssertionError("The virtual page did not settle")
  }
}

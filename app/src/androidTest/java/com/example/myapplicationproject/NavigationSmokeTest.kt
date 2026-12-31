package com.example.myapplicationproject

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import org.junit.Test
import org.junit.runner.RunWith

/** No production records are changed. */
@RunWith(AndroidJUnit4::class)
class NavigationSmokeTest {
    init { TestPhone.allow() }

    @Test fun primaryNavigationAndSettingsLifecycleWork() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val activity=instrumentation.startActivitySync(Intent(instrumentation.targetContext,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            instrumentation.waitForIdleSync()
            // 首頁一顆「叫起床」→ 選叫自己 → 設鬧鐘
            onView(withId(R.id.homeWake)).perform(click())
            onView(withId(R.id.wakeCreateSelf)).check(matches(isDisplayed()))
            onView(withId(R.id.wakeCreateSelf)).perform(click())
            // 新版只能幫自己設時間：不再有「要叫醒誰」的選單（朋友的時間由他自己決定）
            onView(withId(R.id.wakeSave)).check(matches(isDisplayed()))
            onView(says("叫誰")).check(androidx.test.espresso.assertion.ViewAssertions.doesNotExist())
            // 設鬧鐘是單一任務頁，導覽列會收起來；返回一次只退一層
            onView(withId(R.id.paperBack)).perform(click())
            onView(withId(R.id.wakeCreateSelf)).check(matches(isDisplayed()))
            instrumentation.runOnMainSync { (activity as MainActivity).goBack() }
            instrumentation.waitForIdleSync()
            // 四個分頁：今天、朋友、紀錄、設定
            onView(withId(R.id.nav_wake)).perform(click())
            onView(withId(R.id.wakeConnectionHint)).check(matches(isDisplayed()))
            onView(withId(R.id.nav_profile)).perform(click())
            onView(withId(R.id.tvAccountTitle)).check(matches(isDisplayed()))
            onView(withId(R.id.nav_records)).perform(click())
            onView(withId(R.id.recordTiles)).check(matches(isDisplayed()))
            onView(withId(R.id.nav_home)).perform(click())
            onView(withId(R.id.tvAppHeader)).check(matches(isDisplayed()))
        } finally { instrumentation.runOnMainSync { activity.finish() } }
    }
}

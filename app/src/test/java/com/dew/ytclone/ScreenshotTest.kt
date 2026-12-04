package com.dew.ytclone

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dew.ytclone.ui.AppRoot
import com.dew.ytclone.ui.Navigator
import com.dew.ytclone.ui.theme.YTTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders real screens with live data to screenshots/ (run: ./gradlew testDebugUnitTest --tests '*ScreenshotTest*'). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h870dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun settle(seconds: Int) {
        repeat(seconds * 2) { Thread.sleep(500); rule.mainClock.advanceTimeBy(500); runCatching { rule.waitForIdle() } }
    }

    private fun shot(name: String, wait: Int = 8) {
        settle(wait)
        rule.onRoot().captureRoboImage("../screenshots/$name.png")
    }

    @Test fun screens() {
        rule.mainClock.autoAdvance = false
        rule.setContent { YTTheme { AppRoot() } }
        val nav = Navigator.last!!
        rule.mainClock.advanceTimeBy(300)
        rule.onRoot().captureRoboImage("../screenshots/00_skeleton.png")
        shot("01_home", 15)
        rule.runOnUiThread { nav.nav.navigate("subscriptions") }
        shot("01b_subscriptions", 8)
        rule.runOnUiThread { nav.nav.navigate("home") }
        rule.runOnUiThread { nav.search("cloudflare kya hai kaise use kare") }
        shot("02_search", 15)
        rule.runOnUiThread { nav.back(); nav.nav.navigate("you") }
        shot("03_you")
        rule.runOnUiThread { nav.notifications() }
        shot("04_notifications", 4)
        rule.runOnUiThread { nav.channel("UCYRIDmCOzFcgkpp1f-wWcrQ") }
        shot("05_channel", 15)
        rule.runOnUiThread { nav.settings() }
        shot("06_settings", 3)
        rule.runOnUiThread { com.dew.ytclone.player.Watch.open(com.dew.ytclone.data.model.VideoItem(id = "jNQXAC9IVRw", title = "")) }
        shot("07_watch", 20)
        rule.runOnUiThread { com.dew.ytclone.player.Watch.minimize(); nav.shorts() }
        shot("08_shorts", 15)
    }
}

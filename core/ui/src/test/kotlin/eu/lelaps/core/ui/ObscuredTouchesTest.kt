package eu.lelaps.core.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.lelaps.core.ui.components.ignoreObscuredTouches
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Security check L7: on Android 10 and 11 another app can pass a tap through its own window to a switch. */
@RunWith(AndroidJUnit4::class)
class ObscuredTouchesTest {
    @get:Rule val compose = createComposeRule()

    private fun event(
        action: Int,
        x: Float,
        y: Float,
        flags: Int,
        downTime: Long,
    ): MotionEvent {
        val props = MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_FINGER }
        val coords =
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                pressure = 1f
                size = 1f
            }
        val now = SystemClock.uptimeMillis()
        return MotionEvent.obtain(
            downTime,
            now,
            action,
            1,
            arrayOf(props),
            arrayOf(coords),
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            flags,
        )
    }

    private fun tap(
        view: View,
        x: Float,
        y: Float,
        flags: Int,
    ) {
        compose.runOnUiThread {
            val down = SystemClock.uptimeMillis()
            view.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, x, y, flags, down))
            view.dispatchTouchEvent(event(MotionEvent.ACTION_UP, x, y, flags, down))
        }
        compose.waitForIdle()
    }

    @Test
    fun `a tap through another app's window does not turn protection off`() {
        var on by mutableStateOf(true)
        lateinit var root: View
        compose.setContent {
            root = LocalView.current
            Switch(on, { on = it }, Modifier.ignoreObscuredTouches().testTag("protection"))
        }
        val center = compose.onNodeWithTag("protection").fetchSemanticsNode().boundsInRoot.center
        tap(root, center.x, center.y, MotionEvent.FLAG_WINDOW_IS_OBSCURED)
        assertTrue("an obscured tap is ignored", on)
        tap(root, center.x, center.y, 0)
        assertFalse("a normal tap works", on)
    }
}

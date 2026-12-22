package eu.lelaps.core.ui.components

import android.view.MotionEvent
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInteropFilter

/**
 * Security check L7: on Android 10 and 11 another app can draw over Lelaps and pass a tap through its window to
 * the control under it ("tapjacking"). Controls that change protection ignore such taps, like a View with
 * `filterTouchesWhenObscured`. Android 12 and later already block these taps for every app.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.ignoreObscuredTouches(): Modifier =
    pointerInteropFilter { event ->
        // True on the first touch claims the whole gesture, so the control under it never sees it.
        event.flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED != 0
    }

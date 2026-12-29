package com.hexaapps.wristscope.core.utilities

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.StateFlow

/** True while the watch shows its low-power ambient appearance. */
val LocalAmbient = staticCompositionLocalOf { false }

/**
 * Collects live measurements only while they can be seen. Ambient mode keeps the activity started,
 * so lifecycle-aware collection alone would still redraw many times a second.
 */
@Composable
fun <T> StateFlow<T>.collectWhileVisible(): State<T> {
    val ambient = LocalAmbient.current
    val owner = LocalLifecycleOwner.current
    val state = remember(this) { mutableStateOf(value) }
    LaunchedEffect(this, ambient, owner) {
        if (!ambient) owner.repeatOnLifecycle(Lifecycle.State.STARTED) { collect { state.value = it } }
    }
    return state
}

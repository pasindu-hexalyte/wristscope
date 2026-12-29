package com.hexaapps.wristscope.core.utilities

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether someone can currently see live values. Monitors slow their output down otherwise. */
class DisplayState {
    private val mutable = MutableStateFlow(false)
    val interactive: StateFlow<Boolean> = mutable.asStateFlow()
    fun setInteractive(value: Boolean) {
        mutable.value = value
    }
}

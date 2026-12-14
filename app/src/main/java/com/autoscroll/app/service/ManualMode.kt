package com.autoscroll.app.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 悬浮球（手动模式）状态 */
object ManualMode {

    data class State(
        val visible: Boolean = false,
        val scrolling: Boolean = false
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun setVisible(visible: Boolean) {
        if (visible) {
            _state.update { it.copy(visible = true) }
        } else {
            _state.value = State()
        }
    }

    fun setScrolling(scrolling: Boolean) {
        _state.update { it.copy(scrolling = scrolling) }
    }
}

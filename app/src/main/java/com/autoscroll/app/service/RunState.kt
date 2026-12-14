package com.autoscroll.app.service

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 运行状态，界面与悬浮窗都从这里读取 */
object RunState {

    data class Status(
        val running: Boolean = false,
        val paused: Boolean = false,
        val outside: Boolean = false,
        val taskIndex: Int = -1,
        val totalTasks: Int = 0,
        val taskLabel: String = "",
        val taskRemainingMs: Long = 0L,
        val nextSwipeInMs: Long = 0L,
        val message: String = ""
    )

    private val _state = MutableStateFlow(Status())
    val state: StateFlow<Status> = _state.asStateFlow()

    fun begin() {
        _state.value = Status(running = true, message = "运行中")
    }

    fun enterTask(index: Int, total: Int, label: String) {
        _state.update {
            it.copy(
                running = true,
                paused = false,
                outside = false,
                taskIndex = index,
                totalTasks = total,
                taskLabel = label,
                taskRemainingMs = 0L,
                nextSwipeInMs = 0L
            )
        }
    }

    fun setPaused(paused: Boolean) {
        _state.update { it.copy(paused = paused) }
    }

    fun setOutside(outside: Boolean) {
        _state.update { it.copy(outside = outside) }
    }

    fun tick(taskEndAt: Long, nextSwipeAt: Long) {
        val now = SystemClock.elapsedRealtime()
        _state.update {
            it.copy(
                taskRemainingMs = (taskEndAt - now).coerceAtLeast(0L),
                nextSwipeInMs = (nextSwipeAt - now).coerceAtLeast(0L)
            )
        }
    }

    fun completeTask(index: Int) {
        _state.update { it.copy(taskIndex = index, taskRemainingMs = 0L, nextSwipeInMs = 0L) }
    }

    fun allDone(message: String) {
        _state.value = Status(running = false, message = message)
    }

    fun stop(message: String) {
        _state.value = Status(running = false, message = message)
    }

    fun error(message: String) {
        _state.value = Status(running = false, message = message)
    }
}

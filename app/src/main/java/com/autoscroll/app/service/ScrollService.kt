package com.autoscroll.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.ActivityManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.autoscroll.app.MainActivity
import com.autoscroll.app.R
import com.autoscroll.app.data.ConfigStore
import com.autoscroll.app.data.PlanConfig
import com.autoscroll.app.data.TaskItem
import com.autoscroll.app.util.Format
import com.autoscroll.app.util.Humanizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * 按计划顺序执行：启动应用 -> 随机间隔滑动 -> 到时切下一个应用。
 */
class ScrollService : Service() {

    companion object {
        private const val CHANNEL_ID = "auto_scroll_run"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.autoscroll.app.action.START"
        const val ACTION_STOP = "com.autoscroll.app.action.STOP"

        fun start(context: Context) {
            val intent = Intent(context, ScrollService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScrollService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var runJob: Job? = null
    private var overlay: OverlayController? = null
    private var plan = PlanConfig()
    private var lastNotificationTime = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        scope.launch {
            RunState.state.collect { overlay?.update(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                plan = ConfigStore.load(this)
                startForegroundSafely(getString(R.string.notification_preparing))
                startRun()
            }

            ACTION_STOP -> stopRun(getString(R.string.status_manual_stopped))
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runJob?.cancel()
        runJob = null
        overlay?.hide()
        overlay = null
        if (RunState.state.value.running) {
            RunState.stop(getString(R.string.status_manual_stopped))
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun startRun() {
        if (runJob?.isActive == true) return

        if (AutoAccessibilityService.instance == null) {
            failRun(getString(R.string.err_no_accessibility))
            return
        }
        if (plan.tasks.isEmpty()) {
            failRun(getString(R.string.err_no_tasks))
            return
        }

        if (Settings.canDrawOverlays(this)) {
            overlay = OverlayController(this) { togglePause() }.also { it.show() }
        }
        RunState.begin()

        runJob = scope.launch {
            val problems = mutableListOf<String>()
            // 上一个已经打开过的应用，切换到新应用后把它结束掉，省内存
            var previousPackage: String? = null
            try {
                for ((index, task) in plan.tasks.withIndex()) {
                    if (!isActive) break
                    try {
                        if (AutoAccessibilityService.instance == null) {
                            throw IllegalStateException(getString(R.string.err_accessibility_lost))
                        }
                        RunState.enterTask(index, plan.tasks.size, task.label)
                        updateNotification(getString(R.string.notification_running_task, task.label))
                        openTaskApp(task)
                        // 确认新应用已经在前台，再把上一个应用的后台进程清掉
                        releaseApp(previousPackage)
                        previousPackage = task.packageName
                        runTask(task)
                        RunState.completeTask(index)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        // 无障碍断开就没必要继续了
                        if (AutoAccessibilityService.instance == null) throw t
                        problems += (t.message ?: getString(R.string.err_unknown))
                    }
                }
                // 计划跑完，最后一个应用也一并结束
                releaseApp(previousPackage)

                val message =
                    if (problems.isEmpty()) getString(R.string.status_all_done) else problems.first()
                RunState.allDone(message)
                updateNotification(message)
                delay(2_000)
            } catch (ce: CancellationException) {
                return@launch
            } catch (t: Throwable) {
                val message = t.message ?: getString(R.string.err_unknown)
                RunState.error(message)
                updateNotification(message)
                delay(2_000)
            }
            stopRun(RunState.state.value.message)
        }
    }

    private suspend fun CoroutineScope.runTask(task: TaskItem) {
        val baseEndAt = SystemClock.elapsedRealtime() + task.minutes.coerceAtLeast(1) * 60_000L
        // 进入应用后先像人一样看几秒再开始滑
        var nextSwipeAt = SystemClock.elapsedRealtime() + Random.nextLong(2_500L, 5_500L)
        // 暂停（手动暂停 / 切到非计划应用）期间冻结任务计时
        var holdSince = 0L
        var frozenMs = 0L

        while (isActive) {
            val accessibility = AutoAccessibilityService.instance
                ?: throw IllegalStateException(getString(R.string.err_accessibility_lost))

            val now = SystemClock.elapsedRealtime()
            val paused = RunState.state.value.paused
            val foreground = accessibility.foregroundPackage
            // 只刷计划里的应用，切到别的应用时暂停：不滑动，也不消耗任务时长
            val outside = foreground != null && foreground != task.packageName
            RunState.setOutside(outside)

            if (paused || outside) {
                if (holdSince == 0L) holdSince = now
                RunState.tick(baseEndAt + frozenMs, 0L)
                refreshNotification(baseEndAt + frozenMs)
                delay(400)
                continue
            }
            if (holdSince != 0L) {
                val held = now - holdSince
                frozenMs += held
                nextSwipeAt += held
                holdSince = 0L
            }

            val endAt = baseEndAt + frozenMs
            if (now >= endAt) break

            if (now >= nextSwipeAt) {
                swipeOnce()
                nextSwipeAt = SystemClock.elapsedRealtime() +
                    Humanizer.intervalMs(plan.minIntervalSec, plan.maxIntervalSec)
                if (Random.nextFloat() < 0.015f) {
                    // 偶尔“看入迷”，多停留一小会儿
                    delay(Random.nextLong(8_000L, 30_000L))
                }
            } else {
                RunState.tick(endAt, nextSwipeAt)
                refreshNotification(endAt)
                delay(400)
            }
        }
        RunState.setOutside(false)
        RunState.tick(baseEndAt + frozenMs, baseEndAt + frozenMs)
    }

    private fun togglePause() {
        if (!RunState.state.value.running) return
        RunState.setPaused(!RunState.state.value.paused)
        overlay?.update(RunState.state.value)
    }

    private suspend fun swipeOnce() {
        val accessibility = AutoAccessibilityService.instance ?: return
        val metrics = resources.displayMetrics
        val action = Humanizer.pickAction()
        accessibility.performSwipe(Humanizer.swipeSpec(metrics, action))
        delay(650)

        // 误入直播间时上滑不会换视频，也刷不到金币：检测到就退出来
        if (accessibility.exitLiveRoomIfNeeded()) {
            delay(900)
            accessibility.exitLiveRoomIfNeeded()
            return
        }

        if (action == Humanizer.SwipeAction.NORMAL && Random.nextFloat() < 0.08f) {
            // 偶尔快速连划两下，像遇到不感兴趣的内容
            delay(Random.nextLong(280L, 760L))
            AutoAccessibilityService.instance
                ?.performSwipe(Humanizer.swipeSpec(metrics, Humanizer.SwipeAction.NORMAL))
        }
    }

    /** 启动目标应用，并确认它真的在前台（最多重试 3 次） */
    private suspend fun openTaskApp(task: TaskItem) {
        var lastSeen = ""
        repeat(3) { attempt ->
            val current = AutoAccessibilityService.instance?.foregroundPackage
            if (current == task.packageName) {
                delay(Random.nextLong(1_000L, 2_500L))
                return
            }
            launchApp(task)
            delay(if (attempt == 0) Random.nextLong(4_000L, 7_000L) else 3_500L)
            val seen = AutoAccessibilityService.instance?.foregroundPackage ?: ""
            lastSeen = seen
            if (seen == task.packageName) return
        }
        if (lastSeen.isNotEmpty()) {
            throw IllegalStateException(getString(R.string.err_launch_failed, task.label))
        }
    }

    /**
     * 结束指定应用的后台进程以释放内存。
     * 无 root 时只能清理后台进程（部分 ROM 会忽略该请求），不会影响正在前台的应用。
     */
    private fun releaseApp(target: String?) {
        if (target.isNullOrEmpty() || target == packageName) return
        runCatching {
            val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            manager.killBackgroundProcesses(target)
        }
    }

    private fun launchApp(task: TaskItem) {
        val intent = packageManager.getLaunchIntentForPackage(task.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { startActivity(intent) }
    }

    private fun failRun(message: String) {
        RunState.error(message)
        updateNotification(message)
        overlay?.hide()
        overlay = null
        scope.launch {
            delay(2_500)
            stopRun(message)
        }
    }

    private fun stopRun(message: String) {
        runJob?.cancel()
        runJob = null
        RunState.stop(message)
        overlay?.hide()
        overlay = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun refreshNotification(taskEndAt: Long) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastNotificationTime < 2_000) return
        lastNotificationTime = now
        val label = RunState.state.value.taskLabel
        val remaining = (taskEndAt - now).coerceAtLeast(0L)
        updateNotification("$label · 剩余 ${Format.duration(remaining)}")
    }

    private fun updateNotification(text: String) {
        lastNotificationTime = SystemClock.elapsedRealtime()
        runCatching {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            manager.notify(NOTIFICATION_ID, buildNotification(text))
        }
    }

    private fun startForegroundSafely(text: String) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(text), type)
    }

    private fun buildNotification(text: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ScrollService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentIntent)
            .addAction(0, getString(R.string.stop), stopIntent)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }
}

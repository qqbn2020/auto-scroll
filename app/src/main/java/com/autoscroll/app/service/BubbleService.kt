package com.autoscroll.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.autoscroll.app.MainActivity
import com.autoscroll.app.R
import com.autoscroll.app.data.ConfigStore
import com.autoscroll.app.util.Humanizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.random.Random

/**
 * 悬浮球模式：
 * 不依赖刷视频计划，点一下悬浮球开始刷当前最前面的 App，再点一下停止，长按悬浮球关闭。
 */
class BubbleService : Service() {

    companion object {
        private const val CHANNEL_ID = "auto_scroll_bubble"
        private const val NOTIFICATION_ID = 1002

        const val ACTION_SHOW = "com.autoscroll.app.action.BUBBLE_SHOW"
        const val ACTION_HIDE = "com.autoscroll.app.action.BUBBLE_HIDE"

        fun show(context: Context) {
            val intent = Intent(context, BubbleService::class.java).setAction(ACTION_SHOW)
            ContextCompat.startForegroundService(context, intent)
        }

        fun hide(context: Context) {
            val intent = Intent(context, BubbleService::class.java).setAction(ACTION_HIDE)
            runCatching { context.startService(intent) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windowManager by lazy {
        getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    private var bubbleView: View? = null
    private var iconView: ImageView? = null
    private var scrollJob: Job? = null

    /** 桌面包名：在桌面上不滑动，避免误翻页 */
    private val homePackage: String? by lazy {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        packageManager
            .resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo
            ?.packageName
    }

    private var downRawX = 0f
    private var downRawY = 0f
    private var downAt = 0L
    private var startX = 0
    private var startY = 0
    private var dragging = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW -> {
                startForegroundSafely(getString(R.string.bubble_notification_idle))
                showBubble()
            }

            ACTION_HIDE -> closeBubble()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scrollJob?.cancel()
        scrollJob = null
        removeBubble()
        ManualMode.setVisible(false)
        scope.cancel()
        super.onDestroy()
    }

    // ---------------- 悬浮球 ----------------

    private fun showBubble() {
        if (bubbleView != null) return
        if (!Settings.canDrawOverlays(this)) {
            toast(getString(R.string.msg_need_overlay))
            stopSelf()
            return
        }

        val content = LayoutInflater.from(this).inflate(R.layout.view_bubble, null)
        val metrics = resources.displayMetrics
        val size = dp(56)
        val layoutParams = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(10)
            y = (metrics.heightPixels * 0.55f).toInt()
        }

        content.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = layoutParams.x
                    startY = layoutParams.y
                    downAt = SystemClock.elapsedRealtime()
                    dragging = false
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) dragging = true
                    if (dragging) {
                        layoutParams.x = (startX + dx).toInt().coerceIn(0, metrics.widthPixels - size)
                        layoutParams.y = (startY + dy).toInt()
                            .coerceIn(dp(24), metrics.heightPixels - size - dp(48))
                        runCatching { windowManager.updateViewLayout(view, layoutParams) }
                    }
                }

                MotionEvent.ACTION_UP -> {
                    val holdMs = SystemClock.elapsedRealtime() - downAt
                    when {
                        !dragging && holdMs >= 600L -> closeBubble()
                        !dragging -> toggleScrolling()
                    }
                }
            }
            true
        }

        val added = runCatching { windowManager.addView(content, layoutParams) }.isSuccess
        if (!added) {
            stopSelf()
            return
        }
        bubbleView = content
        iconView = content.findViewById(R.id.ivBubbleIcon)
        ManualMode.setVisible(true)
        updateBubbleLook()
    }

    private fun updateBubbleLook() {
        val scrolling = ManualMode.state.value.scrolling
        val color = ContextCompat.getColor(
            this,
            if (scrolling) R.color.bubble_active else R.color.brand_primary
        )
        bubbleView?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(dp(2), 0x59FFFFFF)
        }
        iconView?.setImageResource(
            if (scrolling) R.drawable.ic_bubble_stop else R.drawable.ic_bubble_play
        )
    }

    private fun removeBubble() {
        bubbleView?.let { runCatching { windowManager.removeView(it) } }
        bubbleView = null
        iconView = null
    }

    private fun closeBubble() {
        stopScrolling()
        removeBubble()
        ManualMode.setVisible(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------------- 滑动 ----------------

    private fun toggleScrolling() {
        if (ManualMode.state.value.scrolling) stopScrolling() else startScrolling()
    }

    private fun startScrolling() {
        if (scrollJob?.isActive == true) return
        if (AutoAccessibilityService.instance == null) {
            toast(getString(R.string.err_no_accessibility))
            return
        }

        val plan = ConfigStore.load(this)
        ManualMode.setScrolling(true)
        updateBubbleLook()
        updateNotification(getString(R.string.bubble_notification_running))

        scrollJob = scope.launch {
            var accessibilityLost = false
            while (isActive) {
                val accessibility = AutoAccessibilityService.instance
                if (accessibility == null) {
                    accessibilityLost = true
                    break
                }
                val foreground = accessibility.foregroundPackage
                val skip = foreground == null ||
                    foreground == packageName ||
                    foreground == homePackage
                if (!skip) {
                    accessibility.performSwipe(
                        Humanizer.swipeSpec(resources.displayMetrics, Humanizer.pickAction())
                    )
                    delay(650)
                    // 误入直播间时上滑不换视频，检测到就返回退出
                    if (accessibility.exitLiveRoomIfNeeded()) {
                        delay(900)
                        accessibility.exitLiveRoomIfNeeded()
                    } else if (Random.nextFloat() < 0.08f) {
                        delay(Random.nextLong(280L, 720L))
                        AutoAccessibilityService.instance?.performSwipe(
                            Humanizer.swipeSpec(
                                resources.displayMetrics,
                                Humanizer.SwipeAction.NORMAL
                            )
                        )
                    }
                }
                delay(Humanizer.intervalMs(plan.minIntervalSec, plan.maxIntervalSec))
            }
            if (accessibilityLost) {
                ManualMode.setScrolling(false)
                updateBubbleLook()
                updateNotification(getString(R.string.bubble_notification_idle))
                toast(getString(R.string.err_no_accessibility))
            }
        }
    }

    private fun stopScrolling() {
        scrollJob?.cancel()
        scrollJob = null
        ManualMode.setScrolling(false)
        updateBubbleLook()
        updateNotification(getString(R.string.bubble_notification_idle))
    }

    // ---------------- 通知 ----------------

    private fun startForegroundSafely(text: String) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(text), type)
    }

    private fun updateNotification(text: String) {
        runCatching {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            manager.notify(NOTIFICATION_ID, buildNotification(text))
        }
    }

    private fun buildNotification(text: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hideIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BubbleService::class.java).setAction(ACTION_HIDE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.manual_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentIntent)
            .addAction(0, getString(R.string.close_bubble), hideIntent)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.bubble_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.bubble_channel_desc)
                setShowBadge(false)
            }
        )
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}

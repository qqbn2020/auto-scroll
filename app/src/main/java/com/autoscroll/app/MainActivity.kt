package com.autoscroll.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.autoscroll.app.data.ConfigStore
import com.autoscroll.app.data.PlanConfig
import com.autoscroll.app.data.TaskItem
import com.autoscroll.app.service.AutoAccessibilityService
import com.autoscroll.app.service.BubbleService
import com.autoscroll.app.service.ManualMode
import com.autoscroll.app.service.RunState
import com.autoscroll.app.service.ScrollService
import com.autoscroll.app.ui.TaskAdapter
import com.autoscroll.app.util.Format
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.RangeSlider
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var plan: PlanConfig
    private lateinit var taskAdapter: TaskAdapter

    private lateinit var tvStatusTitle: TextView
    private lateinit var tvStatusDetail: TextView
    private lateinit var btnStart: MaterialButton
    private lateinit var btnManual: MaterialButton
    private lateinit var btnAddTask: MaterialButton
    private lateinit var sliderInterval: RangeSlider
    private lateinit var tvIntervalLabel: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var rvTasks: RecyclerView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvOverlayStatus: TextView
    private lateinit var tvBatteryStatus: TextView

    private val pickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val packages = result.data
                ?.getStringArrayListExtra(AppPickerActivity.EXTRA_PICKED)
                .orEmpty()
            if (packages.isEmpty()) return@registerForActivityResult
            showMinutesDialog(getString(R.string.dialog_duration_title), 30) { minutes ->
                addTasks(packages, minutes)
            }
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        plan = normalize(ConfigStore.load(this))
        ConfigStore.save(this, plan)

        bindViews()
        setupSlider()
        setupTaskList()
        setupActions()
        observeRunState()
        refreshPermissions()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
    }

    private fun bindViews() {
        tvStatusTitle = findViewById(R.id.tvStatusTitle)
        tvStatusDetail = findViewById(R.id.tvStatusDetail)
        btnStart = findViewById(R.id.btnStart)
        btnManual = findViewById(R.id.btnManual)
        btnAddTask = findViewById(R.id.btnAddTask)
        sliderInterval = findViewById(R.id.sliderInterval)
        tvIntervalLabel = findViewById(R.id.tvIntervalLabel)
        tvEmpty = findViewById(R.id.tvEmpty)
        rvTasks = findViewById(R.id.rvTasks)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        tvBatteryStatus = findViewById(R.id.tvBatteryStatus)
    }

    private fun normalize(config: PlanConfig): PlanConfig {
        val min = config.minIntervalSec.coerceIn(2, 119)
        val max = config.maxIntervalSec.coerceIn(min + 1, 120)
        return if (min == config.minIntervalSec && max == config.maxIntervalSec) {
            config
        } else {
            config.copy(minIntervalSec = min, maxIntervalSec = max)
        }
    }

    // ---------------- 随机间隔 ----------------

    private fun setupSlider() {
        sliderInterval.valueFrom = 2f
        sliderInterval.valueTo = 120f
        sliderInterval.stepSize = 1f
        sliderInterval.values = listOf(
            plan.minIntervalSec.toFloat(),
            plan.maxIntervalSec.toFloat()
        )
        updateIntervalLabel(plan.minIntervalSec, plan.maxIntervalSec)

        sliderInterval.addOnChangeListener { slider, _, fromUser ->
            if (!fromUser) return@addOnChangeListener
            val values = slider.values
            if (values.size < 2) return@addOnChangeListener
            val low = values[0].toInt()
            val high = values[1].toInt().coerceAtLeast(low + 1)
            plan = plan.copy(minIntervalSec = low, maxIntervalSec = high)
            ConfigStore.save(this, plan)
            updateIntervalLabel(low, high)
        }
    }

    private fun updateIntervalLabel(min: Int, max: Int) {
        tvIntervalLabel.text = getString(R.string.interval_label, min, max)
    }

    // ---------------- 计划列表 ----------------

    private fun setupTaskList() {
        taskAdapter = TaskAdapter(
            onEdit = { position -> editTaskMinutes(position) },
            onMoveUp = { position -> moveTask(position, position - 1) },
            onMoveDown = { position -> moveTask(position, position + 1) },
            onDelete = { position -> deleteTask(position) }
        )
        rvTasks.layoutManager = LinearLayoutManager(this)
        rvTasks.adapter = taskAdapter
        renderTasks()
    }

    private fun renderTasks() {
        taskAdapter.submit(plan.tasks)
        tvEmpty.isVisible = plan.tasks.isEmpty()
        render()
    }

    private fun editTaskMinutes(position: Int) {
        val task = plan.tasks.getOrNull(position) ?: return
        showMinutesDialog(task.label, task.minutes) { minutes ->
            val list = plan.tasks.toMutableList()
            list[position] = task.copy(minutes = minutes)
            plan = plan.copy(tasks = list)
            persist()
        }
    }

    private fun moveTask(from: Int, to: Int) {
        if (to !in plan.tasks.indices) return
        val list = plan.tasks.toMutableList()
        list.add(to, list.removeAt(from))
        plan = plan.copy(tasks = list)
        persist()
    }

    private fun deleteTask(position: Int) {
        if (position !in plan.tasks.indices) return
        val list = plan.tasks.toMutableList()
        list.removeAt(position)
        plan = plan.copy(tasks = list)
        persist()
    }

    private fun addTasks(packages: List<String>, minutes: Int) {
        val pm = packageManager
        val added = packages.mapNotNull { pkg ->
            if (plan.tasks.any { it.packageName == pkg }) return@mapNotNull null
            val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                ?: return@mapNotNull null
            TaskItem(
                packageName = pkg,
                label = pm.getApplicationLabel(info).toString(),
                minutes = minutes
            )
        }
        if (added.isEmpty()) return
        plan = plan.copy(tasks = plan.tasks + added)
        persist()
    }

    private fun persist() {
        ConfigStore.save(this, plan)
        renderTasks()
    }

    private fun showMinutesDialog(title: String, initial: Int, onConfirm: (Int) -> Unit) {
        val content = layoutInflater.inflate(R.layout.dialog_minutes, null)
        val input = content.findViewById<EditText>(R.id.etMinutes)
        input.setText(initial.toString())
        input.setSelection(input.text.length)
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(content)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val minutes = input.text.toString().toIntOrNull()?.coerceIn(1, 720) ?: initial
                onConfirm(minutes)
            }
            .show()
    }

    // ---------------- 启停 ----------------

    private fun setupActions() {
        btnStart.setOnClickListener { toggleRun() }
        btnManual.setOnClickListener { startBubble() }
        btnAddTask.setOnClickListener { openPicker() }
        findViewById<View>(R.id.rowAccessibility).setOnClickListener {
            openAccessibilitySettings()
        }
        findViewById<View>(R.id.rowOverlay).setOnClickListener {
            openOverlaySettings()
        }
        findViewById<View>(R.id.rowBattery).setOnClickListener {
            openBatterySettings()
        }
    }

    private fun toggleRun() {
        if (RunState.state.value.running) {
            ScrollService.stop(this)
            return
        }
        if (ManualMode.state.value.visible) {
            BubbleService.hide(this)
            return
        }
        if (!ensureReady()) return
        if (plan.tasks.isEmpty()) {
            BubbleService.show(this)
        } else {
            ScrollService.start(this)
        }
    }

    private fun startBubble() {
        if (!ensureReady()) return
        BubbleService.show(this)
    }

    private fun ensureReady(): Boolean {
        if (!AutoAccessibilityService.isConnected()) {
            toast(getString(R.string.err_no_accessibility))
            openAccessibilitySettings()
            return false
        }
        if (!Settings.canDrawOverlays(this)) {
            toast(getString(R.string.msg_need_overlay))
            openOverlaySettings()
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        return true
    }

    private fun openPicker() {
        val intent = Intent(this, AppPickerActivity::class.java)
            .putStringArrayListExtra(
                AppPickerActivity.EXTRA_EXCLUDE,
                ArrayList(plan.tasks.map { it.packageName })
            )
        pickerLauncher.launch(intent)
    }

    // ---------------- 运行状态 ----------------

    private fun observeRunState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { RunState.state.collect { render() } }
                launch { ManualMode.state.collect { render() } }
            }
        }
    }

    private fun render() {
        val run = RunState.state.value
        val manual = ManualMode.state.value
        when {
            run.running -> {
                tvStatusTitle.text = if (run.totalTasks > 0) {
                    "运行中 · 第 ${run.taskIndex + 1}/${run.totalTasks} 个"
                } else {
                    "运行中"
                }
                val parts = mutableListOf<String>()
                if (run.taskLabel.isNotEmpty()) parts += run.taskLabel
                if (run.taskRemainingMs > 0) {
                    parts += "剩余 " + Format.duration(run.taskRemainingMs)
                }
                if (run.nextSwipeInMs > 0) {
                    parts += "${(run.nextSwipeInMs + 999) / 1000}s 后滑动"
                }
                tvStatusDetail.text = when {
                    run.paused -> getString(R.string.status_paused_detail)
                    run.outside -> getString(R.string.status_outside_detail)
                    parts.isEmpty() -> run.message
                    else -> parts.joinToString(" · ")
                }
                btnStart.text = getString(R.string.stop)
                btnStart.backgroundTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.stop_red))
                btnManual.isVisible = false
            }

            manual.visible -> {
                tvStatusTitle.text = getString(R.string.manual_title)
                tvStatusDetail.text = getString(
                    if (manual.scrolling) {
                        R.string.manual_detail_running
                    } else {
                        R.string.manual_detail_idle
                    }
                )
                btnStart.text = getString(R.string.close_bubble)
                btnStart.backgroundTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.stop_red))
                btnManual.isVisible = false
            }

            else -> {
                tvStatusTitle.text = run.message.ifEmpty { getString(R.string.status_idle) }
                tvStatusDetail.text = getString(
                    if (plan.tasks.isEmpty()) {
                        R.string.main_idle_detail_manual
                    } else {
                        R.string.main_idle_detail
                    }
                )
                btnStart.text = getString(R.string.start)
                btnStart.backgroundTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.brand_primary))
                btnManual.isVisible = plan.tasks.isNotEmpty()
            }
        }
    }

    // ---------------- 权限 ----------------

    private fun refreshPermissions() {
        val accessibilityOn = AutoAccessibilityService.isConnected()
        tvAccessibilityStatus.text =
            getString(if (accessibilityOn) R.string.granted else R.string.not_granted)

        val overlayOn = Settings.canDrawOverlays(this)
        tvOverlayStatus.text =
            getString(if (overlayOn) R.string.granted else R.string.not_granted)

        val batteryOn = runCatching {
            val powerManager = getSystemService(PowerManager::class.java)
            powerManager?.isIgnoringBatteryOptimizations(packageName) == true
        }.getOrDefault(false)
        tvBatteryStatus.text =
            getString(if (batteryOn) R.string.granted else R.string.not_granted)
    }

    private fun openAccessibilitySettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.onFailure { toast(getString(R.string.msg_open_settings_failed)) }
    }

    private fun openOverlaySettings() {
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }.onFailure { toast(getString(R.string.msg_open_settings_failed)) }
    }

    private fun openBatterySettings() {
        val request = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName")
        )
        val started = runCatching { startActivity(request) }.isSuccess
        if (!started) {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }.onFailure { toast(getString(R.string.msg_open_settings_failed)) }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}

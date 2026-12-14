package com.autoscroll.app

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.autoscroll.app.ui.AppPickAdapter
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppPickerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PICKED = "picked"
        const val EXTRA_EXCLUDE = "exclude"
    }

    private lateinit var adapter: AppPickAdapter
    private lateinit var tvLoading: TextView
    private lateinit var btnConfirm: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_picker)

        val exclude = intent.getStringArrayListExtra(EXTRA_EXCLUDE) ?: arrayListOf()

        tvLoading = findViewById(R.id.tvLoading)
        btnConfirm = findViewById(R.id.btnConfirm)
        val etSearch = findViewById<EditText>(R.id.etSearch)
        val recyclerView = findViewById<RecyclerView>(R.id.rvApps)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        adapter = AppPickAdapter { count ->
            btnConfirm.isEnabled = count > 0
            btnConfirm.text = if (count > 0) {
                getString(R.string.picker_confirm_count, count)
            } else {
                getString(R.string.picker_confirm)
            }
        }
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        etSearch.doAfterTextChanged { adapter.setQuery(it?.toString().orEmpty()) }

        btnConfirm.setOnClickListener {
            val data = Intent().putStringArrayListExtra(EXTRA_PICKED, adapter.selectedPackages())
            setResult(RESULT_OK, data)
            finish()
        }

        loadApps(exclude)
    }

    private fun loadApps(exclude: List<String>) {
        lifecycleScope.launch {
            val entries = withContext(Dispatchers.IO) {
                val pm = packageManager
                val launcherIntent = Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                @Suppress("DEPRECATION")
                val resolved = pm.queryIntentActivities(launcherIntent, 0)
                resolved.asSequence()
                    .mapNotNull { it.activityInfo?.applicationInfo }
                    .distinctBy { it.packageName }
                    .filter { it.packageName != packageName && it.packageName !in exclude }
                    .map {
                        AppPickAdapter.Entry(
                            packageName = it.packageName,
                            label = runCatching { pm.getApplicationLabel(it).toString() }
                                .getOrDefault(it.packageName)
                        )
                    }
                    .sortedBy { it.label.lowercase() }
                    .toList()
            }
            tvLoading.isVisible = entries.isEmpty()
            tvLoading.text = getString(R.string.picker_empty)
            adapter.submit(entries)
        }
    }
}

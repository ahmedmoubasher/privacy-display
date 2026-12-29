package com.privacydisplay
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.concurrent.Executors
class PerAppActivity : Activity() {
    private data class AppEntry(
        val label: String,
        val packageName: String,
        val icon: Drawable
    )
    private lateinit var perAppRoot: View
    private lateinit var btnBack: Button
    private lateinit var tvSelectedCount: TextView
    private lateinit var bannerUsageAccess: View
    private lateinit var btnGrantUsage: Button
    private lateinit var etSearch: EditText
    private lateinit var btnSelectAll: Button
    private lateinit var btnClearAll: Button
    private lateinit var listApps: ListView
    private lateinit var progressLoading: ProgressBar
    private lateinit var tvEmpty: TextView
    private val executor = Executors.newSingleThreadExecutor()
    private val allApps = mutableListOf<AppEntry>()
    private val filteredApps = mutableListOf<AppEntry>()
    private val selectedPackages = mutableSetOf<String>()
    private lateinit var adapter: AppListAdapter
    private var hiddenForSystemDialog = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_per_app)
        bindViews()
        applyEdgeToEdgeInsets()
        selectedPackages.addAll(Prefs.getSelectedPackages(this))
        adapter = AppListAdapter()
        listApps.adapter = adapter
        setupListeners()
        updateSelectedCount()
        updateUsageBanner()
        loadLaunchableApps()
    }
    override fun onResume() {
        super.onResume()
        if (hiddenForSystemDialog) {
            hiddenForSystemDialog = false
            OverlayService.setPermissionDialogShowing(this, false)
        }
        updateUsageBanner()
    }
    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
    private fun bindViews() {
        perAppRoot = findViewById(R.id.perAppRoot)
        btnBack = findViewById(R.id.btnBack)
        tvSelectedCount = findViewById(R.id.tvSelectedCount)
        bannerUsageAccess = findViewById(R.id.bannerUsageAccess)
        btnGrantUsage = findViewById(R.id.btnGrantUsage)
        etSearch = findViewById(R.id.etSearch)
        btnSelectAll = findViewById(R.id.btnSelectAll)
        btnClearAll = findViewById(R.id.btnClearAll)
        listApps = findViewById(R.id.listApps)
        progressLoading = findViewById(R.id.progressLoading)
        tvEmpty = findViewById(R.id.tvEmpty)
    }
    private fun applyEdgeToEdgeInsets() {
        val basePad = (16 * resources.displayMetrics.density).toInt()
        perAppRoot.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sysBars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                view.setPadding(
                    basePad + sysBars.left,
                    basePad + sysBars.top,
                    basePad + sysBars.right,
                    basePad + sysBars.bottom
                )
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    basePad + insets.systemWindowInsetLeft,
                    basePad + insets.systemWindowInsetTop,
                    basePad + insets.systemWindowInsetRight,
                    basePad + insets.systemWindowInsetBottom
                )
            }
            insets
        }
    }
    private fun setupListeners() {
        btnBack.setOnClickListener { finish() }
        btnGrantUsage.setOnClickListener {
            hiddenForSystemDialog = true
            OverlayService.setPermissionDialogShowing(this, true)
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                hiddenForSystemDialog = false
                OverlayService.setPermissionDialogShowing(this, false)
                Toast.makeText(this, R.string.toast_settings_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                applyFilter(s?.toString().orEmpty())
            }
        })
        btnSelectAll.setOnClickListener {
            filteredApps.forEach { selectedPackages.add(it.packageName) }
            persistSelection()
            adapter.notifyDataSetChanged()
        }
        btnClearAll.setOnClickListener {
            filteredApps.forEach { selectedPackages.remove(it.packageName) }
            persistSelection()
            adapter.notifyDataSetChanged()
        }
        listApps.setOnItemClickListener { _, _, position, _ ->
            val app = filteredApps.getOrNull(position) ?: return@setOnItemClickListener
            if (selectedPackages.contains(app.packageName)) {
                selectedPackages.remove(app.packageName)
            } else {
                selectedPackages.add(app.packageName)
            }
            persistSelection()
            adapter.notifyDataSetChanged()
        }
    }
    private fun updateUsageBanner() {
        bannerUsageAccess.visibility = if (UsageAccessHelper.hasUsageStatsPermission(this)) {
            View.GONE
        } else {
            View.VISIBLE
        }
    }
    private fun updateSelectedCount() {
        tvSelectedCount.text = getString(R.string.per_app_count, selectedPackages.size)
    }
    private fun persistSelection() {
        Prefs.setSelectedPackages(this, selectedPackages)
        updateSelectedCount()
        if (Prefs.isPerAppEnabled(this)) {
            OverlayService.refreshPerAppMode(this)
        }
    }
    private fun loadLaunchableApps() {
        progressLoading.visibility = View.VISIBLE
        tvEmpty.visibility = View.GONE
        executor.execute {
            val pm = packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolvedList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    launcherIntent,
                    PackageManager.ResolveInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
            val seen = HashSet<String>()
            val entries = ArrayList<AppEntry>(resolvedList.size)
            for (info in resolvedList) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == packageName || !seen.add(pkg)) continue
                val label = info.loadLabel(pm).toString().ifBlank { pkg }
                val icon = info.loadIcon(pm)
                entries.add(AppEntry(label = label, packageName = pkg, icon = icon))
            }
            entries.sortBy { it.label.lowercase(Locale.getDefault()) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                allApps.clear()
                allApps.addAll(entries)
                progressLoading.visibility = View.GONE
                applyFilter(etSearch.text?.toString().orEmpty())
            }
        }
    }
    private fun applyFilter(rawQuery: String) {
        val query = rawQuery.trim().lowercase(Locale.getDefault())
        filteredApps.clear()
        if (query.isEmpty()) {
            filteredApps.addAll(allApps)
        } else {
            allApps.filterTo(filteredApps) {
                it.label.lowercase(Locale.getDefault()).contains(query) ||
                    it.packageName.lowercase(Locale.getDefault()).contains(query)
            }
        }
        adapter.notifyDataSetChanged()
        tvEmpty.visibility = if (progressLoading.visibility != View.VISIBLE && filteredApps.isEmpty()) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }
    private class ViewHolder(view: View) {
        val icon: ImageView = view.findViewById(R.id.ivAppIcon)
        val name: TextView = view.findViewById(R.id.tvAppName)
        val pkg: TextView = view.findViewById(R.id.tvPackageName)
        val check: CheckBox = view.findViewById(R.id.cbAppSelected)
    }
    private inner class AppListAdapter : BaseAdapter() {
        private val inflater: LayoutInflater = LayoutInflater.from(this@PerAppActivity)
        override fun getCount(): Int = filteredApps.size
        override fun getItem(position: Int): AppEntry = filteredApps[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view: View
            val holder: ViewHolder
            if (convertView == null) {
                view = inflater.inflate(R.layout.item_app_checkbox, parent, false)
                holder = ViewHolder(view)
                view.tag = holder
            } else {
                view = convertView
                holder = view.tag as ViewHolder
            }
            val item = filteredApps[position]
            holder.icon.setImageDrawable(item.icon)
            holder.name.text = item.label
            holder.pkg.text = item.packageName
            holder.check.isChecked = selectedPackages.contains(item.packageName)
            return view
        }
    }
}

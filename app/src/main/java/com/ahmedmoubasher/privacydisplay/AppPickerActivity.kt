package com.ahmedmoubasher.privacydisplay

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/**
 * Lists launchable apps so the user can pick which ones get the overlay in per-app mode.
 */
class AppPickerActivity : Activity() {

    private lateinit var prefs: Prefs
    private val items = ArrayList<Pair<String, String>>()
    private val adapter = AppAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        val listView = ListView(this)
        listView.adapter = adapter
        listView.setOnItemClickListener { _, _, position, _ ->
            val pkg = items[position].first
            prefs.setPackageSelected(pkg, !prefs.selectedPackages.contains(pkg))
            adapter.notifyDataSetChanged()
        }
        setContentView(listView)

        Thread {
            val loaded = loadApps()
            runOnUiThread {
                items.clear()
                items.addAll(loaded)
                adapter.notifyDataSetChanged()
            }
        }.start()
    }

    override fun onPause() {
        super.onPause()
        OverlayService.refresh(this)
    }

    private fun loadApps(): List<Pair<String, String>> {
        val manager = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = manager.queryIntentActivities(intent, 0)
        val map = LinkedHashMap<String, String>()
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == packageName) continue
            if (map.containsKey(pkg)) continue
            val label = try {
                info.loadLabel(manager).toString()
            } catch (t: Throwable) {
                pkg
            }
            map[pkg] = label
        }
        return map.entries.sortedBy { it.value.lowercase() }.map { it.key to it.value }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private inner class AppAdapter : BaseAdapter() {
        override fun getCount(): Int = items.size

        override fun getItem(position: Int): Any = items[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val pkg = items[position].first
            val row = LinearLayout(this@AppPickerActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(16), dp(10), dp(16), dp(10))
            }
            val check = CheckBox(this@AppPickerActivity).apply {
                isChecked = prefs.selectedPackages.contains(pkg)
                isClickable = false
                isFocusable = false
            }
            val label = TextView(this@AppPickerActivity).apply {
                text = items[position].second + "\n" + pkg
                textSize = 15f
                setPadding(dp(8), 0, 0, 0)
            }
            row.addView(check)
            row.addView(label)
            return row
        }
    }
}

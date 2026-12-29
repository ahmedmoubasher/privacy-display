package com.ahmedmoubasher.privacydisplay

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var statusText: TextView
    private lateinit var enableSwitch: Switch
    private lateinit var dimLabel: TextView
    private lateinit var densityLabel: TextView
    private lateinit var perAppSwitch: Switch
    private lateinit var autoStartSwitch: Switch
    private lateinit var usageStatus: TextView
    private var syncing = false

    private val patternNames = arrayOf("بدون نقشة", "شبكة", "نقط", "خطوط قطرية", "سداسي")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(buildUi())
        askNotificationPermission()
    }

    override fun onResume() {
        super.onResume()
        prefs.uiVisible = true
        OverlayService.setUiVisible(this, true)
        refreshState()
    }

    override fun onPause() {
        prefs.uiVisible = false
        OverlayService.setUiVisible(this, false)
        super.onPause()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun heading(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 18f
        setPadding(0, dp(18), 0, dp(6))
    }

    private fun caption(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setPadding(0, dp(4), 0, dp(8))
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(32))
        }

        root.addView(TextView(this).apply {
            text = "Privacy Display"
            textSize = 24f
        })
        root.addView(caption("طبقة تعتيم بنقشة فوق الشاشة تمنع اللي قاعد جنبك من قراءة المحتوى. اللمس بيفضل شغال عادي."))

        statusText = caption("")
        root.addView(statusText)

        root.addView(Button(this).apply {
            text = "صلاحية الرسم فوق التطبيقات"
            setOnClickListener { openOverlaySettings() }
        })

        enableSwitch = Switch(this).apply {
            text = "تشغيل الطبقة"
            setOnCheckedChangeListener { _, checked ->
                if (syncing) return@setOnCheckedChangeListener
                if (checked) startOverlay() else stopOverlay()
            }
        }
        root.addView(enableSwitch)

        root.addView(heading("قوة التعتيم"))
        dimLabel = caption("")
        root.addView(dimLabel)
        root.addView(SeekBar(this).apply {
            max = 70
            progress = prefs.dimPercent
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    prefs.dimPercent = value
                    updateLabels()
                    OverlayService.refresh(this@MainActivity)
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })

        root.addView(heading("النقشة"))
        root.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, patternNames)
            setSelection(prefs.pattern)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    prefs.pattern = position
                    OverlayService.refresh(this@MainActivity)
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        })

        root.addView(heading("كثافة النقشة"))
        densityLabel = caption("")
        root.addView(densityLabel)
        root.addView(SeekBar(this).apply {
            max = 9
            progress = prefs.density - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    prefs.density = value + 1
                    updateLabels()
                    OverlayService.refresh(this@MainActivity)
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })

        root.addView(heading("وضع لكل تطبيق"))
        root.addView(caption("لما يتفعّل، الطبقة تشتغل بس فوق التطبيقات اللي تختارها، وتقف لما تخرج منها. محتاج صلاحية الوصول للاستخدام."))
        perAppSwitch = Switch(this).apply {
            text = "شغّل وضع لكل تطبيق"
            isChecked = prefs.perAppEnabled
            setOnCheckedChangeListener { _, checked ->
                prefs.perAppEnabled = checked
                OverlayService.refresh(this@MainActivity)
            }
        }
        root.addView(perAppSwitch)

        usageStatus = caption("")
        root.addView(usageStatus)

        root.addView(Button(this).apply {
            text = "صلاحية الوصول للاستخدام"
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                } catch (t: Throwable) {
                    toast("مش قادر أفتح الإعدادات")
                }
            }
        })
        root.addView(Button(this).apply {
            text = "اختيار التطبيقات"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, AppPickerActivity::class.java))
            }
        })

        root.addView(heading("التشغيل التلقائي"))
        autoStartSwitch = Switch(this).apply {
            text = "شغّل الطبقة بعد إعادة تشغيل الموبايل"
            isChecked = prefs.autoStart
            setOnCheckedChangeListener { _, checked -> prefs.autoStart = checked }
        }
        root.addView(autoStartSwitch)

        root.addView(caption("مفيش إنترنت ولا إعلانات ولا تتبع. كل الإعدادات محفوظة على الجهاز بس."))

        val scroll = ScrollView(this)
        scroll.addView(root)
        return scroll
    }

    private fun updateLabels() {
        dimLabel.text = "التعتيم: ${prefs.dimPercent}%"
        densityLabel.text = "الكثافة: ${prefs.density} / 10"
    }

    private fun refreshState() {
        syncing = true
        enableSwitch.isChecked = prefs.enabled
        syncing = false
        perAppSwitch.isChecked = prefs.perAppEnabled
        autoStartSwitch.isChecked = prefs.autoStart
        updateLabels()

        val overlayGranted = Settings.canDrawOverlays(this)
        val usageGranted = hasUsageAccess()
        statusText.text = if (overlayGranted) {
            "صلاحية الطبقة: ممنوحة"
        } else {
            "صلاحية الطبقة: مش ممنوحة"
        }
        usageStatus.text = if (usageGranted) {
            "صلاحية الاستخدام: ممنوحة"
        } else {
            "صلاحية الاستخدام: مش ممنوحة"
        }
    }

    private fun startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            toast("لازم تمنح صلاحية الرسم فوق التطبيقات الأول")
            refreshState()
            openOverlaySettings()
            return
        }
        prefs.enabled = true
        OverlayService.start(this)
    }

    private fun stopOverlay() {
        prefs.enabled = false
        OverlayService.stop(this)
    }

    private fun openOverlaySettings() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (t: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (t2: Throwable) {
                toast("مش قادر أفتح الإعدادات")
            }
        }
    }

    private fun hasUsageAccess(): Boolean {
        return try {
            val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (t: Throwable) {
            false
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}

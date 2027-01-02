package org.wddp.server

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private val client = WddpClient()

    // Views - Header & Navigation
    private lateinit var chipToolbarStatus: Chip
    private lateinit var tabLayout: TabLayout

    // Tab Views
    private lateinit var tabViewControl: View
    private lateinit var tabViewKeys: View
    private lateinit var tabViewSearch: View
    private lateinit var tabViewSettings: View

    // Control Tab Views
    private lateinit var tvServerTitle: TextView
    private lateinit var tvServerSubtitle: TextView
    private lateinit var switchServerPower: MaterialSwitch
    private lateinit var tvUptimeStat: TextView
    private lateinit var tvMemoryStat: TextView
    private lateinit var tvProvidersStat: TextView
    private lateinit var cardBattery: MaterialCardView
    private lateinit var tvBatteryDesc: TextView
    private lateinit var btnExemptBattery: MaterialButton
    private lateinit var btnOpenWeb: MaterialButton
    private lateinit var btnCopyAddress: MaterialButton

    // Keys Tab Views
    private lateinit var etKeyLabel: TextInputEditText
    private lateinit var btnGenerateKey: MaterialButton
    private lateinit var layoutKeysContainer: LinearLayout

    // Search Tab Views
    private lateinit var etSearchQuery: TextInputEditText
    private lateinit var chipEbook: Chip
    private lateinit var chipAudiobook: Chip
    private lateinit var btnDoSearch: MaterialButton
    private lateinit var layoutSearchResults: LinearLayout

    // Settings Tab Views
    private lateinit var etSettingsPort: TextInputEditText
    private lateinit var rgAccessMode: RadioGroup
    private lateinit var rbPrivate: RadioButton
    private lateinit var rbFamily: RadioButton
    private lateinit var rbPublic: RadioButton
    private lateinit var btnSaveSettings: MaterialButton

    private var isUpdatingSwitch = false
    private var pollJob: Job? = null

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateServerStatus()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initViews()
        setupTabs()
        setupListeners()

        val filter = IntentFilter(WddpService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stateReceiver, filter)
        }
    }

    override fun onDestroy() {
        unregisterReceiver(stateReceiver)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        updateBatteryOptimizationStatus()
        updateServerStatus()

        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(2500)
                if (WddpService.isRunning) {
                    updateServerStatus()
                }
            }
        }
    }

    override fun onPause() {
        pollJob?.cancel()
        pollJob = null
        super.onPause()
    }

    private fun initViews() {
        chipToolbarStatus = findViewById(R.id.chipToolbarStatus)
        tabLayout = findViewById(R.id.tabLayout)

        tabViewControl = findViewById(R.id.tabViewControl)
        tabViewKeys = findViewById(R.id.tabViewKeys)
        tabViewSearch = findViewById(R.id.tabViewSearch)
        tabViewSettings = findViewById(R.id.tabViewSettings)

        tvServerTitle = findViewById(R.id.tvServerTitle)
        tvServerSubtitle = findViewById(R.id.tvServerSubtitle)
        switchServerPower = findViewById(R.id.switchServerPower)
        tvUptimeStat = findViewById(R.id.tvUptimeStat)
        tvMemoryStat = findViewById(R.id.tvMemoryStat)
        tvProvidersStat = findViewById(R.id.tvProvidersStat)
        cardBattery = findViewById(R.id.cardBattery)
        tvBatteryDesc = findViewById(R.id.tvBatteryDesc)
        btnExemptBattery = findViewById(R.id.btnExemptBattery)
        btnOpenWeb = findViewById(R.id.btnOpenWeb)
        btnCopyAddress = findViewById(R.id.btnCopyAddress)

        etKeyLabel = findViewById(R.id.etKeyLabel)
        btnGenerateKey = findViewById(R.id.btnGenerateKey)
        layoutKeysContainer = findViewById(R.id.layoutKeysContainer)

        etSearchQuery = findViewById(R.id.etSearchQuery)
        chipEbook = findViewById(R.id.chipEbook)
        chipAudiobook = findViewById(R.id.chipAudiobook)
        btnDoSearch = findViewById(R.id.btnDoSearch)
        layoutSearchResults = findViewById(R.id.layoutSearchResults)

        etSettingsPort = findViewById(R.id.etSettingsPort)
        rgAccessMode = findViewById(R.id.rgAccessMode)
        rbPrivate = findViewById(R.id.rbPrivate)
        rbFamily = findViewById(R.id.rbFamily)
        rbPublic = findViewById(R.id.rbPublic)
        btnSaveSettings = findViewById(R.id.btnSaveSettings)
    }

    private fun setupTabs() {
        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                tabViewControl.visibility = View.GONE
                tabViewKeys.visibility = View.GONE
                tabViewSearch.visibility = View.GONE
                tabViewSettings.visibility = View.GONE

                when (tab?.position) {
                    0 -> tabViewControl.visibility = View.VISIBLE
                    1 -> {
                        tabViewKeys.visibility = View.VISIBLE
                        loadApiKeysList()
                    }
                    2 -> tabViewSearch.visibility = View.VISIBLE
                    3 -> {
                        tabViewSettings.visibility = View.VISIBLE
                        loadSettingsData()
                    }
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun setupListeners() {
        switchServerPower.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingSwitch) {
                toggleServerPower(isChecked)
            }
        }

        btnExemptBattery.setOnClickListener {
            requestBatteryExemption()
        }

        btnOpenWeb.setOnClickListener {
            val port = WddpService.activePort
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:$port/"))
            startActivity(browserIntent)
        }

        btnCopyAddress.setOnClickListener {
            val port = WddpService.activePort
            val url = "http://127.0.0.1:$port"
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("WDDP Address", url))
            Toast.makeText(this, "Copied $url to clipboard", Toast.LENGTH_SHORT).show()
        }

        btnGenerateKey.setOnClickListener {
            generateApiKey()
        }

        btnDoSearch.setOnClickListener {
            executeSearch()
        }

        btnSaveSettings.setOnClickListener {
            saveSettings()
        }
    }

    private fun updateBatteryOptimizationStatus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val isIgnored = pm.isIgnoringBatteryOptimizations(packageName)
            if (isIgnored) {
                tvBatteryDesc.text = "Exempt from Android Doze. Daemon will run uninterrupted."
                tvBatteryDesc.setTextColor(ContextCompat.getColor(this, R.color.success))
                btnExemptBattery.text = "Protected from Android Doze"
                btnExemptBattery.isEnabled = false
            } else {
                tvBatteryDesc.text = "Unprotected. The Android OS may kill the server in the background."
                tvBatteryDesc.setTextColor(ContextCompat.getColor(this, R.color.warning))
                btnExemptBattery.text = "Exempt from Battery Optimization"
                btnExemptBattery.isEnabled = true
            }
        } else {
            tvBatteryDesc.text = "Background execution protected."
            btnExemptBattery.visibility = View.GONE
        }
    }

    private fun requestBatteryExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (e: Exception) {
                try {
                    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(this, "Could not open battery settings", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun toggleServerPower(enable: Boolean) {
        val portStr = etSettingsPort.text.toString().trim()
        val port = portStr.toIntOrNull() ?: WddpService.DEFAULT_PORT

        if (enable) {
            val intent = Intent(this, WddpService::class.java).apply {
                action = WddpService.ACTION_START
                putExtra(WddpService.EXTRA_PORT, port)
            }
            ContextCompat.startForegroundService(this, intent)
        } else {
            val intent = Intent(this, WddpService::class.java).apply {
                action = WddpService.ACTION_STOP
            }
            startService(intent)
        }
        updateServerStatus()
    }

    private fun updateServerStatus() {
        isUpdatingSwitch = true
        val isRunning = WddpService.isRunning
        val port = WddpService.activePort

        switchServerPower.isChecked = isRunning

        if (isRunning) {
            chipToolbarStatus.text = "Online :$port"
            chipToolbarStatus.setTextColor(ContextCompat.getColor(this, R.color.success))
            chipToolbarStatus.setChipBackgroundColorResource(R.color.success_bg)
            chipToolbarStatus.setChipStrokeColorResource(R.color.success_border)

            tvServerTitle.text = "Discovery Engine Active"
            tvServerSubtitle.text = "Listening on 127.0.0.1:$port"

            btnOpenWeb.isEnabled = true
            btnCopyAddress.isEnabled = true

            scope.launch {
                val res = client.getStatus()
                res.onSuccess { jsonStr ->
                    try {
                        val json = JSONObject(jsonStr)
                        val uptime = json.optLong("uptime_seconds", 0)
                        val mem = json.optDouble("memory_mb", 0.0)
                        val provs = json.optJSONObject("providers")?.length() ?: 13

                        tvUptimeStat.text = formatUptime(uptime)
                        tvMemoryStat.text = String.format("%.1f MB", mem)
                        tvProvidersStat.text = "$provs Online"
                    } catch (_: Exception) {}
                }
            }
        } else {
            chipToolbarStatus.text = "Offline"
            chipToolbarStatus.setTextColor(ContextCompat.getColor(this, R.color.danger))
            chipToolbarStatus.setChipBackgroundColorResource(R.color.danger_bg)
            chipToolbarStatus.setChipStrokeColorResource(R.color.danger_border)

            tvServerTitle.text = "Discovery Engine Stopped"
            tvServerSubtitle.text = "Toggle switch above to start daemon"

            tvUptimeStat.text = "0s"
            tvMemoryStat.text = "0.0 MB"
            tvProvidersStat.text = "Offline"

            btnOpenWeb.isEnabled = false
            btnCopyAddress.isEnabled = false
        }
        isUpdatingSwitch = false
    }

    private fun formatUptime(seconds: Long): String {
        return if (seconds < 60) "${seconds}s"
        else if (seconds < 3600) "${seconds / 60}m ${seconds % 60}s"
        else "${seconds / 3600}h ${(seconds % 3600) / 60}m"
    }

    private fun generateApiKey() {
        val label = etKeyLabel.text.toString().trim()
        if (label.isEmpty()) {
            Toast.makeText(this, "Please enter an application label", Toast.LENGTH_SHORT).show()
            return
        }

        btnGenerateKey.isEnabled = false
        btnGenerateKey.text = "Generating..."

        scope.launch {
            val result = client.createApiKey(label)
            btnGenerateKey.isEnabled = true
            btnGenerateKey.text = "Generate Key"

            result.onSuccess { pair ->
                etKeyLabel.setText("")
                val (_, key) = pair

                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle("API Key Generated")
                    .setMessage("Secret Key:\n\n$key\n\nCopy this key now. It will not be shown again.")
                    .setPositiveButton("Copy to Clipboard") { _, _ ->
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("WDDP API Key", key))
                        Toast.makeText(this@MainActivity, "Key copied to clipboard", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Dismiss", null)
                    .show()

                loadApiKeysList()
            }.onFailure { err ->
                Toast.makeText(this@MainActivity, "Failed: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun loadApiKeysList() {
        scope.launch {
            val res = client.listApiKeys()
            layoutKeysContainer.removeAllViews()
            res.onSuccess { jsonStr ->
                try {
                    val arr = JSONArray(jsonStr)
                    if (arr.length() == 0) {
                        val empty = TextView(this@MainActivity).apply {
                            text = "No active API keys created yet."
                            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                            textSize = 13f
                            setPadding(0, 16, 0, 16)
                        }
                        layoutKeysContainer.addView(empty)
                        return@onSuccess
                    }

                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val id = obj.getString("id")
                        val label = obj.getString("label")
                        val createdAt = obj.optString("created_at", "")

                        val card = MaterialCardView(this@MainActivity).apply {
                            radius = dpToPx(12f)
                            strokeWidth = dpToPx(1f).toInt()
                            setStrokeColor(ContextCompat.getColor(this@MainActivity, R.color.surface_card_stroke))
                            setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.surface_card))
                            val lp = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply {
                                setMargins(0, 0, 0, dpToPx(10f).toInt())
                            }
                            layoutParams = lp
                        }

                        val row = LinearLayout(this@MainActivity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(dpToPx(16f).toInt(), dpToPx(12f).toInt(), dpToPx(16f).toInt(), dpToPx(12f).toInt())
                        }

                        val infoCol = LinearLayout(this@MainActivity).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        }

                        val titleView = TextView(this@MainActivity).apply {
                            text = label
                            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                            textSize = 14f
                            setTypeface(null, Typeface.BOLD)
                        }
                        infoCol.addView(titleView)

                        val subView = TextView(this@MainActivity).apply {
                            text = if (createdAt.isNotEmpty()) "$id • $createdAt" else id
                            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                            textSize = 11f
                        }
                        infoCol.addView(subView)

                        row.addView(infoCol)

                        val revokeBtn = MaterialButton(this@MainActivity, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                            text = "Revoke"
                            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.danger))
                            setOnClickListener {
                                revokeKey(id)
                            }
                        }
                        row.addView(revokeBtn)

                        card.addView(row)
                        layoutKeysContainer.addView(card)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun revokeKey(id: String) {
        scope.launch {
            val res = client.revokeApiKey(id)
            res.onSuccess {
                Toast.makeText(this@MainActivity, "API Key Revoked", Toast.LENGTH_SHORT).show()
                loadApiKeysList()
            }.onFailure {
                Toast.makeText(this@MainActivity, "Revocation failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun executeSearch() {
        val q = etSearchQuery.text.toString().trim()
        if (q.isEmpty()) return

        val media = if (chipAudiobook.isChecked) "audiobook" else "ebook"

        btnDoSearch.isEnabled = false
        btnDoSearch.text = "Searching..."
        layoutSearchResults.removeAllViews()

        scope.launch {
            val res = client.search(q, media)
            btnDoSearch.isEnabled = true
            btnDoSearch.text = "Search"

            res.onSuccess { jsonStr ->
                try {
                    val root = JSONObject(jsonStr)
                    val results = root.getJSONArray("results")
                    if (results.length() == 0) {
                        val noRes = TextView(this@MainActivity).apply {
                            text = "No results found across providers."
                            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                            setPadding(0, 16, 0, 16)
                        }
                        layoutSearchResults.addView(noRes)
                        return@onSuccess
                    }

                    for (i in 0 until results.length()) {
                        val item = results.getJSONObject(i)
                        val m = item.getJSONObject("metadata")
                        val title = m.getString("title")
                        val author = m.optString("author", "Unknown Author")
                        val format = m.optString("format", "unknown")
                        val provName = item.getJSONObject("provider").getString("name")
                        val hasMagnet = item.optJSONObject("availability")?.optBoolean("magnet", false) ?: false
                        val itemId = item.getString("id")

                        val card = MaterialCardView(this@MainActivity).apply {
                            radius = dpToPx(14f)
                            strokeWidth = dpToPx(1f).toInt()
                            setStrokeColor(ContextCompat.getColor(this@MainActivity, R.color.surface_card_stroke))
                            setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.surface_card))
                            val lp = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply {
                                setMargins(0, 0, 0, dpToPx(12f).toInt())
                            }
                            layoutParams = lp
                        }

                        val inner = LinearLayout(this@MainActivity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dpToPx(16f).toInt(), dpToPx(14f).toInt(), dpToPx(16f).toInt(), dpToPx(14f).toInt())
                        }

                        val tView = TextView(this@MainActivity).apply {
                            text = title
                            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                            textSize = 15f
                            setTypeface(null, Typeface.BOLD)
                        }
                        inner.addView(tView)

                        val subView = TextView(this@MainActivity).apply {
                            text = "$author • $format • $provName"
                            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                            textSize = 12f
                            setPadding(0, dpToPx(4f).toInt(), 0, dpToPx(8f).toInt())
                        }
                        inner.addView(subView)

                        if (hasMagnet) {
                            val magnetBtn = MaterialButton(this@MainActivity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                                text = "Copy Magnet Link"
                                textSize = 11f
                                setOnClickListener {
                                    copyMagnet(itemId)
                                }
                            }
                            inner.addView(magnetBtn)
                        }

                        card.addView(inner)
                        layoutSearchResults.addView(card)
                    }
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Parsing failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }.onFailure {
                Toast.makeText(this@MainActivity, "Search error: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun copyMagnet(id: String) {
        scope.launch {
            try {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Magnet URI", "magnet:?xt=urn:btih:$id"))
                Toast.makeText(this@MainActivity, "Magnet copied to clipboard", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {}
        }
    }

    private fun loadSettingsData() {
        scope.launch {
            val res = client.getSettings()
            res.onSuccess { jsonStr ->
                try {
                    val s = JSONObject(jsonStr)
                    val mode = s.optString("access_mode", "private")
                    when (mode) {
                        "family" -> rbFamily.isChecked = true
                        "public" -> rbPublic.isChecked = true
                        else -> rbPrivate.isChecked = true
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun saveSettings() {
        val mode = when {
            rbFamily.isChecked -> "family"
            rbPublic.isChecked -> "public"
            else -> "private"
        }

        btnSaveSettings.isEnabled = false
        btnSaveSettings.text = "Saving..."

        scope.launch {
            val res = client.updateSettings(mode)
            btnSaveSettings.isEnabled = true
            btnSaveSettings.text = "Save & Apply Settings"

            res.onSuccess {
                Toast.makeText(this@MainActivity, "Settings updated successfully!", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(this@MainActivity, "Save failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun dpToPx(dp: Float): Float = dp * resources.displayMetrics.density
}

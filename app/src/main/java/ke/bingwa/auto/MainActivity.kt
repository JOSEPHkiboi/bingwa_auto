package ke.bingwa.auto

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.telephony.SubscriptionInfo
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import ke.bingwa.auto.config.AppConfig
import ke.bingwa.auto.config.CrashLogger
import ke.bingwa.auto.data.AppDatabase
import ke.bingwa.auto.ussd.SimHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var etTill: EditText
    private lateinit var spinnerSim: Spinner
    private lateinit var switchLogger: SwitchCompat

    private var simList: List<SubscriptionInfo> = emptyList()
    private var isPopulatingSims = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val denied = results.filterValues { !it }.keys
        if (denied.isEmpty()) {
            toast("All permissions granted")
            loadActiveSims()
        } else {
            toast("Denied: ${denied.joinToString()}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashLogger.install(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        etTill = findViewById(R.id.etTill)
        spinnerSim = findViewById(R.id.spinnerSim)
        switchLogger = findViewById(R.id.switchLogger)

        etTill.setText(AppConfig.getTillNumber(this))
        switchLogger.isChecked = AppConfig.isLoggerArmed(this)

        findViewById<Button>(R.id.btnGrantPermissions).setOnClickListener {
            requestRequiredPermissions()
        }
        findViewById<Button>(R.id.btnAppInfo).setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }
        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnSaveTill).setOnClickListener {
            val till = etTill.text.toString().trim()
            if (till.isNotEmpty() && till.all { it.isDigit() }) {
                AppConfig.setTillNumber(this, till)
                toast("Till saved: $till")
            } else {
                toast("Enter digits only")
            }
        }
        switchLogger.setOnCheckedChangeListener { _, isChecked ->
            AppConfig.setLoggerArmed(this, isChecked)
            toast(if (isChecked) "Logger ON (read-only)" else "Logger OFF")
        }

        findViewById<Button>(R.id.btnDial180).setOnClickListener { dialForLog("*180*5#") }
        findViewById<Button>(R.id.btnDial444).setOnClickListener { dialForLog("*444#") }
        findViewById<Button>(R.id.btnDial544).setOnClickListener { dialForLog("*544#") }
        findViewById<Button>(R.id.btnDial456).setOnClickListener { dialForLog("*456#") }
        findViewById<Button>(R.id.btnDial188).setOnClickListener { dialForLog("*188#") }

        findViewById<Button>(R.id.btnRefresh).setOnClickListener { refreshCounts() }
        findViewById<Button>(R.id.btnShareLogs).setOnClickListener { copyAndShareLogs() }
        findViewById<Button>(R.id.btnClearLogs).setOnClickListener { clearLogs() }

        spinnerSim.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (isPopulatingSims || simList.isEmpty() || pos !in simList.indices) return
                AppConfig.setSelectedSubId(this@MainActivity, simList[pos].subscriptionId)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        loadActiveSims()
        refreshCounts()
    }
    override fun onResume() {
        super.onResume()
        refreshCounts()
        checkAndShowSavedCrash()
    }

    private fun checkAndShowSavedCrash() {
        val trace = CrashLogger.getLastCrash(this) ?: return
        AlertDialog.Builder(this)
            .setTitle("Last Error Captured")
            .setMessage(trace.take(900))
            .setPositiveButton("Copy Full Error") { _, _ ->
                val cb = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("BingwaCrash", trace))
                CrashLogger.clear(this)
                toast("Error copied — paste it in chat")
            }
            .setNegativeButton("Dismiss") { _, _ ->
                CrashLogger.clear(this)
            }
            .show()
    }

    private fun requestRequiredPermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_SMS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun loadActiveSims() {
        if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) return
        simList = SimHelper.getActiveSims(this)
        val labels = if (simList.isEmpty()) {
            listOf("No active SIM detected")
        } else {
            simList.map { info ->
                "SIM ${info.simSlotIndex + 1}: ${info.carrierName} (subId=${info.subscriptionId})"
            }
        }
        val savedSubId = AppConfig.getSelectedSubId(this)
        isPopulatingSims = true
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerSim.adapter = adapter
        val index = simList.indexOfFirst { it.subscriptionId == savedSubId }
        if (index >= 0) spinnerSim.setSelection(index, false)
        spinnerSim.post { isPopulatingSims = false }
    }

    private fun dialForLog(code: String) {
        if (!hasPermission(Manifest.permission.CALL_PHONE) ||
            !hasPermission(Manifest.permission.READ_PHONE_STATE)
        ) {
            toast("Grant Call & Phone State permissions first")
            return
        }
        if (!AppConfig.isLoggerArmed(this)) {
            toast("Turn ON the USSD Menu Logger switch first")
            return
        }
        SimHelper.dialUssd(this, code, AppConfig.getSelectedSubId(this))
            .onSuccess { msg -> toast(msg) }
            .onFailure { err ->
                CrashLogger.saveCrash(this, err)
                checkAndShowSavedCrash()
            }
    }

    private fun refreshCounts() {
        lifecycleScope.launch {
            val dao = AppDatabase.getInstance(this@MainActivity).dao()
            val (ordersCount, logsCount) = withContext(Dispatchers.IO) {
                dao.getRecentOrders().size to dao.getAllMenuLogs().size
            }
            tvStatus.text = "Orders: $ordersCount | Captured USSD screens: $logsCount"
        }
    }

    private fun copyAndShareLogs() {
        lifecycleScope.launch {
            val logs = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(this@MainActivity).dao().getAllMenuLogs()
            }
            if (logs.isEmpty()) {
                toast("No USSD screens captured yet")
                return@launch
            }
            val dump = buildString {
                logs.forEachIndexed { idx, log ->
                    appendLine("=== #${idx + 1} [${log.packageName}] input=${log.hasInputField} buttons=[${log.buttonsText}] ===")
                    appendLine(log.screenText)
                    appendLine()
                }
            }
            val cb = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("BingwaUssdLog", dump))

            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Bingwa USSD Log - Till ${AppConfig.getTillNumber(this@MainActivity)}")
                putExtra(Intent.EXTRA_TEXT, dump)
            }
            startActivity(Intent.createChooser(share, "Share USSD logs"))
            toast("Copied ${logs.size} screens to clipboard")
        }
    }

    private fun clearLogs() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                AppDatabase.getInstance(this@MainActivity).dao().clearMenuLogs()
            }
            refreshCounts()
            toast("USSD logs cleared")
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}

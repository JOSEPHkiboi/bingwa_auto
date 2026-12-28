package ke.bingwa.auto.ussd

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import ke.bingwa.auto.config.AppConfig
import ke.bingwa.auto.data.AppDatabase
import ke.bingwa.auto.data.UssdMenuLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class UssdAccessibilityService : AccessibilityService() {

    private var lastSignature: String = ""
    private var lastCaptureMs: Long = 0L
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val telephonyHints = listOf(
        "phone", "telephony", "telecom", "dialer",
        "incallui", "caller", "ussd", "mmi"
    )
    private val ussdButtonHints = setOf("send", "cancel", "reply", "ok", "dismiss")

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !AppConfig.isLoggerArmed(this)) return

        val pkg = event.packageName?.toString()?.lowercase().orEmpty()
        if (pkg.isBlank() || pkg == packageName.lowercase()) return

        val matchesTelephonyPkg = telephonyHints.any { pkg.contains(it) }
        val isAndroidSystem = pkg == "android"
        if (!matchesTelephonyPkg && !isAndroidSystem) return

        val activeRoot = rootInActiveWindow
        val root = if (activeRoot != null &&
            activeRoot.packageName?.toString()?.lowercase() != packageName.lowercase()
        ) activeRoot else event.source ?: return
        if (root.packageName?.toString()?.lowercase() == packageName.lowercase()) return

        val texts = mutableListOf<String>()
        val buttons = mutableListOf<String>()
        var hasInput = false

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 20) return
            val cls = node.className?.toString().orEmpty()
            val label = node.text?.toString()?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: node.contentDescription?.toString()?.trim().orEmpty()

            if (cls.contains("EditText", ignoreCase = true)) {
                hasInput = true
            } else if (cls.contains("Button", ignoreCase = true) && label.isNotBlank()) {
                buttons.add(label)
            } else if (label.isNotBlank()) {
                texts.add(label)
            }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1)
            }
        }

        walk(root, 0)
        val screenBody = texts.distinct().joinToString("\n").trim()
        val distinctButtons = buttons.distinct()
        if (screenBody.isBlank()) return

        if (isAndroidSystem) {
            val lowerBody = screenBody.lowercase()
            val hasUssdButton = distinctButtons.any { it.lowercase() in ussdButtonHints }
            val hasUssdCue = lowerBody.contains("ussd") ||
                lowerBody.contains("mmi") ||
                lowerBody.contains("safaricom") ||
                lowerBody.contains("bingwa") ||
                lowerBody.contains("tunukiwa") ||
                lowerBody.contains("bundle")
            if (!((hasInput && hasUssdButton) || hasUssdCue)) return
        }

        val now = System.currentTimeMillis()
        val signature = "$pkg|$screenBody|$hasInput"
        if (signature == lastSignature && (now - lastCaptureMs) < 3000L) return
        lastSignature = signature
        lastCaptureMs = now

        val buttonsStr = distinctButtons.joinToString(", ")
        Log.i(
            "BingwaUssdLog",
            "\n--- [$pkg] input=$hasInput buttons=[$buttonsStr] ---\n$screenBody\n"
        )

        serviceScope.launch {
            AppDatabase.getInstance(this@UssdAccessibilityService).dao().insertMenuLog(
                UssdMenuLog(
                    packageName = pkg,
                    screenText = screenBody,
                    hasInputField = hasInput,
                    buttonsText = buttonsStr
                )
            )
        }
    }

    override fun onInterrupt() {
        Log.w("BingwaUssdLog", "AccessibilityService interrupted")
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}

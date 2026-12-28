package ke.bingwa.auto.ussd

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import ke.bingwa.auto.config.AppConfig
import ke.bingwa.auto.config.CrashLogger
import ke.bingwa.auto.data.AppDatabase
import ke.bingwa.auto.data.UssdMenuLog
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class UssdAccessibilityService : AccessibilityService() {

    private var lastSignature: String = ""
    private var lastCaptureMs: Long = 0L

    private val errHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("BingwaUssdLog", "Coroutine error", throwable)
        CrashLogger.saveCrash(this@UssdAccessibilityService, throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + errHandler)

    private val telephonyHints = listOf(
        "phone", "telephony", "telecom", "dialer",
        "incallui", "caller", "ussd", "mmi"
    )
    private val ussdButtonHints = setOf("send", "cancel", "reply", "ok", "dismiss")

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !AppConfig.isLoggerArmed(this)) return
        try {
            handleEventSafe(event)
        } catch (t: Throwable) {
            Log.e("BingwaUssdLog", "Accessibility event error", t)
            CrashLogger.saveCrash(this, t)
        }
    }

    private fun handleEventSafe(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString()?.lowercase().orEmpty()
        if (pkg.isBlank() || pkg == packageName.lowercase()) return

        val matchesTelephonyPkg = telephonyHints.any { pkg.contains(it) }
        val isAndroidSystem = pkg == "android"
        if (!matchesTelephonyPkg && !isAndroidSystem) return

        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        val root = if (activeRoot != null &&
            activeRoot.packageName?.toString()?.lowercase() != packageName.lowercase()
        ) activeRoot else runCatching { event.source }.getOrNull() ?: return
        if (root.packageName?.toString()?.lowercase() == packageName.lowercase()) return

        val texts = mutableListOf<String>()
        val buttons = mutableListOf<String>()
        var hasInput = false

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 20) return
            val cls = runCatching { node.className?.toString() }.getOrNull().orEmpty()
            val textVal = runCatching { node.text?.toString()?.trim() }.getOrNull().orEmpty()
            val descVal = runCatching { node.contentDescription?.toString()?.trim() }.getOrNull().orEmpty()
            val label = textVal.ifBlank { descVal }

            if (cls.contains("EditText", ignoreCase = true)) {
                hasInput = true
            } else if (cls.contains("Button", ignoreCase = true) && label.isNotBlank()) {
                buttons.add(label)
            } else if (label.isNotBlank()) {
                texts.add(label)
            }
            val count = runCatching { node.childCount }.getOrDefault(0)
            for (i in 0 until count) {
                walk(runCatching { node.getChild(i) }.getOrNull(), depth + 1)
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

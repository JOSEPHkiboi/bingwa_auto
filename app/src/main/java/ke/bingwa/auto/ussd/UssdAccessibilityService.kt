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
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !AppConfig.isLoggerArmed(this)) return

        val pkg = event.packageName?.toString()?.lowercase().orEmpty()
        val isDialerOrPhone = pkg.contains("phone") ||
            pkg.contains("telecom") ||
            pkg.contains("dialer") ||
            pkg.contains("incallui")
        if (!isDialerOrPhone) return

        val root = rootInActiveWindow ?: return
        val texts = mutableListOf<String>()
        val buttons = mutableListOf<String>()
        var hasInput = false

        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null) return
            val cls = node.className?.toString().orEmpty()
            val label = node.text?.toString()?.trim().orEmpty()

            if (cls.contains("EditText", ignoreCase = true)) {
                hasInput = true
            } else if (cls.contains("Button", ignoreCase = true) && label.isNotBlank()) {
                buttons.add(label)
            } else if (label.isNotBlank()) {
                texts.add(label)
            }

            for (i in 0 until node.childCount) {
                walk(node.getChild(i))
            }
        }

        walk(root)
        val screenBody = texts.distinct().joinToString("\n").trim()
        if (screenBody.isBlank()) return

        val signature = "$pkg|$screenBody|$hasInput"
        if (signature == lastSignature) return
        lastSignature = signature

        val buttonsStr = buttons.distinct().joinToString(", ")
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

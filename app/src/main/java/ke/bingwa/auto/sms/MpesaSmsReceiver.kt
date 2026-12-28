package ke.bingwa.auto.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SubscriptionManager
import android.util.Log
import ke.bingwa.auto.config.AppConfig
import ke.bingwa.auto.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MpesaSmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isEmpty()) return

        val sender = messages[0].displayOriginatingAddress
        if (!MpesaSmsParser.isMpesaSender(sender)) return

        val fullBody = messages.joinToString(separator = "") { it.displayMessageBody.orEmpty() }
        val smsSubId = intent.getIntExtra(
            SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
            intent.getIntExtra("subscription", -1)
        )

        val selectedSubId = AppConfig.getSelectedSubId(context)
        if (selectedSubId != -1 && smsSubId != -1 && smsSubId != selectedSubId) {
            Log.d("BingwaSms", "Ignored SMS from non-selected SIM subId=$smsSubId")
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val order = MpesaSmsParser.parseIncomingPayment(
                    rawSms = fullBody,
                    tillNumber = AppConfig.getTillNumber(context),
                    simSubId = smsSubId
                ) ?: return@launch

                val insertedId = AppDatabase.getInstance(context).dao().insertOrderIfNew(order)
                if (insertedId == -1L) {
                    Log.w("BingwaSms", "Duplicate receipt ignored: ${order.receiptCode}")
                } else {
                    Log.i(
                        "BingwaSms",
                        "Saved order ${order.receiptCode} | KES ${order.amountKes} | ${order.payerPhone} | ${order.status}"
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

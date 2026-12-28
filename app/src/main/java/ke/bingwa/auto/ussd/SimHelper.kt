package ke.bingwa.auto.ussd

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

object SimHelper {

    @SuppressLint("MissingPermission")
    fun getActiveSims(context: Context): List<SubscriptionInfo> {
        val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
        return sm.activeSubscriptionInfoList.orEmpty()
    }

    @SuppressLint("MissingPermission")
    fun findPhoneAccountHandle(context: Context, targetSubId: Int): PhoneAccountHandle? {
        if (targetSubId == -1) return null
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            tm.createForSubscriptionId(targetSubId).phoneAccountHandle?.let { return it }
        }
        val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
        val subInfo = sm.getActiveSubscriptionInfo(targetSubId) ?: return null
        val telecom = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val handles = telecom.callCapablePhoneAccounts
        return handles.firstOrNull { handle ->
            handle.id == subInfo.subscriptionId.toString() ||
                (subInfo.iccId.isNotBlank() && handle.id.equals(subInfo.iccId, ignoreCase = true))
        }
    }

    @SuppressLint("MissingPermission")
    fun dialUssd(context: Context, ussdCode: String, subId: Int) {
        val encoded = ussdCode.replace("#", Uri.encode("#"))
        val uri = Uri.parse("tel:$encoded")
        val telecom = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val extras = Bundle().apply {
            findPhoneAccountHandle(context, subId)?.let { handle ->
                putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
            }
        }
        telecom.placeCall(uri, extras)
    }
}

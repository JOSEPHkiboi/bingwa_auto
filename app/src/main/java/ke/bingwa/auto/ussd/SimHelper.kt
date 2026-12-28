package ke.bingwa.auto.ussd

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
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
        return try {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            sm.activeSubscriptionInfoList.orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun findPhoneAccountHandle(context: Context, targetSubId: Int): PhoneAccountHandle? {
        if (targetSubId == -1) return null
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching { tm.createForSubscriptionId(targetSubId).phoneAccountHandle }
                    .getOrNull()?.let { return it }
            }
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val subInfo = runCatching { sm.getActiveSubscriptionInfo(targetSubId) }.getOrNull()
                ?: return null
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            val handles = runCatching { telecom.callCapablePhoneAccounts }.getOrNull().orEmpty()
            val subIdStr = subInfo.subscriptionId.toString()
            val iccId = runCatching { subInfo.iccId }.getOrNull()?.trim().orEmpty()

            handles.firstOrNull { handle ->
                val handleId = runCatching { handle.id }.getOrNull()?.trim().orEmpty()
                handleId.isNotEmpty() && (
                    handleId == subIdStr ||
                        (iccId.isNotEmpty() && handleId.equals(iccId, ignoreCase = true))
                    )
            }
        } catch (_: Throwable) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun dialUssd(context: Context, ussdCode: String, subId: Int): Result<String> {
        return try {
            val encoded = ussdCode.replace("#", Uri.encode("#"))
            val uri = Uri.parse("tel:$encoded")
            val handle = findPhoneAccountHandle(context, subId)

            val callIntent = Intent(Intent.ACTION_CALL, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (handle != null) {
                    putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
                }
            }

            try {
                context.startActivity(callIntent)
                Result.success(if (handle != null) "Dialing $ussdCode" else "Dialing $ussdCode (default SIM)")
            } catch (_: Throwable) {
                val telecom = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                val extras = Bundle().apply {
                    if (handle != null) {
                        putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
                    }
                }
                telecom.placeCall(uri, extras)
                Result.success("Dialing $ussdCode (Telecom)")
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}

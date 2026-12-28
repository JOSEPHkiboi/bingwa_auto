package ke.bingwa.auto.config

import android.content.Context

object AppConfig {
    const val DEFAULT_TILL_NUMBER = "1896135"
    private const val PREFS_NAME = "bingwa_prefs"
    private const val KEY_TILL = "till_number"
    private const val KEY_SELECTED_SUB_ID = "selected_sim_sub_id"
    private const val KEY_LOGGER_ARMED = "ussd_logger_armed"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getTillNumber(ctx: Context): String =
        prefs(ctx).getString(KEY_TILL, DEFAULT_TILL_NUMBER) ?: DEFAULT_TILL_NUMBER

    fun setTillNumber(ctx: Context, till: String) {
        prefs(ctx).edit().putString(KEY_TILL, till.trim()).apply()
    }

    fun getSelectedSubId(ctx: Context): Int = prefs(ctx).getInt(KEY_SELECTED_SUB_ID, -1)

    fun setSelectedSubId(ctx: Context, subId: Int) {
        prefs(ctx).edit().putInt(KEY_SELECTED_SUB_ID, subId).apply()
    }

    fun isLoggerArmed(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_LOGGER_ARMED, false)

    fun setLoggerArmed(ctx: Context, armed: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_LOGGER_ARMED, armed).apply()
    }
}

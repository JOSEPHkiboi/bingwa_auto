package ke.bingwa.auto.data

import android.content.Context
import androidx.room.*

enum class OrderStatus { PENDING, QUEUED, PROCESSING, SUCCESS, FAILED, NEEDS_REVIEW }
enum class SimProfile { NORMAL_SIM, NOTIFICATION_SIM, BOTH }
enum class BundleCategory { DATA, VOICE, SMS }
enum class OfferTag { NONE, GIFT, TUNUKIWA, PATA_MORE, BONGA, AMBASSADOR }
enum class PaymentSource { AIRTIME, BONGA_POINTS, MPESA }

@Entity(tableName = "payment_orders")
data class PaymentOrder(
    @PrimaryKey val receiptCode: String,
    val amountKes: Int,
    val payerPhone: String,
    val payerName: String,
    val tillNumber: String,
    val simSubId: Int,
    val status: OrderStatus = OrderStatus.PENDING,
    val matchedOfferId: String? = null,
    val errorReason: String? = null,
    val rawSms: String,
    val receivedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "offer_rules")
data class OfferRule(
    @PrimaryKey val id: String,
    val displayName: String,
    val amountKes: Int,
    val simProfile: SimProfile,
    val category: BundleCategory,
    val tag: OfferTag,
    val paymentSource: PaymentSource,
    val ussdRoot: String,
    val stepsJson: String,
    val expectedKeywordsJson: String,
    val activeFrom: String = "00:00",
    val activeTo: String = "23:59",
    val allowRepeatSameDay: Boolean = true,
    val fallbackOfferId: String? = null,
    val enabled: Boolean = false
)

@Entity(tableName = "ussd_menu_logs")
data class UssdMenuLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val screenText: String,
    val hasInputField: Boolean,
    val buttonsText: String,
    val capturedAt: Long = System.currentTimeMillis()
)

@Dao
interface BingwaDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOrderIfNew(order: PaymentOrder): Long

    @Query("SELECT * FROM payment_orders ORDER BY receivedAt DESC LIMIT 100")
    suspend fun getRecentOrders(): List<PaymentOrder>

    @Query("SELECT * FROM offer_rules WHERE enabled = 1 AND amountKes = :amountKes")
    suspend fun getEnabledOffersForAmount(amountKes: Int): List<OfferRule>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOffers(offers: List<OfferRule>)

    @Insert
    suspend fun insertMenuLog(log: UssdMenuLog)

    @Query("SELECT * FROM ussd_menu_logs ORDER BY capturedAt ASC")
    suspend fun getAllMenuLogs(): List<UssdMenuLog>

    @Query("DELETE FROM ussd_menu_logs")
    suspend fun clearMenuLogs()
}

@Database(
    entities = [PaymentOrder::class, OfferRule::class, UssdMenuLog::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): BingwaDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "bingwa_auto.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

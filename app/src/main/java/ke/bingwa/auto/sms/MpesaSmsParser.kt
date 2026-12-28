package ke.bingwa.auto.sms

import ke.bingwa.auto.data.OrderStatus
import ke.bingwa.auto.data.PaymentOrder

object MpesaSmsParser {
    private val RECEIPT_REGEX = Regex("""^([A-Z0-9]{10})\s+Confirmed\.""", RegexOption.IGNORE_CASE)
    private val AMOUNT_REGEX = Regex("""received\s+Ksh\s*([0-9,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    private val FROM_CLAUSE_REGEX = Regex("""\bfrom\s+(.+?)\s+on\s+\d{1,2}/\d{1,2}/\d{2,4}""", RegexOption.IGNORE_CASE)
    private val MASKED_PHONE_REGEX = Regex("""\b(?:\+?254|0)[17]\d*\*+\d+\b""")
    private val FULL_PHONE_REGEX = Regex("""\b(?:\+?254|0)([17]\d{8})\b""")

    fun isMpesaSender(sender: String?): Boolean {
        val clean = sender?.trim().orEmpty()
        return clean.equals("MPESA", ignoreCase = true) ||
            clean.equals("M-PESA", ignoreCase = true)
    }

    fun parseIncomingPayment(rawSms: String, tillNumber: String, simSubId: Int): PaymentOrder? {
        val text = rawSms.replace("\n", " ").trim()

        if (!text.contains("You have received", ignoreCase = true)) return null

        val receipt = RECEIPT_REGEX.find(text)?.groupValues?.get(1)?.uppercase() ?: return null
        val amountStr = AMOUNT_REGEX.find(text)?.groupValues?.get(1)?.replace(",", "") ?: return null
        val amountDouble = amountStr.toDoubleOrNull() ?: return null
        val amountKes = amountDouble.toInt()
        val hasDecimals = amountDouble != amountKes.toDouble()

        val fromClause = FROM_CLAUSE_REGEX.find(text)?.groupValues?.get(1)?.trim().orEmpty()

        if (MASKED_PHONE_REGEX.containsMatchIn(fromClause)) {
            return PaymentOrder(
                receiptCode = receipt,
                amountKes = amountKes,
                payerPhone = "",
                payerName = fromClause,
                tillNumber = tillNumber,
                simSubId = simSubId,
                status = OrderStatus.NEEDS_REVIEW,
                errorReason = "MASKED_PHONE_NUMBER (P2P text, not unmasked Till SMS)",
                rawSms = text
            )
        }

        val phoneMatch = FULL_PHONE_REGEX.find(fromClause)
        val normalizedPhone = phoneMatch?.groupValues?.get(1)?.let { "0$it" } ?: ""
        val payerName = phoneMatch?.let { fromClause.replace(it.value, "").trim() } ?: fromClause

        val reviewReason = when {
            normalizedPhone.isEmpty() -> "MISSING_PHONE_NUMBER"
            hasDecimals -> "DECIMAL_AMOUNT_$amountStr"
            else -> null
        }

        return PaymentOrder(
            receiptCode = receipt,
            amountKes = amountKes,
            payerPhone = normalizedPhone,
            payerName = payerName,
            tillNumber = tillNumber,
            simSubId = simSubId,
            status = if (reviewReason == null) OrderStatus.PENDING else OrderStatus.NEEDS_REVIEW,
            errorReason = reviewReason,
            rawSms = text
        )
    }
}

package com.example.domain

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class PaymentRequestPayload(
    val providerCode: String,
    val referenceNo: String,
    val idempotencyKey: String,
    val amountPaisa: Long,
    val qrPayloadText: String,
    val isSandbox: Boolean,
    val createdAt: Long
)

data class PaymentCallbackVerificationResult(
    val isAuthentic: Boolean,
    val isSandbox: Boolean,
    val status: String,
    val reason: String
)

interface PaymentProviderAdapter {
    val providerCode: String
    val displayName: String
    fun createPaymentRequest(
        referenceNo: String,
        idempotencyKey: String,
        amountPaisa: Long,
        merchantIdMasked: String,
        isProductionConfigured: Boolean
    ): PaymentRequestPayload

    fun verifyCallback(
        referenceNo: String,
        amountPaisa: Long,
        callbackSignatureHex: String,
        sandboxSecret: String,
        isProductionConfigured: Boolean,
        callbackTimestampMs: Long? = null,
        nonce: String? = null,
        seenNonces: MutableSet<String>? = null,
        nowMs: Long = System.currentTimeMillis()
    ): PaymentCallbackVerificationResult
}

class StandardBangladeshPaymentAdapter(
    override val providerCode: String,
    override val displayName: String
) : PaymentProviderAdapter {

    override fun createPaymentRequest(
        referenceNo: String,
        idempotencyKey: String,
        amountPaisa: Long,
        merchantIdMasked: String,
        isProductionConfigured: Boolean
    ): PaymentRequestPayload {
        val majorAmount = "%.2f".format(Locale.US, amountPaisa / 100.0)
        // EMVCo / BanglaQR style structured payload without storing any PIN/OTP
        val payload = buildString {
            append("000201")
            append("010212")
            append("26${providerCode.length + 12}")
            append("00${providerCode.length}$providerCode")
            append("01${merchantIdMasked.length}$merchantIdMasked")
            append("52045912") // Pharmacy / Drug Store MCC
            append("5303050")  // BDT ISO 4217 numeric code
            append("54${majorAmount.length.toString().padStart(2, '0')}$majorAmount")
            append("5802BD")
            append("5914SahenSahMedCtr")
            append("62${referenceNo.length + 4}05${referenceNo.length}$referenceNo")
        }
        return PaymentRequestPayload(
            providerCode = providerCode,
            referenceNo = referenceNo,
            idempotencyKey = idempotencyKey,
            amountPaisa = amountPaisa,
            qrPayloadText = payload,
            isSandbox = !isProductionConfigured,
            createdAt = System.currentTimeMillis()
        )
    }

    override fun verifyCallback(
        referenceNo: String,
        amountPaisa: Long,
        callbackSignatureHex: String,
        sandboxSecret: String,
        isProductionConfigured: Boolean,
        callbackTimestampMs: Long?,
        nonce: String?,
        seenNonces: MutableSet<String>?,
        nowMs: Long
    ): PaymentCallbackVerificationResult {
        if (sandboxSecret.isBlank()) {
            return PaymentCallbackVerificationResult(
                isAuthentic = false,
                isSandbox = !isProductionConfigured,
                status = ReconciliationStatuses.FAILED,
                reason = "Provider verification secret is missing."
            )
        }
        if (callbackSignatureHex.isBlank()) {
            return PaymentCallbackVerificationResult(
                isAuthentic = false,
                isSandbox = !isProductionConfigured,
                status = ReconciliationStatuses.FAILED,
                reason = "Missing provider callback signature."
            )
        }
        if (callbackTimestampMs != null) {
            val skew = kotlin.math.abs(nowMs - callbackTimestampMs)
            if (skew > MAX_CALLBACK_AGE_MS) {
                return PaymentCallbackVerificationResult(
                    isAuthentic = false,
                    isSandbox = !isProductionConfigured,
                    status = ReconciliationStatuses.FAILED,
                    reason = "Callback timestamp outside replay tolerance window."
                )
            }
        }
        if (nonce != null) {
            if (nonce.isBlank() || (seenNonces != null && !seenNonces.add(nonce.trim()))) {
                return PaymentCallbackVerificationResult(
                    isAuthentic = false,
                    isSandbox = !isProductionConfigured,
                    status = ReconciliationStatuses.FAILED,
                    reason = "Duplicate or invalid callback nonce."
                )
            }
        }
        val expectedBytes = signHmacSha256("$providerCode|$referenceNo|$amountPaisa", sandboxSecret)
            .toByteArray(StandardCharsets.UTF_8)
        val providedBytes = callbackSignatureHex.trim().lowercase(Locale.US)
            .toByteArray(StandardCharsets.UTF_8)
        val matches = MessageDigest.isEqual(expectedBytes, providedBytes)
        if (!matches) {
            return PaymentCallbackVerificationResult(
                isAuthentic = false,
                isSandbox = !isProductionConfigured,
                status = ReconciliationStatuses.FAILED,
                reason = "Callback signature verification failed."
            )
        }
        // In sandbox mode without live merchant approval, never emit a real settled confirmation.
        return if (!isProductionConfigured) {
            PaymentCallbackVerificationResult(
                isAuthentic = true,
                isSandbox = true,
                status = ReconciliationStatuses.PENDING,
                reason = "Sandbox signature verified. Live settlement requires approved merchant credentials."
            )
        } else {
            PaymentCallbackVerificationResult(
                isAuthentic = true,
                isSandbox = false,
                status = ReconciliationStatuses.MATCHED,
                reason = "Provider callback verified."
            )
        }
    }

    companion object {
        const val MAX_CALLBACK_AGE_MS = 5 * 60_000L

        fun signHmacSha256(data: String, secret: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            val keySpec = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
            mac.init(keySpec)
            val raw = mac.doFinal(data.toByteArray(StandardCharsets.UTF_8))
            return raw.joinToString("") { "%02x".format(Locale.US, it) }
        }

        /**
         * Deterministic 21x21 QR matrix generator for visual QR rendering from payload bytes.
         */
        fun buildQrMatrix(payload: String, size: Int = 21): Array<BooleanArray> {
            val matrix = Array(size) { BooleanArray(size) }
            fun drawFinder(top: Int, left: Int) {
                for (r in 0 until 7) {
                    for (c in 0 until 7) {
                        val isBorder = r == 0 || r == 6 || c == 0 || c == 6
                        val isCenter = r in 2..4 && c in 2..4
                        matrix[top + r][left + c] = isBorder || isCenter
                    }
                }
            }
            drawFinder(0, 0)
            drawFinder(0, size - 7)
            drawFinder(size - 7, 0)

            val hashHex = PasswordHasher.sha256Hex(payload)
            var bitIndex = 0
            for (r in 0 until size) {
                for (c in 0 until size) {
                    val inTopLeft = r < 8 && c < 8
                    val inTopRight = r < 8 && c >= size - 8
                    val inBottomLeft = r >= size - 8 && c < 8
                    if (inTopLeft || inTopRight || inBottomLeft) continue
                    if (r == 6 || c == 6) {
                        matrix[r][c] = (r + c) % 2 == 0
                        continue
                    }
                    val charVal = hashHex[bitIndex % hashHex.length].digitToInt(16)
                    matrix[r][c] = ((charVal shr (bitIndex % 4)) and 1) == 1
                    bitIndex++
                }
            }
            return matrix
        }
    }
}

object PaymentGatewayRegistry {
    private val adapters = mapOf(
        "BKASH" to StandardBangladeshPaymentAdapter("BKASH", "bKash Merchant"),
        "NAGAD" to StandardBangladeshPaymentAdapter("NAGAD", "Nagad Merchant"),
        "ROCKET" to StandardBangladeshPaymentAdapter("ROCKET", "Rocket Merchant"),
        "BANK_GW" to StandardBangladeshPaymentAdapter("BANK_GW", "Bank Gateway"),
        "BANGLA_QR" to StandardBangladeshPaymentAdapter("BANGLA_QR", "Bangla QR")
    )

    fun getAdapter(code: String): PaymentProviderAdapter {
        return adapters[code] ?: StandardBangladeshPaymentAdapter(code, code)
    }
}

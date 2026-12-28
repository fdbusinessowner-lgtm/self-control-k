package com.selfcontrolk.app.payment

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.selfcontrolk.app.data.KeyboardPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.json.JSONException
import java.time.DateTimeException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit

class PaymentVerifier(
    private val context: Context,
    private val preferences: KeyboardPreferences
) {
    data class Result(val verified: Boolean, val message: String)

    private val client = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun extractReference(image: InputImage): String? {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val text = recognizer.process(image).await().text
            REFERENCE.find(text)?.value?.uppercase()
        } finally {
            recognizer.close()
        }
    }

    suspend fun verify(referenceInput: String): Result {
        val reference = referenceInput.trim().uppercase()
        if (!REFERENCE.matches(reference)) return Result(false, "Enter a valid transaction reference.")
        if (reference in preferences.usedReferences) return Result(false, "This reference was already used.")

        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val network = connectivity.activeNetwork
        val capabilities = network?.let(connectivity::getNetworkCapabilities)
        if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true) {
            return Result(false, "Connect to the internet to verify your payment.")
        }

        return withContext(Dispatchers.IO) {
            val host = if (reference.startsWith("C")) CBE_HOST else TELEBIRR_HOST
            val url = "$host/$reference"
            val request = Request.Builder().url(url).get().build()
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext Result(false, "Receipt verification failed.")
                    val body = response.body?.string()
                        ?: return@withContext Result(false, "The receipt service returned no data.")
                    val receipt = try {
                        JSONObject(body)
                    } catch (_: JSONException) {
                        return@withContext Result(false, "The receipt service did not return verifiable receipt data.")
                    }

                    val receiver = receipt.optString("receiverName")
                    val amount = receipt.optDouble("amount", Double.NaN)
                    val timestamp = receiptTimestamp(receipt)
                    val recent = timestamp != null &&
                        timestamp <= Instant.now() &&
                        timestamp.isAfter(Instant.now().minusSeconds(60 * 60))

                    if (!receiver.equals("Firaol Diriba", ignoreCase = true) ||
                        amount != 125.0 || !recent
                    ) {
                        Result(false, "Receipt details did not match the required receiver, amount, or time.")
                    } else {
                        preferences.markActivated(reference)
                        Result(true, "Payment verified. Self Control K is activated.")
                    }
                }
            } catch (_: java.io.IOException) {
                Result(false, "Could not reach the receipt service. Try again.")
            }
        }
    }

    private fun receiptTimestamp(json: JSONObject): Instant? {
        val value = json.opt("timestamp") ?: return null
        return when (value) {
            is Number -> try {
                Instant.ofEpochMilli(value.toLong())
            } catch (_: DateTimeException) {
                null
            }
            is String -> try {
                Instant.parse(value)
            } catch (_: DateTimeParseException) {
                try {
                    OffsetDateTime.parse(value).toInstant()
                } catch (_: DateTimeParseException) {
                    null
                }
            }
            else -> null
        }
    }

    private companion object {
        const val TELEBIRR_HOST = "https://ethiotelecom.et"
        const val CBE_HOST = "https://cbe.com.et"
        val REFERENCE = Regex("(?:B|C|FT)[A-Z0-9]{5,32}")
    }
}

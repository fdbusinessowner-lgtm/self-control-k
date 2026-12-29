package com.selfcontrolk.app.payment

import android.content.Context
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.text.Html
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.selfcontrolk.app.data.KeyboardPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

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
            REFERENCE.find(text)?.value?.uppercase(Locale.ROOT)
        } finally {
            recognizer.close()
        }
    }

    suspend fun verify(referenceInput: String): Result {
        val reference = referenceInput.trim().uppercase(Locale.ROOT)
        if (!REFERENCE.matches(reference)) return Result(false, "Enter a valid CBE transaction reference.")
        if (reference in preferences.usedReferences) return Result(false, "This reference was already used.")

        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val network = connectivity.activeNetwork
        val capabilities = network?.let(connectivity::getNetworkCapabilities)
        if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true) {
            return Result(false, "Connect to the internet to verify your CBE payment.")
        }

        val receiptUrl = "$CBE_RECEIPT_URL/$reference"
        val rendered = try {
            withContext(Dispatchers.Main.immediate) {
                loadRenderedText(receiptUrl)
            }
        } catch (_: Exception) {
            null
        }
        val receipt = rendered?.takeIf(String::isNotBlank)?.let(::parseReceipt)
            ?: fetchFallbackText(receiptUrl)?.let(::parseReceipt)
            ?: return Result(false, "Could not load a verifiable CBE receipt. Try again.")
        if (!receipt.recent) {
            return Result(false, "The receipt must be from within the last hour.")
        }
        if (!receipt.receiverMatches || !receipt.amountMatches) {
            return Result(false, "Receipt details did not match the required receiver or amount.")
        }
        preferences.markActivated(reference)
        return Result(true, "Payment verified. Self Control K is activated.")
    }

    private suspend fun loadRenderedText(url: String): String? {
        var webView: WebView? = null
        return try {
            withTimeoutOrNull(WEBVIEW_TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    val view = WebView(context)
                    webView = view
                    val handler = Handler(Looper.getMainLooper())
                    lateinit var pollReceipt: () -> Unit
                    pollReceipt = {
                        if (continuation.isActive) {
                            view.evaluateJavascript(
                                "(function(){return document.body ? document.body.innerText : '';})()"
                            ) { value ->
                                val text = decodeJavascriptString(value)
                                if (continuation.isActive && text.contains("Loading receipt", ignoreCase = true)) {
                                    handler.postDelayed({ pollReceipt() }, 400L)
                                } else if (continuation.isActive) {
                                    continuation.resume(text)
                                }
                            }
                        }
                    }
                    view.visibility = View.INVISIBLE
                    view.setBackgroundColor(Color.TRANSPARENT)
                    view.settings.javaScriptEnabled = true
                    view.settings.domStorageEnabled = true
                    view.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, pageUrl: String?) {
                            pollReceipt()
                        }
                    }
                    continuation.invokeOnCancellation {
                        view.post {
                            handler.removeCallbacksAndMessages(null)
                            view.stopLoading()
                        }
                    }
                    view.loadUrl(url)
                }
            }
        } finally {
            webView?.let { view ->
                view.stopLoading()
                view.destroy()
            }
        }
    }

    private suspend fun fetchFallbackText(url: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).get().build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val html = response.body?.string() ?: return@withContext null
                val withoutScripts = html
                    .replace(Regex("(?is)<script\\b[^>]*>.*?</script>"), " ")
                    .replace(Regex("(?is)<style\\b[^>]*>.*?</style>"), " ")
                Html.fromHtml(withoutScripts, Html.FROM_HTML_MODE_COMPACT).toString()
            }
        } catch (_: java.io.IOException) {
            null
        }
    }

    private fun parseReceipt(text: String): Receipt? {
        val receiverMatches = text.contains("Firaol Diriba", ignoreCase = true) ||
            text.contains(CBE_ACCOUNT) || text.contains("60538")
        val amountMatches = AMOUNT.containsMatchIn(text)
        val timestamp = findTimestamp(text) ?: return null
        val delta = System.currentTimeMillis() - timestamp.toEpochMilli()
        return Receipt(receiverMatches, amountMatches, delta in 0..HOUR_MS)
    }

    private fun findTimestamp(text: String): Instant? {
        val candidates = TIMESTAMP_CANDIDATE.findAll(text).map { it.value.trim() }
        for (candidate in candidates) {
            parseInstant(candidate)?.let { return it }
        }
        return null
    }

    private fun parseInstant(value: String): Instant? {
        try {
            return Instant.parse(value)
        } catch (_: DateTimeParseException) {
            try {
                return OffsetDateTime.parse(value).toInstant()
            } catch (_: DateTimeParseException) {
                // Try receipt-local date/time formats below.
            }
        }
        for (formatter in LOCAL_DATE_FORMATS) {
            try {
                return LocalDateTime.parse(value, formatter).atZone(ZoneId.systemDefault()).toInstant()
            } catch (_: DateTimeParseException) {
                // Continue through the accepted receipt formats.
            }
        }
        return null
    }

    private fun decodeJavascriptString(value: String): String {
        if (value == "null" || value == "\"\"") return ""
        return try {
            JSONArray("[$value]").optString(0)
        } catch (_: Exception) {
            value.trim('"')
        }
    }

    private data class Receipt(
        val receiverMatches: Boolean,
        val amountMatches: Boolean,
        val recent: Boolean
    )

    private companion object {
        const val CBE_RECEIPT_URL = "https://mbreciept.cbe.com.et"
        const val CBE_ACCOUNT = "1000652460538"
        const val WEBVIEW_TIMEOUT_MS = 15_000L
        const val HOUR_MS = 60 * 60 * 1000L
        val REFERENCE = Regex("FT[A-Z0-9]{5,32}")
        val AMOUNT = Regex("""(?i)(?<![\d.])150(?:\.00)?\s*(?:ETB|BIRR)?(?![\d.])""")
        val TIMESTAMP_CANDIDATE = Regex(
            """(?<!\d)(?:20\d{2}[-/]\d{1,2}[-/]\d{1,2}[ T,]+\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AP]M)?(?:Z|[+-]\d{2}:?\d{2})?|\d{1,2}[-/]\d{1,2}[-/]20\d{2}[, ]+\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AP]M)?)(?!\d)""",
            RegexOption.IGNORE_CASE
        )
        val LOCAL_DATE_FORMATS = listOf(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.US),
            DateTimeFormatter.ofPattern("yyyy-MM-dd, hh:mm:ss a", Locale.US),
            DateTimeFormatter.ofPattern("yyyy-MM-dd hh:mm:ss a", Locale.US),
            DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.US),
            DateTimeFormatter.ofPattern("dd/MM/yyyy, hh:mm:ss a", Locale.US),
            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm", Locale.US),
            DateTimeFormatter.ofPattern("MM/dd/yyyy hh:mm:ss a", Locale.US),
            DateTimeFormatter.ofPattern("MM/dd/yyyy h:mm a", Locale.US)
        )
    }
}

package com.selfcontrolk.app.payment

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.text.HtmlCompat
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
import org.json.JSONException
import org.json.JSONTokener
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.abs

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
            REFERENCE.find(recognizer.process(image).await().text)?.value?.uppercase(Locale.ROOT)
        } finally {
            recognizer.close()
        }
    }

    suspend fun verify(referenceInput: String): Result {
        val reference = referenceInput.trim().uppercase(Locale.ROOT)
        if (!REFERENCE.matches(reference)) return Result(false, "Enter a valid CBE transaction reference.")
        if (reference in preferences.usedReferences) return Result(false, "This reference was already used.")

        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities)
        if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true) {
            return Result(false, "Connect to the internet to verify your payment.")
        }

        val url = "$RECEIPT_BASE/$reference"
        val renderedText = withTimeoutOrNull(RENDER_TIMEOUT_MS) { loadRenderedText(url) }
        val receiptText = renderedText ?: fetchReceiptText(url)
            ?: return Result(false, "Could not load a verifiable CBE receipt. Try again.")

        if (!hasReceiver(receiptText) || !hasAmount(receiptText) || !hasRecentTimestamp(receiptText)) {
            return Result(false, "Receipt details did not match the account, 150 ETB amount, or one-hour time window.")
        }

        preferences.markActivated(reference)
        return Result(true, "CBE payment verified. Self Control K is activated.")
    }

    private suspend fun loadRenderedText(url: String): String? = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { continuation ->
            val webView = WebView(context)
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, pageUrl: String) {
                    if (!continuation.isActive) return
                    view.evaluateJavascript("(function(){return document.body ? document.body.innerText : '';})()") { result ->
                        if (!continuation.isActive) return@evaluateJavascript
                        val text = try {
                            JSONTokener(result).nextValue() as? String
                        } catch (_: JSONException) {
                            null
                        }
                        webView.stopLoading()
                        webView.destroy()
                        continuation.resume(text?.takeIf(String::isNotBlank))
                    }
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    if (request.isForMainFrame && continuation.isActive) {
                        webView.stopLoading()
                        webView.destroy()
                        continuation.resume(null)
                    }
                }
            }
            continuation.invokeOnCancellation {
                webView.post {
                    webView.stopLoading()
                    webView.destroy()
                }
            }
            webView.loadUrl(url)
        }
    }

    private suspend fun fetchReceiptText(url: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).get().build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val html = response.body?.string() ?: return@withContext null
                HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT).toString()
            }
        } catch (_: java.io.IOException) {
            null
        }
    }

    private fun hasReceiver(text: String): Boolean =
        text.contains("Firaol Diriba", ignoreCase = true) ||
            text.contains("1000652460538") ||
            Regex("""\b60538\b""").containsMatchIn(text)

    private fun hasAmount(text: String): Boolean =
        Regex("""(?i)(?<![\d.])150(?:[.,]00)?\s*(?:ETB|birr)?(?!\d)""").containsMatchIn(text)

    private fun hasRecentTimestamp(text: String): Boolean {
        val candidates = TIMESTAMP.findAll(text).mapNotNull { parseTimestamp(it.value) }
        val now = Instant.now()
        return candidates.any { abs(it.toEpochMilli() - now.toEpochMilli()) <= ONE_HOUR_MS }
    }

    private fun parseTimestamp(value: String): Instant? {
        val normalized = value.trim()
        try {
            return Instant.parse(normalized)
        } catch (_: DateTimeParseException) {
            try {
                return OffsetDateTime.parse(normalized).toInstant()
            } catch (_: DateTimeParseException) {
                for (formatter in LOCAL_FORMATTERS) {
                    try {
                        return LocalDateTime.parse(normalized, formatter).toInstant(ETHIOPIA_OFFSET)
                    } catch (_: DateTimeParseException) {
                        // Try the next receipt date format.
                    }
                }
            }
        }
        return null
    }

    private companion object {
        const val RECEIPT_BASE = "https://mbreciept.cbe.com.et"
        const val RENDER_TIMEOUT_MS = 15_000L
        const val ONE_HOUR_MS = 60 * 60 * 1000L
        val ETHIOPIA_OFFSET: ZoneOffset = ZoneOffset.ofHours(3)
        val REFERENCE = Regex("FT[A-Z0-9]{5,32}")
        val TIMESTAMP = Regex(
            """(?i)\b(?:20\d{2}[-/]\d{1,2}[-/]\d{1,2}[ T,]+\d{1,2}:\d{2}(?::\d{2})?(?:\.\d+)?(?:\s*(?:Z|[+-]\d{2}:?\d{2}))?|"""+
                """\d{1,2}[-/]\d{1,2}[-/]20\d{2}[ T,]+\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AP]M)?|"""+
                """[A-Z]{3,9}\s+\d{1,2},?\s+20\d{2}\s+\d{1,2}:\d{2}(?::\d{2})?\s*[AP]M)\b"""
        )
        val LOCAL_FORMATTERS = listOf(
            DateTimeFormatter.ofPattern("uuuu-MM-dd H:mm:ss", Locale.ROOT),
            DateTimeFormatter.ofPattern("uuuu-MM-dd H:mm", Locale.ROOT),
            DateTimeFormatter.ofPattern("uuuu/MM/dd H:mm:ss", Locale.ROOT),
            DateTimeFormatter.ofPattern("uuuu/MM/dd H:mm", Locale.ROOT),
            DateTimeFormatter.ofPattern("d/M/uuuu H:mm:ss", Locale.ROOT),
            DateTimeFormatter.ofPattern("d/M/uuuu H:mm", Locale.ROOT),
            DateTimeFormatter.ofPattern("d-M-uuuu H:mm:ss", Locale.ROOT),
            DateTimeFormatter.ofPattern("d-M-uuuu H:mm", Locale.ROOT),
            DateTimeFormatter.ofPattern("M/d/uuuu h:mm a", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("MMM d, uuuu h:mm a", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d MMM uuuu H:mm:ss", Locale.ENGLISH)
        )
    }
}

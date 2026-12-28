package com.selfcontrolk.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.common.InputImage
import com.selfcontrolk.app.alerts.VibrationAlertController
import com.selfcontrolk.app.data.KeyboardPreferences
import com.selfcontrolk.app.guard.KeywordGuardEngine
import com.selfcontrolk.app.payment.PaymentVerifier
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var preferences: KeyboardPreferences
    private lateinit var verifier: PaymentVerifier
    private lateinit var alerts: VibrationAlertController
    private lateinit var referenceInput: EditText
    private lateinit var status: TextView
    private lateinit var wordsContainer: LinearLayout
    private lateinit var testInput: EditText
    private val guard = KeywordGuardEngine()
    private val galleryPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    val image = InputImage.fromFilePath(this@MainActivity, uri)
                    val reference = verifier.extractReference(image)
                    if (reference == null) {
                        status.text = "No transaction reference was found in the screenshot."
                    } else {
                        referenceInput.setText(reference)
                        status.text = "Reference found on-device. Verify it below."
                    }
                } catch (_: Exception) {
                    status.text = "Could not read the selected screenshot."
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = KeyboardPreferences(this)
        verifier = PaymentVerifier(this, preferences)
        alerts = VibrationAlertController(this)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::preferences.isInitialized && ::status.isInitialized) {
            status.text = if (preferences.isActivated) "Activated on this device." else "Not activated"
        }
    }

    private fun render() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
            setBackgroundColor(Color.rgb(18, 18, 18))
        }
        content.addView(text("Self Control K", 26f, Color.WHITE))
        content.addView(text("Private, local-first keyboard with vibration-only focus alerts.", 14f, Color.LTGRAY))
        status = text(if (preferences.isActivated) "Activated on this device." else "Activation required", 15f, Color.CYAN)
        content.addView(status)

        content.addView(button("1. Enable Self Control K") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        content.addView(button("Select active keyboard") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        })

        if (!preferences.isActivated) {
            content.addView(text("One-time activation — 125 ETB", 19f, Color.WHITE))
            content.addView(text("Telebirr: 0901904336\nName: Firaol Diriba\nAmount: 125 ETB", 15f, Color.LTGRAY))
            content.addView(button("Copy Telebirr account") {
                copy("Telebirr account", "0901904336")
            })
            content.addView(text("Commercial Bank of Ethiopia (CBE): 1000652460538\nName: Firaol Diriba Senbeta\nAmount: 125 ETB", 15f, Color.LTGRAY))
            content.addView(button("Copy CBE account") {
                copy("CBE account", "1000652460538")
            })
            referenceInput = EditText(this).apply {
                hint = "Transaction reference (B…, C…, or FT…)"
                setSingleLine(true)
                setTextColor(Color.WHITE)
                setHintTextColor(Color.GRAY)
                setBackgroundColor(Color.rgb(31, 31, 31))
                setPadding(dp(12), dp(8), dp(12), dp(8))
            }
            content.addView(referenceInput, matchWrap())
            content.addView(button("Choose receipt screenshot") {
                galleryPicker.launch("image/*")
            })
            content.addView(button("Verify payment and activate") { verifyActivation() })
        } else {
            referenceInput = EditText(this)
        }

        content.addView(text("Focus word list", 20f, Color.WHITE))
        val addRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val newWord = EditText(this).apply {
            hint = "Add a restricted word"
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        addRow.addView(newWord, LinearLayout.LayoutParams(0, dp(52), 1f))
        addRow.addView(button("Add") {
            val word = newWord.text.toString().trim()
            if (word.isEmpty()) {
                toast("Enter a word first.")
            } else {
                preferences.focusWords = preferences.focusWords + word
                newWord.text.clear()
                renderWords()
            }
        })
        content.addView(addRow)
        wordsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(wordsContainer, matchWrap())
        renderWords()

        content.addView(text("Try the filter", 20f, Color.WHITE))
        testInput = EditText(this).apply {
            hint = "Type a test sentence"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        content.addView(testInput, LinearLayout.LayoutParams(-1, dp(96)))
        content.addView(button("Test restricted words") {
            val contentText = testInput.text.toString()
            val match = guard.firstMatch(contentText, preferences.focusWords)
            if (match == null) {
                toast("No restricted word found.")
            } else {
                testInput.text.replace(match.start, match.end, "")
                alerts.alert()
                toast("Blocked word removed.")
            }
        })

        content.addView(button("Theme: ${preferences.theme.name}") { cycleTheme() })
        content.addView(button("Keyboard height: ${preferences.height.name}") { cycleHeight() })
        content.addView(text("Additional banking app package names (comma-separated)", 14f, Color.LTGRAY))
        val bankingPackages = EditText(this).apply {
            hint = "example.bank.app"
            setText(preferences.bankingPackages.sorted().joinToString(", "))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        content.addView(bankingPackages, matchWrap())
        content.addView(button("Save banking app list") {
            preferences.bankingPackages = bankingPackages.text.toString()
                .split(',')
                .map { it.trim() }
                .filter(String::isNotEmpty)
                .toSet()
            toast("Banking app list saved.")
        })
        content.addView(button("Reset settings (PIN required)") { requestResetPin() })

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        setContentView(scroll)
    }

    private fun renderWords() {
        if (!::wordsContainer.isInitialized) return
        wordsContainer.removeAllViews()
        preferences.focusWords.sorted().forEach { word ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val masked = TextView(this).apply {
                text = "••••••"
                setTextColor(Color.WHITE)
                textSize = 16f
                setOnClickListener { this@apply.text = word }
                setOnLongClickListener { this@apply.text = "••••••"; true }
            }
            row.addView(masked, LinearLayout.LayoutParams(0, dp(44), 1f))
            row.addView(button("Remove") { requestRemovePin(word) })
            wordsContainer.addView(row)
        }
        if (preferences.focusWords.isEmpty()) {
            wordsContainer.addView(text("No focus words configured.", 14f, Color.LTGRAY))
        }
    }

    private fun verifyActivation() {
        val reference = referenceInput.text.toString()
        status.text = "Verifying receipt…"
        lifecycleScope.launch {
            val result = verifier.verify(reference)
            status.text = result.message
            if (result.verified) {
                render()
            } else {
                Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun requestRemovePin(word: String) {
        val pin = EditText(this).apply {
            hint = "PIN"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Remove focus word")
            .setMessage("Enter PIN 2948 to remove this word.")
            .setView(pin)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ ->
                if (pin.text.toString() == REMOVE_PIN) {
                    preferences.focusWords = preferences.focusWords - word
                    renderWords()
                } else toast("Incorrect PIN.")
            }
            .show()
    }

    private fun requestResetPin() {
        val pin = EditText(this).apply {
            hint = "PIN"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Reset settings")
            .setMessage("Enter PIN 4829 to reset settings.")
            .setView(pin)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Reset") { _, _ ->
                if (pin.text.toString() == RESET_PIN) {
                    preferences.resetSettings()
                    render()
                } else toast("Incorrect PIN.")
            }
            .show()
    }

    private fun cycleTheme() {
        val themes = KeyboardPreferences.Theme.entries
        preferences.theme = themes[(themes.indexOf(preferences.theme) + 1) % themes.size]
        render()
    }

    private fun cycleHeight() {
        val heights = KeyboardPreferences.Height.entries
        preferences.height = heights[(heights.indexOf(preferences.height) + 1) % heights.size]
        render()
    }

    private fun copy(label: String, value: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        toast("$label copied.")
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun text(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        setPadding(0, dp(8), 0, dp(8))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2).apply {
        setMargins(0, dp(4), 0, dp(4))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val REMOVE_PIN = "2948"
        const val RESET_PIN = "4829"
    }
}

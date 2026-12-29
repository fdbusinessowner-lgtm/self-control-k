package com.selfcontrolk.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.core.widget.doAfterTextChanged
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
    private lateinit var status: TextView
    private lateinit var referenceInput: EditText
    private lateinit var newWordInput: EditText
    private lateinit var wordsContainer: LinearLayout
    private var workspaceTab = TAB_PAYMENT
    private var wordsVisible = false
    private var turnOffUnlocked = false

    private val galleryPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    val image = InputImage.fromFilePath(this@MainActivity, uri)
                    val reference = verifier.extractReference(image)
                    if (reference == null) {
                        status.text = "No CBE transaction reference was found in the screenshot."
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
        if (::preferences.isInitialized && preferences.onboardingAccepted) render()
    }

    private fun render() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            setBackgroundColor(BACKGROUND)
        }
        content.addView(text("Self Control K", 27f, Color.WHITE, bold = true))
        when {
            !preferences.onboardingAccepted -> renderOnboarding(content)
            !preferences.setupContinued -> renderEnable(content)
            else -> renderWorkspace(content)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        setContentView(scroll)
    }

    private fun renderOnboarding(content: LinearLayout) {
        content.addView(text("A private, local-first recovery keyboard", 15f, MUTED))
        card(content, "About App") {
            addView(text(
                "A bilingual (Amharic & English) recovery keyboard built to help you break free from unwanted sexual searches. Everything stays on your phone with silent, vibration-only alerts—no audio, no cloud tracking, and no banking security warnings.",
                14f, Color.WHITE
            ))
        }
        card(content, "Who This App Is For") {
            addView(text(
                "For anyone ready to quit compulsive sexual searching, overcome late-night urges, protect their peace of mind, and rebuild real focus and self-respect.",
                14f, Color.WHITE
            ))
        }
        card(content, "Purpose of the App") {
            addView(text(
                "Helps users work on unwanted habits by filtering self-selected trigger words as they type and adding a moment of friction before acting on an urge. When a restricted word is removed, the app gives a four-second vibration alert.",
                14f, Color.WHITE
            ))
        }
        card(content, "Recovery Is Your Choice") {
            addView(text(
                "This app is designed for people who choose, while clear-headed, to make it harder to act on an urge later. You decide whether to use it and which words to restrict. The keyboard filters those words and vibrates when it removes a match; it does not guarantee recovery or replace professional support. Read the setup choices carefully and continue only if this approach feels right for you.",
                14f, Color.WHITE
            ))
        }
        card(content, "Expected Changes (Day 1 to Day 60)") {
            addView(text(
                "Days 1–7: Initial challenges, urges, triggers, emotions, and practical coping strategies.\n\n" +
                    "Days 8–14: Habit disruption, managing cravings, and building alternative routines.\n\n" +
                    "Days 15–30: Improving self-control, concentration, productivity, and emotional regulation.\n\n" +
                    "Days 31–60: Strengthening new habits and preventing relapse.",
                14f, Color.WHITE
            ))
        }
        card(content, "Rules, Fee & Privacy") {
            addView(text(
                "One-time fee of 150 ETB to use this platform and apply changes.\n" +
                    "ይህን platform ለመጠቀም እና ለውጥ ለመቀየር የአንድ ጊዜ ክፍያ 150 ብር ይጠይቃል.\n\n" +
                    "Privacy: Nothing you type leaves your phone.",
                14f, Color.WHITE
            ))
        }
        val continueButton = button("Continue") {
            preferences.onboardingAccepted = true
            render()
        }.apply {
            isEnabled = false
            alpha = 0.5f
        }
        val accepted = CheckBox(this).apply {
            text = "I understand and accept"
            setTextColor(Color.WHITE)
            buttonTintList = android.content.res.ColorStateList.valueOf(PRIMARY)
            setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setMessage("Are you sure you want to use this app?")
                        .setNegativeButton("No") { _, _ -> isChecked = false }
                        .setPositiveButton("Yes") { _, _ ->
                            continueButton.isEnabled = true
                            continueButton.alpha = 1f
                        }
                        .setOnCancelListener { isChecked = false }
                        .show()
                } else {
                    continueButton.isEnabled = false
                    continueButton.alpha = 0.5f
                }
            }
        }
        content.addView(accepted)
        content.addView(continueButton, buttonParams())
    }

    private fun renderEnable(content: LinearLayout) {
        content.addView(text("Set up your keyboard", 18f, MUTED))
        val manager = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = manager.enabledInputMethodList.any { it.packageName == packageName }
        actionCard(
            content,
            "A. Enable Self Control K",
            if (enabled) "Enabled" else "Pending",
            "Allow the keyboard in Android input settings."
        ) { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        actionCard(
            content,
            "B. Device administrator",
            "Not required",
            "This app does not take Device Administrator privileges or block Android Settings."
        ) { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
        actionCard(
            content,
            "C. Set as Default",
            "Choose",
            "Select Self Control K from Android's keyboard picker."
        ) { manager.showInputMethodPicker() }
        content.addView(button("Continue") {
            preferences.setupContinued = true
            render()
        }, buttonParams())
    }

    private fun renderWorkspace(content: LinearLayout) {
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf("Payment", "Settings", "Turn Off").forEachIndexed { index, title ->
            val tab = button(title) {
                workspaceTab = index
                render()
            }
            tab.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                if (workspaceTab == index) PRIMARY else CARD
            ))
            tabs.addView(tab, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        content.addView(tabs)
        when (workspaceTab) {
            TAB_PAYMENT -> renderPayment(content)
            TAB_SETTINGS -> renderSettings(content)
            else -> renderTurnOff(content)
        }
    }

    private fun renderPayment(content: LinearLayout) {
        content.addView(text("One-time payment — 150 ETB", 18f, MUTED))
        card(content, "Commercial Bank of Ethiopia (CBE)") {
            addView(text("Account Number", 13f, MUTED))
            val accountRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            accountRow.addView(text("1000652460538", 17f, Color.WHITE, bold = true),
                LinearLayout.LayoutParams(0, -2, 1f))
            accountRow.addView(button("Copy") { copy("CBE account", CBE_ACCOUNT) })
            addView(accountRow)
            addView(text("Account Name: Firaol Diriba Senbeta\nAmount: 150 ETB", 14f, Color.WHITE))
        }
        content.addView(text("Transaction number", 14f, Color.WHITE))
        referenceInput = editText("CBE reference (FT…)", singleLine = true)
        content.addView(referenceInput, matchWrap())
        content.addView(text("Upload payment screenshot", 14f, Color.WHITE))
        content.addView(button("Choose screenshot from gallery") {
            galleryPicker.launch("image/*")
        }, buttonParams())
        status = text(if (preferences.isActivated) "Activated on this device." else "Not activated", 14f, MUTED)
        content.addView(status)
        content.addView(button("Verify") { verifyActivation() }, buttonParams())
        val finished = button("Finished") {
            workspaceTab = TAB_SETTINGS
            render()
        }
        finished.isEnabled = preferences.isActivated
        content.addView(finished, buttonParams())
    }

    private fun renderSettings(content: LinearLayout) {
        if (!preferences.isActivated) {
            card(content, "Settings locked") {
                addView(text("Complete the 150 ETB CBE payment on the Payment tab first.", 14f, Color.WHITE))
            }
            return
        }
        content.addView(text("Settings", 20f, Color.WHITE, bold = true))
        content.addView(text("Themes", 14f, MUTED))
        val themeNames = listOf(
            "Pure Black", "Charcoal Dark", "Midnight Blue", "Obsidian Slate"
        )
        val themeValues = KeyboardPreferences.Theme.entries
        themeNames.forEachIndexed { index, name ->
            val selected = themeValues.getOrNull(index) ?: return@forEachIndexed
            val choice = button(if (preferences.theme == selected) "✓ $name" else name) {
                preferences.theme = selected
                render()
            }
            choice.setBackgroundTintList(android.content.res.ColorStateList.valueOf(selected.background))
            content.addView(choice, buttonParams())
        }
        content.addView(text("Keyboard height", 14f, MUTED))
        val heights = KeyboardPreferences.Height.entries
        val heightLabels = listOf("Small (85%)", "Standard (100%)", "Large (115%)")
        val heightRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        heights.forEachIndexed { index, height ->
            val choice = button(heightLabels[index]) {
                preferences.height = height
                render()
            }
            choice.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                if (preferences.height == height) PRIMARY else CARD
            ))
            heightRow.addView(choice, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        content.addView(heightRow)
        content.addView(text("Add restricted words", 14f, MUTED))
        val addRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        newWordInput = editText("Word to restrict", singleLine = true)
        addRow.addView(newWordInput, LinearLayout.LayoutParams(0, dp(52), 1f))
        addRow.addView(button("Add") { addRestrictedWord() })
        content.addView(addRow)
        content.addView(text("Word list is hidden by default.", 13f, MUTED))
        content.addView(button(if (wordsVisible) "Hide words" else "See words") {
            if (wordsVisible) {
                wordsVisible = false
                render()
            } else requestWordsPin()
        }, buttonParams())
        if (wordsVisible) {
            wordsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            content.addView(wordsContainer, matchWrap())
            renderWords()
        }
        content.addView(text("Interactive preview", 16f, Color.WHITE, bold = true))
        val sandbox = editText("Try writing in this box", singleLine = false)
        var editingSandbox = false
        sandbox.doAfterTextChanged { editable ->
            if (editingSandbox || editable == null) return@doAfterTextChanged
            val match = KeywordGuardEngine().firstMatch(editable.toString(), preferences.focusWords)
                ?: return@doAfterTextChanged
            editingSandbox = true
            editable.delete(match.start, match.end)
            editingSandbox = false
            alerts.alert()
        }
        content.addView(sandbox, LinearLayout.LayoutParams(-1, dp(100)))
        content.addView(button("Try keyboard") {
            sandbox.requestFocus()
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(sandbox, InputMethodManager.SHOW_IMPLICIT)
        }, buttonParams())
        content.addView(button("Check restricted words") {
            val match = KeywordGuardEngine().firstMatch(sandbox.text.toString(), preferences.focusWords)
            if (match == null) {
                toast("No restricted word found.")
            } else {
                sandbox.text.delete(match.start, match.end)
                toast("Restricted word removed.")
            }
        }, buttonParams())
    }

    private fun renderTurnOff(content: LinearLayout) {
        content.addView(text("Turn Off", 20f, Color.WHITE, bold = true))
        if (!turnOffUnlocked) {
            card(content, "Protected controls") {
                addView(text("Enter your private unlock key to access keyboard controls.", 14f, Color.WHITE))
                val link = text("@infulanceET", 14f, android.graphics.Color.rgb(56, 189, 248))
                link.setOnClickListener {
                    val telegram = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/infulanceET"))
                    try {
                        startActivity(telegram)
                    } catch (_: android.content.ActivityNotFoundException) {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me")))
                    }
                }
                addView(link)
                val pin = editText("Unlock key", singleLine = true).apply {
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                        android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
                }
                addView(pin, matchWrap())
                addView(button("Unlock") {
                    if (pin.text.toString() == TURN_OFF_KEY) {
                        turnOffUnlocked = true
                        render()
                    } else toast("Incorrect key.")
                }, buttonParams())
            }
            return
        }
        content.addView(button("Turn off Self Control K") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }, buttonParams())
        content.addView(button("Change default keyboard") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }, buttonParams())
    }

    private fun addRestrictedWord() {
        val word = newWordInput.text.toString().trim()
        if (word.isEmpty()) {
            toast("Enter a word first.")
            return
        }
        preferences.focusWords = preferences.focusWords + word
        newWordInput.text.clear()
        if (wordsVisible) render() else toast("Restricted word added.")
    }

    private fun renderWords() {
        if (!::wordsContainer.isInitialized) return
        wordsContainer.removeAllViews()
        preferences.focusWords.sorted().forEach { word ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(text(word, 14f, Color.WHITE), LinearLayout.LayoutParams(0, dp(44), 1f))
            row.addView(button("Remove") {
                preferences.focusWords = preferences.focusWords - word
                render()
            })
            wordsContainer.addView(row)
        }
        if (preferences.focusWords.isEmpty()) {
            wordsContainer.addView(text("No restricted words configured.", 14f, MUTED))
        }
    }

    private fun requestWordsPin() {
        val pin = EditText(this).apply {
            hint = "PIN"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("View restricted words")
            .setMessage("Enter your privacy PIN to reveal the list.")
            .setView(pin)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Show") { _, _ ->
                if (pin.text.toString() == WORDS_PIN) {
                    wordsVisible = true
                    render()
                } else toast("Incorrect PIN.")
            }
            .show()
    }

    private fun verifyActivation() {
        val reference = referenceInput.text.toString()
        status.text = "Verifying CBE receipt…"
        lifecycleScope.launch {
            val result = verifier.verify(reference)
            if (::status.isInitialized) status.text = result.message
            if (result.verified) render()
            else Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_LONG).show()
        }
    }

    private fun actionCard(parent: LinearLayout, title: String, badge: String, description: String, action: () -> Unit) {
        card(parent, title) {
            addView(text(badge, 13f, android.graphics.Color.rgb(56, 189, 248), bold = true))
            addView(text(description, 14f, Color.WHITE))
            addView(button("Open") { action() })
        }
    }

    private fun card(parent: LinearLayout, title: String, build: LinearLayout.() -> Unit) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(CARD, dp(18))
            addView(text(title, 16f, Color.WHITE, bold = true))
            build()
        }
        parent.addView(panel, matchWrap().apply {
            topMargin = dp(8)
            bottomMargin = dp(8)
        })
    }

    private fun editText(hintText: String, singleLine: Boolean) = EditText(this).apply {
        hint = hintText
        isSingleLine = singleLine
        setTextColor(Color.WHITE)
        setHintTextColor(MUTED)
        textSize = 15f
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = rounded(EDIT, dp(12))
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(PRIMARY))
        setOnClickListener { action() }
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun buttonParams() = LinearLayout.LayoutParams(-1, dp(50)).apply {
        setMargins(0, dp(5), 0, dp(5))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2).apply {
        setMargins(0, dp(4), 0, dp(4))
    }

    private fun copy(label: String, value: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        toast("$label copied.")
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val TAB_PAYMENT = 0
        const val TAB_SETTINGS = 1
        const val TURN_OFF_KEY = "4829"
        const val WORDS_PIN = "2948"
        const val CBE_ACCOUNT = "1000652460538"
        const val BACKGROUND = 0xFF0B192C.toInt()
        const val CARD = 0xFF121212.toInt()
        const val EDIT = 0xFF202833.toInt()
        const val MUTED = 0xFFB7C4D5.toInt()
        const val PRIMARY = 0xFF1D7AFC.toInt()
    }
}

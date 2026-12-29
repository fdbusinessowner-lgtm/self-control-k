package com.selfcontrolk.app.ui

import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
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
import com.google.mlkit.vision.common.InputImage
import com.selfcontrolk.app.alerts.VibrationAlertController
import com.selfcontrolk.app.data.KeyboardPreferences
import com.selfcontrolk.app.guard.KeywordGuardEngine
import com.selfcontrolk.app.ime.SelfControlInputMethodService
import com.selfcontrolk.app.payment.PaymentVerifier
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var preferences: KeyboardPreferences
    private lateinit var verifier: PaymentVerifier
    private lateinit var alerts: VibrationAlertController
    private lateinit var root: LinearLayout
    private lateinit var referenceInput: EditText
    private lateinit var paymentStatus: TextView
    private lateinit var sandboxInput: EditText
    private val guard = KeywordGuardEngine()
    private var selectedTab = WorkspaceTab.PAYMENT
    private var turnOffUnlocked = false
    private var wordsVisible = false
    private var filteringSandbox = false
    private var paymentMessage: String? = null
    private var supportContactOpened = false
    private var supportGuidanceReviewed = false

    private val galleryPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    val image = InputImage.fromFilePath(this@MainActivity, uri)
                    val reference = verifier.extractReference(image)
                    if (reference == null) {
                        paymentMessage = "No CBE transaction reference was found."
                        paymentStatus.text = paymentMessage
                    } else {
                        referenceInput.setText(reference)
                        paymentMessage = "Reference found on-device. Verify it below."
                        paymentStatus.text = paymentMessage
                    }
                } catch (_: Exception) {
                    paymentMessage = "Could not read the selected screenshot."
                    paymentStatus.text = paymentMessage
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(11, 25, 44)
        window.navigationBarColor = Color.rgb(11, 25, 44)
        preferences = KeyboardPreferences(this)
        verifier = PaymentVerifier(this, preferences)
        alerts = VibrationAlertController(this)
        if (intent.getBooleanExtra(EXTRA_OPEN_PAYMENT, false)) {
            selectedTab = WorkspaceTab.PAYMENT
        }
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_PAYMENT, false)) {
            selectedTab = WorkspaceTab.PAYMENT
            render()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::root.isInitialized && preferences.onboardingAccepted && setupIsComplete().not()) {
            render()
        }
    }

    private fun render() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PAGE_BACKGROUND)
        }
        when {
            !preferences.onboardingAccepted -> renderOnboarding()
            !setupIsComplete() -> renderSetup()
            else -> renderWorkspace()
        }
        setContentView(root)
    }

    private fun renderOnboarding() {
        root.addView(header("Self Control K", "A private space to build healthier habits"))
        val content = pageScroll()
        content.addView(infoCard("About App", "A private, local-first bilingual (Amharic & English) recovery keyboard built to help you break free from unwanted sexual searches. Everything stays on your phone with silent, vibration-only alerts—no audio, no cloud tracking, and no banking security warnings."))
        content.addView(infoCard("Who This App Is For", "For anyone ready to quit compulsive sexual searching, overcome late-night urges, protect their peace of mind, and rebuild real focus and self-respect."))
        content.addView(infoCard("Purpose of the App", "Helps users eliminate impulsive habits by blocking self-selected trigger words and preventing impulsive switching."))
        content.addView(infoCard("Expected Changes · Day 1 to Day 60", "Days 1–7: Initial challenges, urges, triggers, emotions, and practical coping strategies.\n\nDays 8–14: Habit disruption, managing cravings, and building alternative routines.\n\nDays 15–30: Improving self-control, concentration, productivity, and emotional regulation.\n\nDays 31–60: Strengthening new habits and preventing relapse."))
        content.addView(infoCard("Rules, Fee & Privacy", "One-time fee of 150 ETB to use this platform and apply changes.\n\nይህን platform ለመጠቀም እና ለውጥ ለመቀየር የአንድ ጊዜ ክፍያ 150 ብር ይጠይቃል.\n\nPrivacy: Nothing you type leaves your phone."))
        content.addView(text("Are you sure you want to use this app?", 16f, Color.WHITE))
        val accepted = CheckBox(this).apply {
            text = "I understand and accept"
            setTextColor(Color.WHITE)
            buttonTintList = android.content.res.ColorStateList.valueOf(PRIMARY)
        }
        content.addView(accepted)
        val continueButton = primaryButton("Continue") {
            preferences.onboardingAccepted = true
            render()
        }.apply { isEnabled = false }
        accepted.setOnCheckedChangeListener { _, checked -> continueButton.isEnabled = checked }
        root.addView(scrollable(content), LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(continueButton, pageButtonParams())
    }

    private fun renderSetup() {
        root.addView(header("Self Control K", "Choose your setup options"))
        val content = pageScroll()
        content.addView(infoCard(
            "Temporary keyboard access",
            "Continuing gives you four minutes of keyboard access before the app opens the payment page. You can add another four minutes there or verify payment. Device Admin is optional, and Android remains in control of keyboard selection and app removal."
        ))
        content.addView(infoCard("A · Enable Self Control K", "Allow the keyboard in Android input method settings."))
        content.addView(statusBadge(if (keyboardEnabled()) "Enabled" else "Pending"))
        content.addView(secondaryButton("Open keyboard settings") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })

        content.addView(infoCard(
            "B · Enable Device Admin",
            "Android will show its system confirmation. If you activate it, Self Control K can request a screen lock. You can cancel or deactivate Device Admin later in Android settings; it does not prevent uninstalling the app or changing keyboards."
        ))
        content.addView(statusBadge(if (deviceAdminEnabled()) "Enabled" else "Pending"))
        content.addView(secondaryButton("Enable Device Admin") {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent())
                putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Allow Self Control K to request Android to lock this device's screen. Activation is optional and can be canceled."
                )
            }
            startActivity(intent)
        }.apply { isEnabled = !deviceAdminEnabled() })

        content.addView(infoCard("C · Set as Default", "Choose Self Control K as your active keyboard."))
        content.addView(statusBadge(if (keyboardIsDefault()) "Enabled" else "Pending"))
        content.addView(secondaryButton("Choose default keyboard") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        })
        root.addView(scrollable(content), LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(primaryButton("Continue to workspace") {
            preferences.setupComplete = true
            preferences.grantInitialTemporaryAccess()
            selectedTab = WorkspaceTab.PAYMENT
            render()
        }, pageButtonParams())
    }

    private fun renderWorkspace() {
        root.addView(header("Self Control K", when (selectedTab) {
            WorkspaceTab.PAYMENT -> "Payment"
            WorkspaceTab.SETTINGS -> "Settings"
            WorkspaceTab.TURN_OFF -> "Turn Off"
        }))
        val content = pageScroll()
        when (selectedTab) {
            WorkspaceTab.PAYMENT -> renderPayment(content)
            WorkspaceTab.SETTINGS -> renderSettings(content)
            WorkspaceTab.TURN_OFF -> renderTurnOff(content)
        }
        root.addView(scrollable(content), LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bottomNavigation(), LinearLayout.LayoutParams(-1, dp(68)))
    }

    private fun renderPayment(content: LinearLayout) {
        content.addView(text("One-time payment · 150 ETB", 20f, Color.WHITE, bold = true))
        content.addView(text("Your activation is stored on this device.", 14f, MUTED))
        content.addView(card().apply {
            addView(text("Commercial Bank of Ethiopia (CBE)", 17f, Color.WHITE, bold = true))
            val accountRow = LinearLayout(this@MainActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
            }
            accountRow.addView(text("1000652460538", 18f, Color.WHITE, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
            accountRow.addView(secondaryButton("Copy") { copyAccount() })
            addView(accountRow)
            addView(text("Account name · Firaol Diriba Senbeta", 14f, MUTED))
            addView(text("Amount · 150 ETB", 14f, MUTED))
        })
        content.addView(text("Transaction number", 14f, MUTED))
        referenceInput = inputField("CBE reference (FT…)", InputType.TYPE_CLASS_TEXT)
        content.addView(referenceInput, matchWrap())
        content.addView(text("Upload payment screenshot", 14f, MUTED))
        content.addView(secondaryButton("Choose screenshot from gallery") {
            galleryPicker.launch("image/*")
        })
        paymentStatus = text(
            paymentMessage ?: if (preferences.isActivated) "Payment verified on this device." else "Waiting for payment verification.",
            14f,
            MUTED
        )
        content.addView(paymentStatus)
        if (!preferences.isActivated) {
            val remainingMillis = preferences.temporaryAccessRemainingMillis()
            val remainingMinutes = (remainingMillis + 59_999L) / 60_000L
            content.addView(text(
                if (remainingMillis > 0) {
                    "Temporary keyboard access: about $remainingMinutes minute(s) remaining."
                } else {
                    "Temporary keyboard access has ended. Add time or verify payment to continue."
                },
                14f,
                MUTED
            ))
            content.addView(secondaryButton("Add 4 Minutes") {
                preferences.addTemporaryAccess()
                paymentMessage = "Four more minutes of keyboard access have been added."
                selectedTab = WorkspaceTab.PAYMENT
                render()
            })
        }
        content.addView(primaryButton("Verify payment") { verifyActivation() })
        content.addView(primaryButton("Finished") {
            selectedTab = WorkspaceTab.SETTINGS
            render()
        }.apply { isEnabled = preferences.isActivated })
    }

    private fun renderSettings(content: LinearLayout) {
        if (!preferences.isActivated) {
            content.addView(infoCard("Settings are locked", "Complete the 150 ETB CBE payment on the Payment tab to unlock keyboard settings."))
            content.addView(primaryButton("Go to Payment") {
                selectedTab = WorkspaceTab.PAYMENT
                render()
            })
            return
        }
        content.addView(text("Themes", 18f, Color.WHITE, bold = true))
        KeyboardPreferences.Theme.entries.forEach { theme ->
            content.addView(choiceCard(
                title = theme.label,
                detail = "Background · key · accent",
                selected = preferences.theme == theme,
                swatch = theme.background
            ) {
                preferences.theme = theme
                render()
            })
        }

        content.addView(text("Keyboard height", 18f, Color.WHITE, bold = true))
        val heights = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        KeyboardPreferences.Height.entries.forEach { height ->
            heights.addView(choiceButton("${height.label}\n${(height.scale * 100).toInt()}%") {
                preferences.height = height
                render()
            }, LinearLayout.LayoutParams(0, dp(56), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
        }
        content.addView(heights)

        content.addView(text("Add restricted words", 18f, Color.WHITE, bold = true))
        val addRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val wordInput = inputField("Type a word", InputType.TYPE_CLASS_TEXT)
        addRow.addView(wordInput, LinearLayout.LayoutParams(0, dp(54), 1f))
        addRow.addView(secondaryButton("Add") {
            val word = wordInput.text.toString().trim()
            if (word.isEmpty()) toast("Enter a word first.")
            else {
                preferences.focusWords = preferences.focusWords + word
                wordInput.text.clear()
                render()
            }
        })
        content.addView(addRow)
        content.addView(secondaryButton(if (wordsVisible) "Hide words" else "See words") {
            if (wordsVisible) {
                wordsVisible = false
                render()
            } else requestWordVisibility()
        })
        if (wordsVisible) {
            preferences.focusWords.sorted().forEach { word ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                row.addView(text(word, 15f, Color.WHITE), LinearLayout.LayoutParams(0, dp(44), 1f))
                row.addView(secondaryButton("Remove") {
                    preferences.focusWords = preferences.focusWords - word
                    render()
                })
                content.addView(row)
            }
            if (preferences.focusWords.isEmpty()) content.addView(text("No restricted words added.", 14f, MUTED))
        }

        content.addView(text("Try your keyboard", 18f, Color.WHITE, bold = true))
        content.addView(secondaryButton("Try keyboard") {
            sandboxInput.requestFocus()
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(sandboxInput, InputMethodManager.SHOW_IMPLICIT)
        })
        sandboxInput = inputField("Try writing in this box", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply {
            minLines = 3
            maxLines = 5
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(editable: Editable?) {
                    if (filteringSandbox || editable == null) return
                    val match = guard.firstMatch(editable, preferences.focusWords) ?: return
                    filteringSandbox = true
                    editable.delete(match.start, match.end)
                    filteringSandbox = false
                    alerts.alert()
                    toast("Restricted word removed.")
                }
            })
        }
        content.addView(sandboxInput, LinearLayout.LayoutParams(-1, dp(112)))
    }

    private fun renderTurnOff(content: LinearLayout) {
        if (!turnOffUnlocked) {
            content.addView(infoCard(
                "Turn Off controls are protected",
                "If you want help before changing these settings, contact @infulanceET on Telegram and review the guidance. The app cannot verify messages or advice."
            ))
            content.addView(secondaryButton("Message @infulanceET on Telegram") {
                supportContactOpened = true
                val telegram = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/infulanceET"))
                try {
                    startActivity(telegram)
                } catch (_: android.content.ActivityNotFoundException) {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me")))
                }
            })
            if (supportContactOpened && !supportGuidanceReviewed) {
                content.addView(primaryButton("Continue after reviewing guidance") {
                    supportGuidanceReviewed = true
                    render()
                })
            }
            if (supportGuidanceReviewed) {
                content.addView(infoCard(
                    "Unlock Turn Off controls",
                    "Enter your private access key to open Android's keyboard and Device Admin settings."
                ))
                val keyInput = inputField(
                    "Access key",
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                )
                content.addView(keyInput, matchWrap())
                content.addView(primaryButton("Unlock Turn Off controls") {
                    if (keyInput.text.toString() == INTERNAL_MASTER_KEY) {
                        turnOffUnlocked = true
                        render()
                    } else {
                        keyInput.text.clear()
                        toast("Access key not accepted.")
                    }
                })
            }
            return
        }
        content.addView(text("Turn Off controls", 20f, Color.WHITE, bold = true))
        content.addView(infoCard("Keyboard", "Android controls which keyboard is enabled and selected."))
        content.addView(primaryButton("Open keyboard settings") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        content.addView(infoCard("Device Admin", "You can deactivate Self Control K device admin at any time in Android settings."))
        content.addView(secondaryButton("Turn off Device Admin") {
            val manager = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val component = adminComponent()
            if (manager.isAdminActive(component)) manager.removeActiveAdmin(component)
            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        })
        content.addView(secondaryButton("Change default keyboard") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        })
        content.addView(secondaryButton("Lock this page") {
            turnOffUnlocked = false
            render()
        })
    }

    private fun bottomNavigation(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(8), dp(6), dp(8), dp(6))
        WorkspaceTab.entries.forEach { tab ->
            val button = choiceButton(tab.label) {
                selectedTab = tab
                render()
            }
            button.setTextColor(if (tab == selectedTab) Color.WHITE else MUTED)
            button.background = roundedBackground(if (tab == selectedTab) PRIMARY else CARD, dp(14))
            addView(button, LinearLayout.LayoutParams(0, -1, 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            })
        }
    }

    private fun requestWordVisibility() {
        val pin = inputField("Turn-Off PIN", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        android.app.AlertDialog.Builder(this)
            .setTitle("Reveal restricted words")
            .setMessage("Enter the Turn-Off PIN to reveal your private word list.")
            .setView(pin)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Reveal") { _, _ ->
                if (pin.text.toString() == WORD_LIST_PIN) {
                    wordsVisible = true
                    render()
                } else toast("PIN not accepted.")
            }
            .show()
    }

    private fun verifyActivation() {
        val reference = referenceInput.text.toString()
        paymentMessage = "Verifying CBE receipt…"
        paymentStatus.text = "Verifying CBE receipt…"
        lifecycleScope.launch {
            val result = verifier.verify(reference)
            paymentMessage = result.message
            paymentStatus.text = result.message
            if (result.verified) {
                selectedTab = WorkspaceTab.PAYMENT
                render()
            } else toast(result.message)
        }
    }

    private fun setupIsComplete(): Boolean = preferences.setupComplete

    private fun keyboardEnabled(): Boolean =
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .enabledInputMethodList.any { it.packageName == packageName && it.serviceName == SelfControlInputMethodService::class.java.name }

    private fun keyboardIsDefault(): Boolean =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.startsWith("$packageName/") == true

    private fun deviceAdminEnabled(): Boolean =
        (getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager).isAdminActive(adminComponent())

    private fun adminComponent() = ComponentName(this, ScDeviceAdminReceiver::class.java)

    private fun copyAccount() {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("CBE account", CBE_ACCOUNT))
        toast("CBE account copied.")
    }

    private fun header(title: String, subtitle: String): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(16))
            setBackgroundColor(PAGE_BACKGROUND)
            addView(text(title, 26f, Color.WHITE, bold = true))
            addView(text(subtitle, 14f, MUTED))
        }

    private fun pageScroll(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(18))
        }
    }

    private fun scrollable(content: View): ScrollView = ScrollView(this).apply {
        isFillViewport = false
        addView(content)
    }

    private fun infoCard(title: String, detail: String): View = card().apply {
        addView(text(title, 16f, Color.WHITE, bold = true))
        addView(text(detail, 14f, MUTED))
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = roundedBackground(CARD, dp(18))
        layoutParams = matchWrap().apply { setMargins(0, dp(6), 0, dp(6)) }
    }

    private fun choiceCard(title: String, detail: String, selected: Boolean, swatch: Int, action: () -> Unit): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedBackground(if (selected) SELECTED_CARD else CARD, dp(16))
            layoutParams = matchWrap().apply { setMargins(0, dp(4), 0, dp(4)) }
            val colorDot = View(this@MainActivity).apply {
                background = roundedBackground(swatch, dp(12))
            }
            addView(colorDot, LinearLayout.LayoutParams(dp(28), dp(28)))
            val labels = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
                addView(text(title, 15f, Color.WHITE, bold = true))
                addView(text(detail, 12f, MUTED))
            }
            addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            addView(text(if (selected) "Selected" else "Choose", 12f, if (selected) PRIMARY else MUTED))
            setOnClickListener { action() }
        }

    private fun statusBadge(value: String): TextView = text(value, 12f, if (value == "Enabled") PRIMARY else MUTED).apply {
        setPadding(dp(10), dp(6), dp(10), dp(6))
        background = roundedBackground(CARD, dp(20))
    }

    private fun choiceButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBackground(CARD, dp(14))
            setOnClickListener { action() }
        }

    private fun primaryButton(label: String, action: () -> Unit): Button = button(label, PRIMARY, action)

    private fun secondaryButton(label: String, action: () -> Unit): Button = button(label, CARD, action)

    private fun button(label: String, color: Int, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBackground(color, dp(14))
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener { action() }
        }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(5), 0, dp(5))
        }

    private fun inputField(hintText: String, type: Int) = EditText(this).apply {
        hint = hintText
        inputType = type
        setSingleLine((type and InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0)
        textSize = 15f
        setTextColor(Color.WHITE)
        setHintTextColor(MUTED)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = roundedBackground(CARD, dp(14))
    }

    private fun pageButtonParams() = LinearLayout.LayoutParams(-1, dp(54)).apply {
        setMargins(dp(16), dp(8), dp(16), dp(18))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2).apply {
        setMargins(0, dp(4), 0, dp(4))
    }

    private fun roundedBackground(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private enum class WorkspaceTab(val label: String) {
        PAYMENT("Payment"),
        SETTINGS("Settings"),
        TURN_OFF("Turn Off")
    }

    private companion object {
        const val PAGE_BACKGROUND = 0xFF0B192C.toInt()
        const val CARD = 0xFF121212.toInt()
        const val SELECTED_CARD = 0xFF172A43.toInt()
        const val PRIMARY = 0xFF1D7AFC.toInt()
        const val MUTED = 0xFFB7C2D0.toInt()
        const val CBE_ACCOUNT = "1000652460538"
        const val EXTRA_OPEN_PAYMENT = "com.selfcontrolk.app.OPEN_PAYMENT"
        const val INTERNAL_MASTER_KEY = "4829"
        const val WORD_LIST_PIN = "2948"
    }
}

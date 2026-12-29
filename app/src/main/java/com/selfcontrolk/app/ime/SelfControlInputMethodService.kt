package com.selfcontrolk.app.ime

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.inputmethodservice.InputMethodService
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.selfcontrolk.app.alerts.VibrationAlertController
import com.selfcontrolk.app.data.KeyboardPreferences
import com.selfcontrolk.app.guard.BankingBypassPolicy
import com.selfcontrolk.app.guard.KeywordGuardEngine

class SelfControlInputMethodService : InputMethodService() {
    private val preferences by lazy { KeyboardPreferences(this) }
    private val guard = KeywordGuardEngine()
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var alerts: VibrationAlertController
    private lateinit var root: LinearLayout
    private lateinit var strip: LinearLayout
    private var blocked = false
    private var bypassFiltering = false
    private var shift = false
    private var capsLock = false
    private var symbols = false
    private var mode = 0
    private var emojiCategory = "Recents"
    private var selectedOrder = 0
    private var latestAmharicBase = ""

    override fun onCreate() {
        super.onCreate()
        alerts = VibrationAlertController(this)
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        bypassFiltering = BankingBypassPolicy.shouldBypass(attribute, preferences.bankingPackages)
        blocked = false
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        bypassFiltering = BankingBypassPolicy.shouldBypass(info, preferences.bankingPackages)
        scheduleAccessExpiry()
        renderKeyboard()
        updateStrip()
    }

    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setBackgroundColor(preferences.theme.background)
        }
        strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        root.addView(strip, LinearLayout.LayoutParams(-1, dp(42)))
        renderKeyboard()
        return root
    }

    private fun renderKeyboard() {
        while (root.childCount > 1) root.removeViewAt(1)
        root.setBackgroundColor(preferences.theme.background)
        if (!preferences.hasKeyboardAccess()) {
            addRow(listOf("Temporary access ended", "Open payment"), listOf({}, { openPaymentPage() }))
            return
        }
        if (mode == 3) {
            renderEmojiPanel()
            return
        }
        addRow(listOf("📋", "😀", "EN / አማ"), listOf({ pasteClipboard() }, { mode = 3; renderKeyboard() }, { mode = (mode + 1) % 3; renderKeyboard() }))
        when (mode) {
            0 -> renderEnglish()
            1 -> renderAmharicPhonetic()
            else -> renderAmharicGrid()
        }
    }

    private fun renderEnglish() {
        if (!bypassFiltering) updateSuggestions()
        val letterRows = if (symbols) {
            listOf(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                listOf("@", "#", "$", "%", "&", "-", "+", "(", ")"),
                listOf("*", "\"", "'", ":", ";", "!", "?", "⌫"))
        } else {
            listOf("qwertyuiop".map { it.toString() }, "asdfghjkl".map { it.toString() }, "zxcvbnm".map { it.toString() })
        }
        letterRows.forEachIndexed { index, row ->
            val keys = if (!symbols && index == 2) listOf("⇧") + row + "⌫" else row
            addKeyRow(keys) { key ->
                when (key) {
                    "⇧" -> { if (shift) capsLock = !capsLock else shift = true; renderKeyboard() }
                    "⌫" -> backspace()
                    else -> {
                        val output = if (key.length == 1 && key[0].isLetter() && (shift || capsLock)) key.uppercase() else key
                        commit(output)
                        if (!capsLock) shift = false
                    }
                }
            }
        }
        addKeyRow(listOf("?123", "📋", ",", "English", ".", "↵")) { key ->
            when (key) {
                "?123" -> { symbols = !symbols; renderKeyboard() }
            "📋" -> pasteClipboard()
                "↵" -> performEditorAction()
                "English" -> commit(" ")
                else -> commit(key)
            }
        }
    }

    private fun renderAmharicPhonetic() {
        addSuggestionCandidates()
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEach { row ->
            addKeyRow(row.map { it.toString() }) { key ->
                val base = phoneticBases[key] ?: return@addKeyRow
                latestAmharicBase = base
                commit(geezOrder(base, 0))
                updateStrip()
            }
        }
        addKeyRow(listOf("ABC", "፡", " ", "⌫", "↵")) { key ->
            when (key) {
                "ABC" -> { mode = 0; renderKeyboard() }
                "⌫" -> backspace()
                "↵" -> performEditorAction()
                else -> commit(if (key == " ") " " else key)
            }
        }
    }

    private fun renderAmharicGrid() {
        addKeyRow((1..7).map { it.toString() }) { key ->
            selectedOrder = key.toInt() - 1
            updateStrip()
        }
        listOf("ህልምስር", "ቅብትንእ", "ክውይድግ", "ፍፕጽጥች").forEach { row ->
            addKeyRow(row.map { it.toString() }) { key ->
                latestAmharicBase = key
                commit(geezOrder(key, selectedOrder))
            }
        }
        addKeyRow(listOf("ABC", "፡", " ", "⌫", "↵")) { key ->
            when (key) {
                "ABC" -> { mode = 0; renderKeyboard() }
                "⌫" -> backspace()
                "↵" -> performEditorAction()
                else -> commit(if (key == " ") " " else key)
            }
        }
    }

    private fun renderEmojiPanel() {
        addKeyRow(listOf("Recents", "Smileys", "Gestures", "Hearts", "Objects", "Symbols")) { category ->
            emojiCategory = category
            renderKeyboard()
        }
        val emojis = emojiSets[emojiCategory] ?: emojiSets.getValue("Recents")
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        emojis.chunked(7).forEach { row ->
            grid.addView(buildKeyRow(row) { commit(it) }, LinearLayout.LayoutParams(-1, dp(42)))
        }
        root.addView(android.widget.ScrollView(this).apply {
            isFillViewport = false
            addView(grid)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        addKeyRow(listOf("ABC", "⌫")) { key ->
            if (key == "ABC") { mode = 0; renderKeyboard() } else backspace()
        }
    }

    private fun addSuggestionCandidates() {
        val candidates = if (latestAmharicBase.isEmpty()) listOf("ሀ", "ሁ", "ሂ", "ሃ", "ሄ", "ህ", "ሆ")
        else (0..6).map { geezOrder(latestAmharicBase, it) }
        addKeyRow(candidates.take(7)) { commit(it) }
    }

    private fun updateStrip() {
        if (!::strip.isInitialized) return
        strip.removeAllViews()
        if (!preferences.hasKeyboardAccess()) {
            strip.addView(label("Temporary access ended", Color.LTGRAY), LinearLayout.LayoutParams(0, -1, 1f))
            return
        }
        if (blocked) {
            strip.addView(label("Blocked", preferences.theme.accent), LinearLayout.LayoutParams(0, -1, 1f))
            return
        }
        if (bypassFiltering) {
            strip.addView(label("Banking/password protections bypassed", Color.LTGRAY), LinearLayout.LayoutParams(0, -1, 1f))
            return
        }
        if (mode == 1 && latestAmharicBase.isNotEmpty()) {
            (0..2).map { geezOrder(latestAmharicBase, it) }.forEach { candidate ->
                strip.addView(actionLabel(candidate) { commit(candidate) }, LinearLayout.LayoutParams(0, -1, 1f))
            }
        } else if (mode == 0) {
            updateSuggestions()
        } else {
            strip.addView(label("Self Control K", Color.LTGRAY), LinearLayout.LayoutParams(0, -1, 1f))
        }
    }

    private fun updateSuggestions() {
        if (!::strip.isInitialized || blocked || bypassFiltering || mode != 0) return
        strip.removeAllViews()
        val token = currentToken()
        val suggestions = when {
            token.isBlank() -> listOf("the", "and", "you")
            else -> listOf(token, token.replaceFirstChar { it.uppercase() }, "$token's")
        }.filterNot { guard.containsRestrictedWord(it, preferences.focusWords) }.take(3)
        suggestions.forEach { suggestion ->
            strip.addView(actionLabel(suggestion) { replaceCurrentToken(token, suggestion) }, LinearLayout.LayoutParams(0, -1, 1f))
        }
        if (suggestions.isEmpty()) strip.addView(label("", Color.WHITE), LinearLayout.LayoutParams(0, -1, 1f))
    }

    private fun currentToken(): String {
        val before = currentInputConnection?.getTextBeforeCursor(40, 0)?.toString().orEmpty()
        return before.takeLastWhile { it.isLetterOrDigit() || it == '\'' }
    }

    private fun addRow(labels: List<String>, actions: List<() -> Unit>) {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
        labels.forEachIndexed { index, text ->
            val button = keyButton(text)
            button.setOnClickListener { actions[index]() }
            row.addView(button, LinearLayout.LayoutParams(0, -1, 1f).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            })
        }
        root.addView(row, LinearLayout.LayoutParams(-1, dp(44)))
    }

    private fun addKeyRow(keys: List<String>, action: (String) -> Unit) {
        root.addView(buildKeyRow(keys, action), LinearLayout.LayoutParams(-1, dp((42 * preferences.height.scale).toInt())))
    }

    private fun buildKeyRow(keys: List<String>, action: (String) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
        keys.forEach { key ->
            val button = keyButton(key)
            if (key == "⌫") installRepeatBackspace(button)
            button.setOnClickListener { action(key) }
            row.addView(button, LinearLayout.LayoutParams(0, -1, 1f).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            })
        }
        return row
    }

    private fun keyButton(text: String): Button = Button(this).apply {
        this.text = text
        textSize = if (text.length > 4) 11f else 17f
        isAllCaps = false
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.NORMAL)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(
            if (text == "↵" || text == "⇧") preferences.theme.accent else preferences.theme.key
        ))
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(1), 0, dp(1), 0)
    }

    private fun label(text: String, color: Int) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(color)
        gravity = Gravity.CENTER
    }

    private fun actionLabel(text: String, action: () -> Unit) = label(text, Color.WHITE).apply {
        setOnClickListener { action() }
    }

    private fun commit(text: String) {
        if (!preferences.hasKeyboardAccess()) {
            renderKeyboard()
            openPaymentPage()
            return
        }
        val connection = currentInputConnection ?: return
        connection.commitText(text, 1)
        blocked = false
        if (!bypassFiltering) {
            val before = connection.getTextBeforeCursor(80, 0)?.toString().orEmpty()
            val match = guard.findSuffixMatch(before, preferences.focusWords)
            if (match != null) {
                val trailing = before.substring(match.end)
                connection.deleteSurroundingText(before.length - match.start, 0)
                if (trailing.isNotEmpty()) connection.commitText(trailing, 1)
                showBlocked()
                alerts.alert()
                return
            }
        }
        updateStrip()
    }

    private fun backspace() {
        currentInputConnection?.deleteSurroundingText(1, 0)
        blocked = false
        updateStrip()
    }

    private fun pasteClipboard() {
        if (!preferences.hasKeyboardAccess()) {
            renderKeyboard()
            openPaymentPage()
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val pasted = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (!bypassFiltering && guard.containsRestrictedWord(pasted, preferences.focusWords)) {
            showBlocked()
            alerts.alert()
            return
        }
        currentInputConnection?.commitText(pasted, 1)
    }

    private fun replaceCurrentToken(token: String, suggestion: String) {
        if (token.isNotEmpty()) currentInputConnection?.deleteSurroundingText(token.length, 0)
        commit(suggestion)
    }

    private fun installRepeatBackspace(button: Button) {
        var repeating = false
        val repeat = object : Runnable {
            override fun run() {
                if (!repeating) return
                backspace()
                mainHandler.postDelayed(this, 55)
            }
        }
        button.setOnTouchListener { _, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    repeating = true
                    mainHandler.postDelayed(repeat, 450)
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    repeating = false
                    mainHandler.removeCallbacks(repeat)
                }
            }
            false
        }
    }

    private fun performEditorAction() {
        if (!preferences.hasKeyboardAccess()) {
            renderKeyboard()
            openPaymentPage()
            return
        }
        val connection = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val action = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        if (!bypassFiltering && action in setOf(
                EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_GO,
                EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_DONE
            )
        ) {
            val before = connection.getTextBeforeCursor(512, 0)?.toString().orEmpty()
            if (guard.containsRestrictedWord(before, preferences.focusWords)) {
                showBlocked()
                alerts.alert()
                return
            }
        }
        if (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) {
            connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        } else {
            connection.performEditorAction(action)
        }
    }

    private fun showBlocked() {
        blocked = true
        updateStrip()
    }

    private fun openSettings() {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun scheduleAccessExpiry() {
        mainHandler.removeCallbacks(accessExpiryRunnable)
        val remaining = preferences.temporaryAccessRemainingMillis()
        if (!preferences.isActivated && remaining > 0) {
            mainHandler.postDelayed(accessExpiryRunnable, remaining)
        } else if (!preferences.hasKeyboardAccess()) {
            mainHandler.post(accessExpiryRunnable)
        }
    }

    private val accessExpiryRunnable = Runnable {
        if (!preferences.hasKeyboardAccess()) {
            renderKeyboard()
            openPaymentPage()
        } else {
            scheduleAccessExpiry()
        }
    }

    private fun openPaymentPage() {
        val intent = Intent(this, com.selfcontrolk.app.ui.MainActivity::class.java).apply {
            putExtra("com.selfcontrolk.app.OPEN_PAYMENT", true)
            addFlags(
                android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                    android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        startActivity(intent)
    }

    private fun geezOrder(base: String, order: Int): String {
        val orders = geezOrders[base] ?: return base
        return orders[order.coerceIn(0, 6)]
    }

    private val phoneticBases = mapOf(
        "h" to "ህ", "l" to "ል", "m" to "ም", "s" to "ስ", "r" to "ር",
        "q" to "ቅ", "b" to "ብ", "t" to "ት", "n" to "ን", "a" to "እ",
        "k" to "ክ", "w" to "ው", "y" to "ይ", "d" to "ድ", "g" to "ግ",
        "f" to "ፍ", "p" to "ፕ", "c" to "ጽ", "j" to "ጥ", "x" to "ች",
        "e" to "እ", "o" to "ው", "u" to "ው", "v" to "ፍ", "z" to "ዝ"
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private val geezOrders = mapOf(
        "ህ" to listOf("ሀ", "ሁ", "ሂ", "ሃ", "ሄ", "ህ", "ሆ"),
        "ል" to listOf("ለ", "ሉ", "ሊ", "ላ", "ሌ", "ል", "ሎ"),
        "ም" to listOf("መ", "ሙ", "ሚ", "ማ", "ሜ", "ም", "ሞ"),
        "ስ" to listOf("ሰ", "ሱ", "ሲ", "ሳ", "ሴ", "ስ", "ሶ"),
        "ር" to listOf("ረ", "ሩ", "ሪ", "ራ", "ሬ", "ር", "ሮ"),
        "ቅ" to listOf("ቀ", "ቁ", "ቂ", "ቃ", "ቄ", "ቅ", "ቆ"),
        "ብ" to listOf("በ", "ቡ", "ቢ", "ባ", "ቤ", "ብ", "ቦ"),
        "ት" to listOf("ተ", "ቱ", "ቲ", "ታ", "ቴ", "ት", "ቶ"),
        "ን" to listOf("ነ", "ኑ", "ኒ", "ና", "ኔ", "ን", "ኖ"),
        "እ" to listOf("አ", "ኡ", "ኢ", "ኣ", "ኤ", "እ", "ኦ"),
        "ክ" to listOf("ከ", "ኩ", "ኪ", "ካ", "ኬ", "ክ", "ኮ"),
        "ው" to listOf("ወ", "ዉ", "ዊ", "ዋ", "ዌ", "ው", "ዎ"),
        "ይ" to listOf("የ", "ዩ", "ዪ", "ያ", "ዬ", "ይ", "ዮ"),
        "ድ" to listOf("ደ", "ዱ", "ዲ", "ዳ", "ዴ", "ድ", "ዶ"),
        "ግ" to listOf("ገ", "ጉ", "ጊ", "ጋ", "ጌ", "ግ", "ጎ"),
        "ፍ" to listOf("ፈ", "ፉ", "ፊ", "ፋ", "ፌ", "ፍ", "ፎ"),
        "ፕ" to listOf("ፐ", "ፑ", "ፒ", "ፓ", "ፔ", "ፕ", "ፖ"),
        "ጽ" to listOf("ጸ", "ጹ", "ጺ", "ጻ", "ጼ", "ጽ", "ጾ"),
        "ጥ" to listOf("ጠ", "ጡ", "ጢ", "ጣ", "ጤ", "ጥ", "ጦ"),
        "ች" to listOf("ቸ", "ቹ", "ቺ", "ቻ", "ቼ", "ች", "ቾ")
    )

    private val emojiSets = mapOf(
        "Recents" to listOf("😀", "❤️", "👍", "🙏", "😂", "✨"),
        "Smileys" to listOf("😀", "😃", "😄", "😁", "😅", "😂", "🙂", "😉", "😍", "🤔", "😭", "😎", "🥳", "😴"),
        "Gestures" to listOf("👋", "👌", "✌️", "🤞", "🤟", "🤘", "👏", "🙌", "🙏", "👍", "👎", "💪"),
        "Hearts" to listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "💔", "💕", "💖", "💗"),
        "Objects" to listOf("📱", "💻", "⌚", "📷", "💡", "📚", "✏️", "🎁", "☕", "🔑", "🚗", "🏠"),
        "Symbols" to listOf("✅", "❌", "⭐", "✨", "🔥", "💯", "⚠️", "♻️", "©️", "™️", "∞", "❤️")
    )
}

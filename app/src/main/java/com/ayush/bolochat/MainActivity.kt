package com.ayush.bolochat

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.ArrayDeque
import java.util.Locale

private val Ink = Color(0xFF090F1A)
private val Raised = Color(0xFF1A293B)
private val Mint = Color(0xFF43D9B2)
private val MintSoft = Color(0xFFB6F4E3)
private val PrimaryText = Color(0xFFF4F7FB)
private val SecondaryText = Color(0xFFAAB7C8)
private val Amber = Color(0xFFFFC66D)
private const val PREFS = "bolo_chat_settings"
private const val KEY_AUTO_READ = "auto_read"
private const val KEY_RATE = "speech_rate"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { BoloTheme { BoloChatScreen() } }
    }
}

@Composable
private fun BoloTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Mint, onPrimary = Ink, secondary = MintSoft,
        background = Ink, onBackground = PrimaryText,
        surface = Raised, onSurface = PrimaryText,
        surfaceVariant = Raised, onSurfaceVariant = SecondaryText
    ), content = content)
}

@Composable
private fun BoloChatScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val translator = remember { HindiTranslator() }
    val voice = remember { HindiVoice(context) }
    var serviceEnabled by remember { mutableStateOf(isReaderEnabled(context)) }
    var autoRead by remember { mutableStateOf(prefs(context).getBoolean(KEY_AUTO_READ, false)) }
    var rate by remember { mutableFloatStateOf(prefs(context).getFloat(KEY_RATE, 1f)) }
    var input by remember { mutableStateOf("I'll reach in 10 minutes. Please wait.") }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Try a sample to check translation and voice.") }
    var loading by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) serviceEnabled = isReaderEnabled(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        onDispose { translator.close(); voice.close() }
    }
    LaunchedEffect(rate) { voice.setRate(rate) }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF101D2D), Ink, Color(0xFF080D15))))) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .padding(top = 52.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = Color(0xFF1B3D3A), shape = RoundedCornerShape(16.dp), modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.ChatBubble, null, tint = Mint) }
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("BoloChat AI", color = PrimaryText, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("HINDI MESSAGE COMPANION", color = SecondaryText, fontSize = 9.sp, letterSpacing = 1.3.sp)
                }
                Surface(color = Color(0xFF263546), shape = CircleShape) {
                    Text("BETA", color = Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Your chats. Your language.", color = PrimaryText, fontSize = 27.sp, fontWeight = FontWeight.Bold, lineHeight = 33.sp)
                Text("Let BoloChat translate visible WhatsApp messages into Hindi and read them aloud.", color = SecondaryText, fontSize = 14.sp, lineHeight = 21.sp)
            }

            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF172838)), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Connection status", color = SecondaryText, fontSize = 12.sp)
                            Text(when {
                                !serviceEnabled -> "Setup needed"
                                autoRead -> "Ready to monitor WhatsApp"
                                else -> "Access granted · reading paused"
                            }, color = PrimaryText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        Surface(color = if (serviceEnabled && autoRead) Color(0xFF1D4A3D) else Color(0xFF4A3D2B), shape = CircleShape) {
                            Text(if (serviceEnabled && autoRead) "ON" else "OFF", color = if (serviceEnabled && autoRead) MintSoft else Amber,
                                fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                        }
                    }
                    HorizontalDivider(color = Color(0xFF2A3D50))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (serviceEnabled) Icons.Rounded.Lock else Icons.Rounded.SettingsAccessibility, null, tint = if (serviceEnabled) Mint else Amber)
                        Text(if (serviceEnabled) "Accessibility permission granted" else "Accessibility permission not enabled",
                            color = SecondaryText, fontSize = 12.sp, modifier = Modifier.padding(start = 9.dp).weight(1f))
                    }
                    if (!serviceEnabled) {
                        Button(onClick = { openAccessibilitySettings(context) }, modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) {
                            Text("Enable accessibility access", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Raised), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SettingsAccessibility, null, tint = Mint)
                        Text("  WhatsApp reading", color = PrimaryText, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Switch(checked = autoRead, enabled = serviceEnabled, onCheckedChange = {
                            autoRead = it
                            prefs(context).edit().putBoolean(KEY_AUTO_READ, it).apply()
                        })
                    }
                    Text(if (!serviceEnabled) "Enable the BoloChat service in Android Settings first."
                        else "When enabled, BoloChat checks visible WhatsApp text for newly appearing incoming-message candidates.",
                        color = SecondaryText, fontSize = 12.sp, lineHeight = 18.sp)
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF152A32)), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Language, null, tint = MintSoft)
                        Text("  Translation & voice check", color = PrimaryText, fontWeight = FontWeight.SemiBold)
                    }
                    Text("Test a message before connecting WhatsApp. The first translation may download a language model.",
                        color = SecondaryText, fontSize = 12.sp, lineHeight = 18.sp)
                    OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth(),
                        minLines = 2, maxLines = 4, shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = PrimaryText, unfocusedTextColor = PrimaryText,
                            focusedBorderColor = Mint, unfocusedBorderColor = Color(0xFF40505F), cursorColor = Mint))
                    Button(onClick = {
                        loading = true
                        output = ""
                        status = "Detecting language and preparing the Hindi model…"
                        translator.translate(input, { hindi ->
                            output = hindi
                            status = "Translation ready. Speaking in Hindi."
                            loading = false
                            voice.speak(hindi)
                        }, { error -> status = error; loading = false })
                    }, enabled = input.isNotBlank() && !loading, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) {
                        Icon(Icons.Rounded.AutoAwesome, null)
                        Text(if (loading) "Preparing…" else "  Translate & speak", fontWeight = FontWeight.Bold)
                    }
                    if (output.isNotBlank()) {
                        HorizontalDivider(color = Color(0xFF34514F))
                        Text("HINDI TRANSLATION", color = MintSoft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(output, color = PrimaryText, fontSize = 18.sp, lineHeight = 26.sp)
                        OutlinedButton(onClick = { voice.speak(output) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.RecordVoiceOver, null)
                            Text("  Play again")
                        }
                    } else Text(status, color = SecondaryText, fontSize = 12.sp, lineHeight = 18.sp)
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Raised), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = Mint)
                        Text("  Voice settings", color = PrimaryText, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Speaking speed", color = SecondaryText, fontSize = 13.sp)
                        Spacer(Modifier.weight(1f))
                        Text(String.format(Locale.US, "%.2fx", rate), color = MintSoft, fontWeight = FontWeight.SemiBold)
                    }
                    Slider(value = rate, onValueChange = {
                        rate = it
                        prefs(context).edit().putFloat(KEY_RATE, it).apply()
                    }, valueRange = 0.75f..1.35f)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Slower", color = SecondaryText, fontSize = 11.sp)
                        Text("Faster", color = SecondaryText, fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { voice.speak("नमस्ते! बोलोचैट ए आई तैयार है।") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Test Hindi voice")
                    }
                }
            }

            Row(Modifier.fillMaxWidth().background(Color(0xFF17251F), RoundedCornerShape(16.dp)).padding(15.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.Lock, null, tint = MintSoft, modifier = Modifier.size(18.dp))
                Column(Modifier.padding(start = 10.dp)) {
                    Text("Your messages stay on your device", color = MintSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("No BoloChat message-upload server. Android Accessibility is powerful; enable it only if you understand and want this feature.",
                        color = SecondaryText, fontSize = 11.sp, lineHeight = 17.sp)
                }
            }
            Text("BOLOCHAT AI  •  PHASE 1  •  VERSION 0.1.0", color = Color(0xFF657487), fontSize = 10.sp, letterSpacing = 1.2.sp)
        }
    }
}

private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

private fun isReaderEnabled(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
    val expected = ComponentName(context, WhatsAppAccessibilityService::class.java)
    val components = enabled.split(':').mapNotNull { ComponentName.unflattenFromString(it) }
    return Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1 &&
        components.any { it == expected }
}

private fun openAccessibilitySettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private class HindiTranslator {
    private val identifier = LanguageIdentification.getClient()

    fun translate(text: String, success: (String) -> Unit, failure: (String) -> Unit) {
        val clean = text.trim()
        if (clean.isBlank()) { failure("Enter a message first."); return }
        identifier.identifyLanguage(clean).addOnSuccessListener { tag ->
            if (tag == "und") { failure("Could not identify the message language."); return@addOnSuccessListener }
            val source = TranslateLanguage.fromLanguageTag(tag)
            if (source == null) { failure("This language is not supported by the translation engine."); return@addOnSuccessListener }
            if (source == TranslateLanguage.HINDI) { success(clean); return@addOnSuccessListener }
            val options = TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(TranslateLanguage.HINDI).build()
            val client = Translation.getClient(options)
            client.downloadModelIfNeeded(DownloadConditions.Builder().build()).addOnSuccessListener {
                client.translate(clean).addOnSuccessListener { result -> success(result); client.close() }
                    .addOnFailureListener { e -> failure(e.localizedMessage ?: "Translation failed."); client.close() }
            }.addOnFailureListener { e ->
                failure(e.localizedMessage ?: "Could not download language model. Check internet."); client.close()
            }
        }.addOnFailureListener { e -> failure(e.localizedMessage ?: "Language detection failed.") }
    }

    fun close() = identifier.close()
}

private class HindiVoice(context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var pending: String? = null
    private var rate = 1f
    private var ready = false

    init { tts = TextToSpeech(context.applicationContext, this) }

    override fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) return
        val language = engine.setLanguage(Locale("hi", "IN"))
        ready = language != TextToSpeech.LANG_MISSING_DATA && language != TextToSpeech.LANG_NOT_SUPPORTED
        engine.setSpeechRate(rate)
        pending?.let { pending = null; speak(it) }
    }

    fun setRate(value: Float) {
        rate = value.coerceIn(0.75f, 1.35f)
        tts?.setSpeechRate(rate)
    }

    fun speak(text: String) {
        if (!ready) { pending = text; return }
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "bolo-tts")
    }

    fun stop() { pending = null; tts?.stop() }
    fun close() { stop(); tts?.shutdown(); tts = null; ready = false }
}

/**
 * WhatsApp has no public personal-chat reading API. This opt-in service only inspects the
 * currently visible Android accessibility tree. Left-side bubble alignment is a heuristic,
 * not guaranteed sender identification. Test it on the target WhatsApp/device version.
 */
class WhatsAppAccessibilityService : AccessibilityService() {
    private var translator: HindiTranslator? = null
    private var voice: HindiVoice? = null
    private var previous = emptySet<String>()
    private val spoken = LinkedHashSet<Int>()
    private val queue = ArrayDeque<String>()
    private var busy = false
    private var lastEvent = 0L
    private var baselineReady = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        translator = HindiTranslator()
        voice = HindiVoice(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.packageName?.toString() != "com.whatsapp") { baselineReady = false; return }
        if (!prefs(this).getBoolean(KEY_AUTO_READ, false)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastEvent < 350L) return
        lastEvent = now
        val root = rootInActiveWindow ?: return
        val current = visibleIncomingCandidates(root)
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !baselineReady) {
            previous = current
            baselineReady = true
            return
        }
        current.filter { it !in previous }.forEach { value ->
            if (spoken.add(value.hashCode())) queue.addLast(value)
        }
        previous = current
        readNext()
    }

    private fun visibleIncomingCandidates(root: AccessibilityNodeInfo): Set<String> {
        val found = LinkedHashMap<String, Int>()
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 28 || found.size > 250) return
            val value = node.text?.toString()?.trim().orEmpty()
            if (value.length in 2..500 && !value.matches(Regex("^[0-9:.,/ -]+$"))) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                val excluded = listOf("online", "typing", "today", "yesterday", "search", "message", "last seen", "end-to-end encrypted")
                val centerX = (bounds.left + bounds.right) / 2f
                if (!bounds.isEmpty && bounds.top > height * 0.12f && bounds.bottom < height * 0.92f &&
                    centerX < width * 0.60f && bounds.width() < width * 0.88f &&
                    excluded.none { value.equals(it, true) }) {
                    found.putIfAbsent(value, bounds.top)
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it, depth + 1) }
        }
        visit(root, 0)
        return found.entries.sortedBy { it.value }.map { it.key }.toSet()
    }

    private fun readNext() {
        if (busy || queue.isEmpty()) return
        val message = queue.removeFirst()
        busy = true
        translator?.translate(message, { hindi ->
            voice?.speak(hindi)
            busy = false
            readNext()
        }, {
            busy = false
            readNext()
        }) ?: run { busy = false }
    }

    override fun onInterrupt() { voice?.stop() }

    override fun onDestroy() {
        voice?.close()
        translator?.close()
        super.onDestroy()
    }
}

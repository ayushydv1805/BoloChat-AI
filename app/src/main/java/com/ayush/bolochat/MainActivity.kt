package com.ayush.bolochat

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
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
import java.util.Locale

private val Ink = Color(0xFF090F1A)
private val Raised = Color(0xFF1A293B)
private val Mint = Color(0xFF43D9B2)
private val MintSoft = Color(0xFFB6F4E3)
private val PrimaryText = Color(0xFFF4F7FB)
private val SecondaryText = Color(0xFFAAB7C8)
private val Amber = Color(0xFFFFC66D)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { BoloTheme { BoloChatScreen() } }
    }
}

@Composable
private fun BoloTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Mint, onPrimary = Ink, secondary = MintSoft,
            background = Ink, onBackground = PrimaryText,
            surface = Raised, onSurface = PrimaryText,
            surfaceVariant = Raised, onSurfaceVariant = SecondaryText
        ),
        content = content
    )
}

@Composable
private fun BoloChatScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { AppPreferences.store(context) }
    val translator = remember { HindiTranslator() }

    var serviceEnabled by remember { mutableStateOf(AppPreferences.isReaderEnabled(context)) }
    var autoRead by remember { mutableStateOf(prefs.getBoolean(AppPreferences.KEY_AUTO_READ, false)) }
    var paused by remember { mutableStateOf(prefs.getBoolean(AppPreferences.KEY_PAUSED, false)) }
    var incomingOnly by remember { mutableStateOf(prefs.getBoolean(AppPreferences.KEY_INCOMING_ONLY, true)) }
    var allowListOnly by remember { mutableStateOf(prefs.getBoolean(AppPreferences.KEY_ALLOW_LIST_ONLY, false)) }
    var allowedContacts by remember { mutableStateOf(prefs.getString(AppPreferences.KEY_ALLOWED_CONTACTS, "").orEmpty()) }
    var targetLanguage by remember { mutableStateOf(prefs.getString(AppPreferences.KEY_TARGET_LANGUAGE, "hi") ?: "hi") }
    var rate by remember { mutableFloatStateOf(prefs.getFloat(AppPreferences.KEY_RATE, 1f)) }
    var pitch by remember { mutableFloatStateOf(prefs.getFloat(AppPreferences.KEY_PITCH, 1f)) }
    var selectedVoice by remember { mutableStateOf(prefs.getString(AppPreferences.KEY_VOICE_NAME, "") ?: "") }
    var voiceOptions by remember { mutableStateOf(emptyList<String>()) }
    var voiceMenuExpanded by remember { mutableStateOf(false) }

    var input by remember { mutableStateOf("I'll reach in 10 minutes. Please wait.") }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Try a sample to check translation and voice.") }
    var loading by remember { mutableStateOf(false) }
    var readerNotice by remember { mutableStateOf(prefs.getString(AppPreferences.KEY_LAST_READER_STATUS, "").orEmpty()) }

    val voice = remember { HindiVoice(context) { names -> voiceOptions = names } }.also {
        it.setStatusListener { message -> status = message }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceEnabled = AppPreferences.isReaderEnabled(context)
                autoRead = prefs.getBoolean(AppPreferences.KEY_AUTO_READ, false)
                paused = prefs.getBoolean(AppPreferences.KEY_PAUSED, false)
                incomingOnly = prefs.getBoolean(AppPreferences.KEY_INCOMING_ONLY, true)
                allowListOnly = prefs.getBoolean(AppPreferences.KEY_ALLOW_LIST_ONLY, false)
                allowedContacts = prefs.getString(AppPreferences.KEY_ALLOWED_CONTACTS, "").orEmpty()
                readerNotice = prefs.getString(AppPreferences.KEY_LAST_READER_STATUS, "").orEmpty()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        onDispose { translator.close(); voice.close() }
    }
    LaunchedEffect(targetLanguage) { voice.setLanguage(targetLanguage) }
    LaunchedEffect(rate) { voice.setRate(rate) }
    LaunchedEffect(pitch) { voice.setPitch(pitch) }
    LaunchedEffect(selectedVoice) { voice.setVoiceName(selectedVoice) }

    val languageName = if (targetLanguage == "hi") "Hindi" else "English"
    val allowedCount = ContactMatcher.parseAllowedNames(allowedContacts).size

    Box(Modifier.fillMaxSize().background(
        Brush.verticalGradient(listOf(Color(0xFF101D2D), Ink, Color(0xFF080D15)))
    )) {
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 52.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Header()
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Your chats. Your language.", color = PrimaryText, fontSize = 27.sp, fontWeight = FontWeight.Bold, lineHeight = 33.sp)
                Text("Choose which WhatsApp chats BoloChat may read, then tune how messages sound.",
                    color = SecondaryText, fontSize = 14.sp, lineHeight = 21.sp)
            }

            StatusCard(serviceEnabled, autoRead, paused) { openAccessibilitySettings(context) }
            if (readerNotice.isNotBlank()) {
                ReaderNotice(readerNotice) {
                    readerNotice = ""
                    prefs.edit().remove(AppPreferences.KEY_LAST_READER_STATUS).apply()
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Raised), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    SectionHeading(Icons.Rounded.MarkChatUnread, "WhatsApp reading")
                    SettingSwitch(
                        title = "Automatic reading",
                        detail = "Read newly appearing messages while a WhatsApp chat is open.",
                        checked = autoRead,
                        enabled = serviceEnabled,
                        onCheckedChange = {
                            autoRead = it
                            prefs.edit().putBoolean(AppPreferences.KEY_AUTO_READ, it).apply()
                        }
                    )
                    HorizontalDivider(color = Color(0xFF2A3D50))
                    SettingSwitch(
                        title = "Pause reading",
                        detail = "Pause speech and clear messages waiting in the queue.",
                        checked = paused,
                        enabled = autoRead,
                        onCheckedChange = {
                            paused = it
                            prefs.edit().putBoolean(AppPreferences.KEY_PAUSED, it).apply()
                        }
                    )
                    HorizontalDivider(color = Color(0xFF2A3D50))
                    SettingSwitch(
                        title = "Incoming messages only",
                        detail = "Uses left-side bubble placement as a best-effort hint, not proof of sender.",
                        checked = incomingOnly,
                        enabled = autoRead,
                        onCheckedChange = {
                            incomingOnly = it
                            prefs.edit().putBoolean(AppPreferences.KEY_INCOMING_ONLY, it).apply()
                        }
                    )
                    OutlinedButton(
                        onClick = {
                            paused = true
                            prefs.edit().putBoolean(AppPreferences.KEY_PAUSED, true).apply()
                            voice.stop()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.StopCircle, null)
                        Text("  Stop speech and clear queue")
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF172838)), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeading(Icons.Rounded.ContactPage, "Contact-specific reading")
                    SettingSwitch(
                        title = "Only read selected chats",
                        detail = "When enabled, chats not in your list are ignored. Unknown chat titles are blocked.",
                        checked = allowListOnly,
                        enabled = autoRead,
                        onCheckedChange = {
                            allowListOnly = it
                            prefs.edit().putBoolean(AppPreferences.KEY_ALLOW_LIST_ONLY, it).apply()
                        }
                    )
                    if (allowListOnly) {
                        OutlinedTextField(
                            value = allowedContacts,
                            onValueChange = {
                                allowedContacts = it
                                prefs.edit().putString(AppPreferences.KEY_ALLOWED_CONTACTS, it).apply()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 6,
                            label = { Text("Allowed contact / group names") },
                            placeholder = { Text("Mummy\nRahul\nCollege Group") },
                            supportingText = { Text("$allowedCount names · one per line, or separated by commas") },
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = PrimaryText,
                                unfocusedTextColor = PrimaryText,
                                focusedBorderColor = Mint,
                                unfocusedBorderColor = Color(0xFF40505F),
                                cursorColor = Mint
                            )
                        )
                        Text(
                            "Names must match the WhatsApp chat header exactly. If BoloChat cannot identify the title, it will not read that chat.",
                            color = Amber, fontSize = 11.sp, lineHeight = 16.sp
                        )
                    } else {
                        Text("Allow-list is off. Automatic reading can run in any detected WhatsApp chat.",
                            color = SecondaryText, fontSize = 12.sp)
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF172838)), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    SectionHeading(Icons.Rounded.Translate, "Translation language")
                    Text("The source language is detected automatically. Choose the language BoloChat should speak.",
                        color = SecondaryText, fontSize = 12.sp, lineHeight = 18.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(selected = targetLanguage == "hi", onClick = {
                            targetLanguage = "hi"
                            selectedVoice = ""
                            prefs.edit().putString(AppPreferences.KEY_TARGET_LANGUAGE, "hi")
                                .putString(AppPreferences.KEY_VOICE_NAME, "").apply()
                        }, label = { Text("हिन्दी · Hindi") })
                        FilterChip(selected = targetLanguage == "en", onClick = {
                            targetLanguage = "en"
                            selectedVoice = ""
                            prefs.edit().putString(AppPreferences.KEY_TARGET_LANGUAGE, "en")
                                .putString(AppPreferences.KEY_VOICE_NAME, "").apply()
                        }, label = { Text("English") })
                    }
                    Text("Hindi and English output are enabled in this build.",
                        color = SecondaryText, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Raised), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeading(Icons.Rounded.RecordVoiceOver, "Voice controls")
                    Text("Installed voices for $languageName", color = SecondaryText, fontSize = 12.sp)
                    Box {
                        OutlinedButton(onClick = { voiceMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                if (selectedVoice.isBlank()) "System default voice"
                                else selectedVoice.replace('-', ' ').replace('_', ' '),
                                maxLines = 1
                            )
                            Spacer(Modifier.weight(1f))
                            Icon(Icons.Rounded.ExpandMore, null)
                        }
                        DropdownMenu(expanded = voiceMenuExpanded, onDismissRequest = { voiceMenuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("System default voice") },
                                onClick = {
                                    selectedVoice = ""
                                    prefs.edit().putString(AppPreferences.KEY_VOICE_NAME, "").apply()
                                    voiceMenuExpanded = false
                                }
                            )
                            voiceOptions.forEach { name ->
                                DropdownMenuItem(
                                    text = { Text(name.replace('-', ' ').replace('_', ' ')) },
                                    onClick = {
                                        selectedVoice = name
                                        prefs.edit().putString(AppPreferences.KEY_VOICE_NAME, name).apply()
                                        voiceMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    ValueSlider("Speaking speed", rate, "Slower", "Faster", 0.70f..1.35f) { value ->
                        rate = value
                        prefs.edit().putFloat(AppPreferences.KEY_RATE, value).apply()
                    }
                    ValueSlider("Voice pitch", pitch, "Lower", "Higher", 0.75f..1.25f) { value ->
                        pitch = value
                        prefs.edit().putFloat(AppPreferences.KEY_PITCH, value).apply()
                    }
                    OutlinedButton(
                        onClick = {
                            voice.speak(if (targetLanguage == "hi") "नमस्ते! बोलोचैट ए आई तैयार है।"
                            else "Hello! BoloChat AI is ready.")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.GraphicEq, null)
                        Text("  Test selected voice")
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF152A32)), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeading(Icons.Rounded.AutoAwesome, "Translation test")
                    Text("Try a message before using WhatsApp. First-time translation may download a language model.",
                        color = SecondaryText, fontSize = 12.sp, lineHeight = 18.sp)
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PrimaryText,
                            unfocusedTextColor = PrimaryText,
                            focusedBorderColor = Mint,
                            unfocusedBorderColor = Color(0xFF40505F),
                            cursorColor = Mint
                        )
                    )
                    Button(
                        onClick = {
                            loading = true
                            output = ""
                            status = "Detecting language and preparing the $languageName model…"
                            translator.translate(input, targetLanguage,
                                success = { translated ->
                                    output = translated
                                    status = "Translation ready."
                                    loading = false
                                    voice.speak(translated)
                                },
                                failure = { error -> status = error; loading = false }
                            )
                        },
                        enabled = input.isNotBlank() && !loading,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)
                    ) {
                        Icon(Icons.Rounded.Translate, null)
                        Text(if (loading) "Preparing…" else "  Translate & speak", fontWeight = FontWeight.Bold)
                    }
                    if (output.isNotBlank()) {
                        HorizontalDivider(color = Color(0xFF34514F))
                        Text("$languageName OUTPUT", color = MintSoft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(output, color = PrimaryText, fontSize = 18.sp, lineHeight = 26.sp)
                        OutlinedButton(onClick = { voice.speak(output) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Replay, null)
                            Text("  Play again")
                        }
                    } else {
                        Text(status, color = SecondaryText, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                }
            }

            PrivacyNote()
            Text("BOLOCHAT AI  •  PHASE 4  •  VERSION 0.4.0", color = Color(0xFF657487), fontSize = 10.sp, letterSpacing = 1.2.sp)
        }
    }
}


@Composable
private fun ReaderNotice(message: String, onDismiss: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF3A3022)),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Info, null, tint = Amber)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text("Reader status", color = Amber, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Text(message, color = PrimaryText, fontSize = 12.sp, lineHeight = 17.sp)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss status", tint = SecondaryText)
            }
        }
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = Color(0xFF1B3D3A), shape = RoundedCornerShape(16.dp), modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ChatBubble, null, tint = Mint, modifier = Modifier.size(25.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text("BoloChat AI", color = PrimaryText, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("HINDI MESSAGE COMPANION", color = SecondaryText, fontSize = 9.sp, letterSpacing = 1.3.sp)
        }
        Surface(color = Color(0xFF263546), shape = CircleShape) {
            Text("PHASE 4", color = MintSoft, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun StatusCard(enabled: Boolean, autoRead: Boolean, paused: Boolean, onOpenSettings: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF172838)), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Connection status", color = SecondaryText, fontSize = 12.sp)
                    Text(when {
                        !enabled -> "Setup needed"
                        !autoRead -> "Connected · reading off"
                        paused -> "Reading paused"
                        else -> "Reader is enabled"
                    }, color = PrimaryText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Surface(
                    color = if (enabled && autoRead && !paused) Color(0xFF1D4A3D) else Color(0xFF4A3D2B),
                    shape = CircleShape
                ) {
                    Text(if (enabled && autoRead && !paused) "ON" else "OFF",
                        color = if (enabled && autoRead && !paused) MintSoft else Amber,
                        fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                }
            }
            HorizontalDivider(color = Color(0xFF2A3D50))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (enabled) Icons.Rounded.Lock else Icons.Rounded.SettingsAccessibility, null,
                    tint = if (enabled) Mint else Amber)
                Text(if (enabled) "Accessibility permission granted" else "Accessibility permission not enabled",
                    color = SecondaryText, fontSize = 12.sp, modifier = Modifier.padding(start = 9.dp).weight(1f))
            }
            if (!enabled) {
                Button(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) {
                    Text("Enable accessibility access", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    detail: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = PrimaryText, fontWeight = FontWeight.SemiBold)
            Text(detail, color = SecondaryText, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun SectionHeading(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Mint)
        Text("  $title", color = PrimaryText, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ValueSlider(
    title: String,
    value: Float,
    lowerLabel: String,
    upperLabel: String,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = SecondaryText, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Text(String.format(Locale.US, "%.2f", value), color = MintSoft, fontWeight = FontWeight.SemiBold)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(lowerLabel, color = SecondaryText, fontSize = 10.sp)
            Text(upperLabel, color = SecondaryText, fontSize = 10.sp)
        }
    }
}

@Composable
private fun PrivacyNote() {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF17251F), RoundedCornerShape(16.dp)).padding(15.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(Icons.Rounded.Shield, null, tint = MintSoft, modifier = Modifier.size(18.dp))
        Column(Modifier.padding(start = 10.dp)) {
            Text("Privacy-first processing", color = MintSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("Only visible WhatsApp chat text is inspected. Contact allow-list matching fails closed if the chat title cannot be identified. Other app window text is not inspected.",
                color = SecondaryText, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

private fun openAccessibilitySettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

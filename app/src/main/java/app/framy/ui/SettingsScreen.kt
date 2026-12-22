package app.framy.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import java.util.Locale
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.time.Instant
import app.framy.CanvasState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePicker
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.framy.BuildConfig
import app.framy.Notify
import app.framy.Prefs
import app.framy.R
import app.framy.Secrets
import app.framy.Store
import app.framy.Tick
import app.framy.canvas.CanvasApi
import app.framy.mail.MailService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SWATCHES = listOf("slate" to 0xFF5E7FA8, "sage" to 0xFF6F8F7A, "teal" to 0xFF5B8E8E, "sand" to 0xFFA08F72, "rose" to 0xFFA87A80)

@Composable
private fun Section(title: String) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val mail by Store.mail.collectAsState()
    val canvas by Store.canvas.collectAsState()

    // Canvas
    var baseUrl by remember { mutableStateOf(Prefs.canvasBaseUrl) }
    var token by remember { mutableStateOf("") }
    var canvasMsg by remember { mutableStateOf<String?>(null) }
    var canvasBusy by remember { mutableStateOf(false) }
    val hasToken = remember(canvasMsg) { Secrets.has("canvasToken") }
    // Gmail
    var address by remember { mutableStateOf(Secrets.get("mailAddress") ?: "") }
    var password by remember { mutableStateOf("") }
    var mailMsg by remember { mutableStateOf<String?>(null) }
    var mailBusy by remember { mutableStateOf(false) }
    var hasMail by remember { mutableStateOf(MailService.configured()) }
    // Admin
    var taps by remember { mutableIntStateOf(0) }
    var adminKey by remember { mutableStateOf("") }

    DetailScaffold("Settings", onBack) {
        Text("Canvas", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        OutlinedTextField(baseUrl, { baseUrl = it }, Modifier.fillMaxWidth(), label = { Text("Canvas address") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedTextField(token, { token = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(),
            label = { Text(if (hasToken) "Access token (saved, paste to replace)" else "Access token") },
            supportingText = { Text(canvasMsg ?: "Tap Get a token, sign in, then New access token. Copy it here.", color = if (canvasMsg?.startsWith("Saved") == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) })
        Button(enabled = !canvasBusy && token.isNotBlank(), onClick = {
            scope.launch {
                canvasBusy = true
                val ok = withContext(Dispatchers.IO) { CanvasApi.validate(baseUrl, token) }
                if (ok) {
                    Prefs.canvasBaseUrl = baseUrl; Secrets.put("canvasToken", token); token = ""
                    Store.updateCanvas { it.copy(tokenRejected = false, tokenExpiresAt = null, tokenNeverExpires = false, tokenExpiryLooked = false, tokenReminded = false) }
                    withContext(Dispatchers.IO) { app.framy.lookUpTokenExpiry() }
                    canvasMsg = "Saved. Fetching your courses…"
                    withContext(Dispatchers.IO) { Tick.run(ctx) }
                    canvasMsg = "Saved."
                } else canvasMsg = "Canvas didn't accept that token or address."
                canvasBusy = false
            }
        }) { Text(if (canvasBusy) "Checking…" else "Save token") }
        OutlinedButton(enabled = baseUrl.startsWith("https://"), onClick = { openLink(ctx, baseUrl.trim().trimEnd('/') + "/profile/settings") }) { Text("Get a token") }
        if (hasToken) TokenExpiryRow(canvas)

        Section("Gmail")
        OutlinedTextField(address, { address = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Gmail address") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(password, { password = it.replace(" ", "") }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(),
            label = { Text(if (hasMail) "App password (saved, type to replace)" else "App password") },
            supportingText = { Text(mailMsg ?: "Needs 2-Step Verification. Create one at myaccount.google.com/apppasswords", color = if (mailMsg?.startsWith("Connected") == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !mailBusy && address.isNotBlank() && password.isNotBlank(), onClick = {
                scope.launch {
                    mailBusy = true
                    val ok = withContext(Dispatchers.IO) { MailService.testLogin(address, password) }
                    if (ok) {
                        Secrets.put("mailAddress", address); Secrets.put("mailPassword", password); password = ""
                        Store.updateMail { it.copy(authRejected = false) }
                        hasMail = true
                        withContext(Dispatchers.IO) { runCatching { MailService.poll(ctx) } }
                        val canSend = withContext(Dispatchers.IO) { MailService.testSend(address, Secrets.get("mailPassword") ?: "") }
                        mailMsg = if (canSend) "Connected. Framy checks for new mail every few minutes."
                        else "Connected, but Gmail won't let Framy send replies."
                    } else mailMsg = "Gmail didn't accept that address or app password."
                    mailBusy = false
                }
            }) { Text(if (mailBusy) "Checking…" else "Save") }
            OutlinedButton(onClick = { openLink(ctx, "https://myaccount.google.com/apppasswords") }) { Text("Get app password") }
        }
        if (hasMail) TextButton(onClick = {
            Secrets.put("mailAddress", null); Secrets.put("mailPassword", null)
            MailService.bodies.deleteRecursively(); java.io.File(ctx.cacheDir, "att").deleteRecursively() // saved emails and attachments go too
            Store.updateMail { app.framy.MailState() }; address = ""; hasMail = false; mailMsg = null
        }) { Text("Remove Gmail") }

        if (mail.hidden.isNotEmpty()) {
            Section("Hidden senders")
            Text("Tap one to show their mail again.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            mail.hidden.sorted().forEach { a ->
                Text(a, Modifier.fillMaxWidth().clickable { Store.updateMail { it.copy(hidden = it.hidden - a) } }.padding(vertical = 12.dp), fontSize = 16.sp)
            }
        }

        Section("Images")
        Row(Modifier.fillMaxWidth().clickable { Prefs.loadImages = !Prefs.loadImages }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Load images automatically", fontSize = 16.sp)
                Text("Tracking pixels are always removed.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(Prefs.loadImages, { Prefs.loadImages = it })
        }
        if (mail.imagesBlocked.isNotEmpty()) {
            Text("Images blocked for. Tap one to allow again.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            mail.imagesBlocked.sorted().forEach { a ->
                Text(a, Modifier.fillMaxWidth().clickable { Store.updateMail { it.copy(imagesBlocked = it.imagesBlocked - a) } }.padding(vertical = 12.dp), fontSize = 16.sp)
            }
        }

        Section("Appearance")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (Build.VERSION.SDK_INT >= 31) FilterChip(Prefs.themeSeed == "wallpaper", { Prefs.themeSeed = "wallpaper" }, label = { Text("Wallpaper") })
            SWATCHES.forEach { (name, argb) ->
                val selected = Prefs.themeSeed == name
                Box(Modifier.size(36.dp).clip(CircleShape).background(Color(argb))
                    .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                    .clickable { Prefs.themeSeed = name }, contentAlignment = Alignment.Center) {
                    if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = "$name selected", Modifier.size(18.dp), tint = Color.White)
                }
            }
        }
        Text("Mail list", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("sender" to "Sender first", "subject" to "Subject first").forEachIndexed { i, (key, label) ->
                SegmentedButton(Prefs.mailLayout == key, { Prefs.mailLayout = key }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEachIndexed { i, (key, label) ->
                SegmentedButton(Prefs.mode == key, { Prefs.mode = key }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
            }
        }

        Section("Keep Framy running")
        Text("Some phones (Infinix, Tecno, itel, Xiaomi and others) fully stop an app when you swipe it out of recent apps. Framy then can't check Canvas or mail until you open it again. To stop that:\n1. Tap Open auto-start below and turn Framy on.\n2. Open recent apps and lock Framy (pull its card down, or tap the lock).",
            fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { openAutoStart(ctx) }) { Text("Open auto-start") }

        val ignoring = remember { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }
        Text(if (ignoring) "Done. Android won't delay Framy's checks." else "Android may delay Framy's checks while your phone sleeps. Allow Framy to run in the background.",
            fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!ignoring) OutlinedButton(onClick = {
            try {
                ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }) { Text("Allow background") }


        Section("What happened")
        Text("When Framy checked, and why Android stopped it. Stays on this phone.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val trail = remember { app.framy.Trail.read() }
        Text(trail.take(40).joinToString("\n").ifEmpty { "Nothing yet." }, fontSize = 12.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, lineHeight = 16.sp)
        if (trail.isNotEmpty()) OutlinedButton(onClick = {
            ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Framy log", trail.joinToString("\n")))
        }) { Text("Copy log") }

        Section("Notification sounds")
        Text("Pick a sound, vibration, or turn it off.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf("Mail" to Notify.MAIL, "Canvas" to Notify.CANVAS, "Reminders" to Notify.REMINDERS).forEach { (label, channel) ->
            Text(label, Modifier.fillMaxWidth().clickable { ctx.startActivity(Notify.channelSettings(ctx, channel)) }.padding(vertical = 12.dp), fontSize = 16.sp)
        }

        Section("Privacy")
        Text("Your Canvas token and Gmail app password are encrypted on this phone. The token is sent only to Canvas. The app password is sent only to Gmail. Framy sends something only when you tap Post in Global chat or Send on a reply, plus one update check a day that only adds 1 to a daily count. Email images load from the sender's servers, with tracking pixels removed; you can turn that off above. Sender logos come from DuckDuckGo.",
            fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Section("Updates")
        UpdateRow()

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("Framy ${BuildConfig.VERSION_NAME} · GPL-3.0", Modifier.clickable { taps++ }, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (taps >= 7 || Secrets.has("adminKey")) {
            OutlinedTextField(adminKey, { adminKey = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(),
                label = { Text(if (Secrets.has("adminKey")) "Developer key (saved)" else "Developer key") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = adminKey.isNotBlank(), onClick = { Secrets.put("adminKey", adminKey); adminKey = "" }) { Text("Save key") }
                TextButton(onClick = { Secrets.put("adminKey", null); taps = 0 }) { Text("Remove key") }
            }
        }
    }
}

@Composable
private fun UpdateRow() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<app.framy.Updates.Release?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { release = withContext(Dispatchers.IO) { runCatching { app.framy.Updates.check(auto = false) }.getOrNull() } }
    val r = release
    Text(msg ?: if (r != null) "Framy ${r.version} is ready." else "Framy checks for updates once a day.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (r != null && r.notes.isNotBlank()) Text(r.notes.take(500), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(enabled = !busy, onClick = {
        scope.launch {
            busy = true
            if (r == null) {
                msg = "Checking…"
                release = withContext(Dispatchers.IO) { runCatching { app.framy.Updates.check(auto = false) }.getOrNull() }
                msg = if (release == null) "Framy is up to date." else null
            } else {
                msg = "Downloading…"
                val apk = withContext(Dispatchers.IO) { runCatching { app.framy.Updates.download(ctx, r) }.getOrNull() }
                if (apk == null) msg = "Download failed. Check your connection."
                else { msg = "If Android asks, allow installs from Framy, then tap Update again."; app.framy.Updates.install(ctx, apk) }
            }
            busy = false
        }
    }) { Text(if (r == null) "Check now" else "Update to ${r.version}") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TokenExpiryRow(canvas: CanvasState) {
    var picking by remember { mutableStateOf(false) }
    val at = canvas.tokenExpiresAt
    val sub = MaterialTheme.colorScheme.onSurfaceVariant
    // Canvas wouldn't say when this token expires: the user must pick the date before going on
    val mustPick = canvas.tokenExpiryLooked && !canvas.tokenNeverExpires && at == null
    when {
        canvas.tokenNeverExpires -> Text("Doesn't expire", fontSize = 14.sp, color = sub)
        at != null -> {
            val days = ((at - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0)
            val date = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
            Text("Token expires in $days ${if (days == 1L) "day" else "days"} ($date)", Modifier.clickable { picking = true }, fontSize = 14.sp, color = sub)
        }
    }
    if (picking || mustPick) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { if (!mustPick) picking = false },
            confirmButton = {
                TextButton(enabled = state.selectedDateMillis != null, onClick = {
                    picking = false
                    // the picker returns UTC midnight; store 23:59 local on that date
                    val day = Instant.ofEpochMilli(state.selectedDateMillis!!).atZone(ZoneId.of("UTC")).toLocalDate()
                    val ms = day.atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    Store.updateCanvas { it.copy(tokenExpiresAt = ms, tokenNeverExpires = false, tokenReminded = false) }
                }) { Text("Save") }
            },
            dismissButton = { if (!mustPick) TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) {
            DatePicker(state, title = { Text("When does this token expire? It's on the Canvas token page.", Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) })
        }
    }
}

/** Infinix/Tecno/itel keep auto-start in Phone Master; everyone else gets Framy's app info page. */
private fun openAutoStart(ctx: android.content.Context) {
    val transsion = Intent().setClassName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity")
    val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
    for (i in listOf(transsion, appInfo)) try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) {}
}

package app.framy.ui

import android.net.ConnectivityManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import app.framy.MailItem
import app.framy.canvas.CanvasLogic
import app.framy.mail.MailBody
import app.framy.mail.MailService
import app.framy.mail.ReplyLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.mail.AuthenticationFailedException

/** Reply to the sender only, as plain text, with the original quoted below. */
@Composable
fun ReplyScreen(item: MailItem, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var orig by remember(item.uid) { mutableStateOf<MailBody?>(null) }
    var subject by rememberSaveable(item.uid) { mutableStateOf(ReplyLogic.subject(item.subject)) }
    var message by rememberSaveable(item.uid) { mutableStateOf("") }
    var showQuote by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }

    var loaded by remember(item.uid) { mutableStateOf(false) }
    // Send waits for the original's headers, or the reply could miss Reply-To and threading
    LaunchedEffect(item.uid) {
        try { orig = withContext(Dispatchers.IO) { runCatching { MailService.fetchBody(item.uid) }.getOrNull() } } finally { loaded = true }
    }
    val to = ReplyLogic.recipient(orig?.replyTo, item.fromAddr)
    val quoted = remember(orig) {
        ReplyLogic.quote(item.fromName, item.date, orig?.plain?.takeIf { it.isNotBlank() } ?: orig?.html?.let(CanvasLogic::stripHtml) ?: item.snippet)
    }
    val leave = { if (message.isBlank()) onBack() else confirmDiscard = true }
    BackHandler(onBack = leave)

    DetailScaffold("Reply", leave) {
        Text("To: $to", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(subject, { subject = it }, Modifier.fillMaxWidth(), label = { Text("Subject") }, singleLine = true)
        OutlinedTextField(message, { message = it }, Modifier.fillMaxWidth().imePadding(), label = { Text("Message") }, minLines = 6)
        TextButton(onClick = { showQuote = !showQuote }) { Text(if (showQuote) "Hide quoted text" else "Show quoted text") }
        if (showQuote) Text(quoted, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(enabled = loaded && message.isNotBlank() && !sending, onClick = {
            if (ctx.getSystemService(ConnectivityManager::class.java).activeNetwork == null) { error = "You're offline. Your reply is still here."; return@Button }
            scope.launch {
                sending = true; error = null
                val r = withContext(Dispatchers.IO) {
                    runCatching {
                        MailService.sendReply(to, subject, message.trimEnd() + "\n\n" + quoted, orig?.messageId,
                            ReplyLogic.references(orig?.references, orig?.messageId))
                    }
                }
                sending = false
                r.exceptionOrNull()?.let {
                    error = if (it is AuthenticationFailedException) "Gmail didn't accept the app password for sending" else "Couldn't send. Check your connection."
                } ?: run { Toast.makeText(ctx, "Sent", Toast.LENGTH_SHORT).show(); onBack() }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (sending) "Sending…" else if (!loaded) "Loading…" else "Send") }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
    }

    if (confirmDiscard) AlertDialog(
        onDismissRequest = { confirmDiscard = false },
        title = { Text("Discard reply?") },
        confirmButton = { TextButton(onClick = { confirmDiscard = false; onBack() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
    )
}

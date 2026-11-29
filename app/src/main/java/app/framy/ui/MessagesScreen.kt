package app.framy.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.framy.Downloads
import app.framy.Prefs
import app.framy.Secrets
import app.framy.Store
import app.framy.canvas.CanvasApi
import app.framy.canvas.CanvasLogic
import app.framy.canvas.CourseLogic

/** The Canvas inbox, read-only. Opening a conversation never marks it read. */
@Composable
fun MessagesScreen(canvasUnread: Int, onTab: (String) -> Unit, onChat: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val sub = MaterialTheme.colorScheme.onSurfaceVariant
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    BackHandler(open != null) { open = null }
    val scroll = rememberLazyListState()
    val canvas by Store.canvas.collectAsState()
    Scaffold(
        topBar = { TabTopBar("Messages", onChat, onSettings) },
        bottomBar = { BottomTabs("tab:messages", canvasUnread, onTab) },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                !Secrets.has("canvasToken") -> EmptyState("Add your Canvas access token to read your Canvas messages.", "Open Settings", onSettings)
                canvas.tokenRejected -> EmptyState("Canvas rejected your token. Paste a new one.", "Open Settings", onSettings)
                else -> Inbox(open, scroll) { open = it }
            }
        }
    }
}

/** The list stays loaded (and scrolled) while a conversation is open on top of it. */
@Composable
private fun Inbox(open: Long?, scroll: androidx.compose.foundation.lazy.LazyListState, setOpen: (Long?) -> Unit) {
    val ctx = LocalContext.current
    val sub = MaterialTheme.colorScheme.onSurfaceVariant
    Loaded("convos", { CourseLogic.parseConversations(CanvasApi.conversations()) }) { list ->
            val id = open
            if (id != null) Loaded("c$id", { CanvasApi.conversation(id) }) { c ->
                val names = c.optJSONArray("participants")?.let { p -> (0 until p.length()).associate { p.getJSONObject(it).optLong("id") to p.getJSONObject(it).optString("name") } } ?: emptyMap()
                val msgs = c.optJSONArray("messages")?.let { m -> (0 until m.length()).map { m.getJSONObject(it) } }?.reversed() ?: emptyList() // Canvas sends newest first
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { Text(c.optString("subject").ifBlank { "(no subject)" }, fontSize = 22.sp, fontWeight = FontWeight.Medium, lineHeight = 28.sp) }
                    items(msgs) { m ->
                        Text(listOfNotNull(names[m.optLong("author_id")],
                            m.optString("created_at").takeIf { it.isNotBlank() }?.let { runCatching { CanvasLogic.formatDue(CanvasLogic.parseIso(it)) }.getOrNull() }).joinToString(" · "),
                            color = sub, fontSize = 14.sp)
                        RichText(m.optString("body"))
                        m.optJSONArray("attachments")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }?.filter { it.optString("url").isNotEmpty() }?.forEach { f ->
                            FilledTonalButton(onClick = { Downloads.enqueue(ctx, f.optLong("id"), f.getString("url"), f.optString("display_name", "file")) }) {
                                Text("Download ${f.optString("display_name", "file")}")
                            }
                        }
                    }
                    item {
                        Text("Reply in the Canvas app or website", color = sub, fontSize = 14.sp)
                        OutlinedButton(onClick = { openExternally(ctx, Prefs.canvasBaseUrl + "/conversations") }) { Text("Open in Canvas") }
                    }
                }
            } else LazyColumn(Modifier.fillMaxSize(), state = scroll) {
                    if (list.isEmpty()) item { EmptyState("No messages in your Canvas inbox.") }
                    items(list, key = { it.id }) { c ->
                        TwoLineRow({ Avatar(c.people.take(1).uppercase().ifBlank { "?" }, null) }, c.people.ifBlank { c.subject },
                            listOf(c.subject, c.preview).filter { it.isNotBlank() }.joinToString(" · "),
                            c.at?.let { shortTime(it) } ?: "", c.unread, { setOpen(c.id) })
                    }
            }
    }
}

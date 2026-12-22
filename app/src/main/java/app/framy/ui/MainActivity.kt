package app.framy.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import app.framy.Secrets
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.framy.Store
import app.framy.mail.MailService

/** Tiny string-route stack: "tab:canvas" | "tab:calendar" | "tab:messages" | "tab:mail" | "canvas:<id>" | "planner:<key>" | "course:<id>[/section]" | "mail:<uid>" | "chat" | "settings". */
class MainActivity : ComponentActivity() {
    private val pending = mutableStateOf<String?>(null)
    private companion object { var lastCheck = 0L }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pending.value = intent.getStringExtra("open")
        setContent { FramyTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { App() } } }
    }

    override fun onStart() {
        super.onStart(); app.framy.FramyApp.visible = true
        // opening the app checks right away instead of waiting for the next tick
        if (System.currentTimeMillis() - lastCheck > 60_000) { lastCheck = System.currentTimeMillis(); kotlin.concurrent.thread { app.framy.Tick.run(applicationContext) } }
    }
    override fun onStop() { app.framy.FramyApp.visible = false; super.onStop() }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pending.value = intent.getStringExtra("open")
    }

    @Composable
    private fun App() {
        // Nothing configured yet: open on Settings (back goes to the Canvas tab).
        var stack by rememberSaveable {
            mutableStateOf(if (!Secrets.has("canvasToken") && !MailService.configured()) "tab:canvas\nsettings" else "tab:canvas")
        }
        val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        val routes = stack.split('\n')
        fun push(r: String) { stack = (routes + r).joinToString("\n") }
        fun pop() { stack = routes.dropLast(1).joinToString("\n") }
        fun tab(t: String) { stack = t }

        pending.value?.let { target ->
            pending.value = null
            stack = when {
                target.startsWith("tab:") -> target
                target.startsWith("mail:") -> "tab:mail\n$target"
                target == "settings" -> "${routes.first()}\nsettings"
                else -> "tab:canvas\n$target"
            }
        }
        BackHandler(enabled = routes.size > 1) { pop() }

        val canvas by Store.canvas.collectAsState()
        val mail by Store.mail.collectAsState()
        val top = routes.last()
        Box(Modifier.fillMaxSize()) {
            when {
                top == "tab:canvas" -> CanvasScreen(canvas, onOpen = { push("canvas:${it.id}") }, onOpenPlanner = { push("planner:${it.key}") },
                    onOpenCourse = { push("course:${it.id}") }, onTab = ::tab, onChat = { push("chat") }, onSettings = { push("settings") })
                top == "tab:calendar" -> CalendarScreen(canvas, onTab = ::tab, onChat = { push("chat") }, onSettings = { push("settings") }, onOpenPlanner = { push("planner:${it.key}") })
                top == "tab:messages" -> MessagesScreen(canvas.items.count { !it.read }, onTab = ::tab, onChat = { push("chat") }, onSettings = { push("settings") })
                top == "tab:mail" -> MailScreen(mail, canvas.items.count { !it.read }, onOpen = { push("mail:${it.uid}") }, onTab = ::tab, onChat = { push("chat") }, onSettings = { push("settings") })
                top.startsWith("canvas:") -> canvas.items.firstOrNull { it.id == top.removePrefix("canvas:") }
                    ?.let { CanvasDetail(it, onBack = ::pop) } ?: pop()
                top.startsWith("planner:") -> canvas.planner.firstOrNull { it.key == top.removePrefix("planner:") }
                    ?.let { PlannerDetail(it, canvas.done.contains(it.key), onBack = ::pop, onOpen = ::push) } ?: pop()
                top.startsWith("course:") -> {
                    val rest = top.removePrefix("course:")
                    val section = rest.substringAfter('/', "")
                    canvas.courses.firstOrNull { it.id.toString() == rest.substringBefore('/') }?.let {
                        if (section.isEmpty()) CourseScreen(it, onBack = ::pop, onOpen = ::push) else CourseSection(it, section, onBack = ::pop, onOpen = ::push)
                    } ?: pop()
                }
                top.startsWith("mail:") -> mail.items.firstOrNull { it.uid.toString() == top.removePrefix("mail:") }
                    ?.let { MailDetail(it, onReply = { push("reply:${it.uid}") }, onBack = ::pop) } ?: pop()
                top.startsWith("reply:") -> mail.items.firstOrNull { it.uid.toString() == top.removePrefix("reply:") }
                    ?.let { ReplyScreen(it, onBack = ::pop) } ?: pop()
                top == "chat" -> ChatScreen(onBack = ::pop)
                top == "settings" -> SettingsScreen(onBack = ::pop)
                else -> tab("tab:canvas")
            }
        }
    }
}

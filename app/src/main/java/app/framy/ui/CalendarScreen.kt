package app.framy.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.framy.CanvasState
import app.framy.PlannerItem
import app.framy.Secrets
import app.framy.canvas.AgendaItem
import app.framy.canvas.CanvasApi
import app.framy.canvas.CanvasLogic
import app.framy.canvas.CourseLogic
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** The next 30 days: Canvas calendar events plus what's still to hand in, day by day. */
@Composable
fun CalendarScreen(state: CanvasState, onTab: (String) -> Unit, onChat: () -> Unit, onSettings: () -> Unit, onOpenPlanner: (PlannerItem) -> Unit) {
    val zone = ZoneId.systemDefault()
    val codes = state.courses.associate { it.id to it.code }
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    BackHandler(open != null) { open = null }
    Scaffold(
        topBar = { TabTopBar("Calendar", onChat, onSettings) },
        bottomBar = { BottomTabs("tab:calendar", state.items.count { !it.read }, onTab) },
    ) { pad ->
        androidx.compose.foundation.layout.Box(Modifier.padding(pad).fillMaxSize()) {
            if (!Secrets.has("canvasToken")) EmptyState("Add your Canvas access token to see your calendar.", "Open Settings", onSettings)
            else if (state.tokenRejected) EmptyState("Canvas rejected your token. Paste a new one.", "Open Settings", onSettings)
            else Loaded(state.courses.map { it.id }, {
                val now = System.currentTimeMillis()
                CourseLogic.contextBatches(state.courses.map { it.id })
                    .flatMap { CourseLogic.parseEvents(CanvasApi.events(it, now - 86_400_000L, now + 30 * 86_400_000L)) }
                    .distinctBy { it.id }
            }) { events ->
                val today = LocalDate.now(zone)
                val e = events.firstOrNull { it.id == open }
                val time = { ms: Long -> TIME.format(Instant.ofEpochMilli(ms).atZone(zone)).replace("am", "AM").replace("pm", "PM") }
                if (e != null) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { Text(e.title, fontSize = 22.sp, fontWeight = FontWeight.Medium, lineHeight = 28.sp) }
                    item {
                        Text(listOfNotNull(if (e.allDay) "All day" else CanvasLogic.formatDue(e.start), e.location, e.courseId?.let(codes::get)).joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                    }
                    e.description?.takeIf { it.isNotBlank() }?.let { item { EmailView(it, loadImages = true) } }
                } else {
                    val days = CourseLogic.agenda(events, CanvasLogic.todo(state.planner, state.done), today.atStartOfDay(zone).toInstant().toEpochMilli(), zone)
                    LazyColumn(Modifier.fillMaxSize()) {
                        if (days.isEmpty()) item { EmptyState("Nothing in the next 30 days.") }
                        days.forEach { (day, list) ->
                            item(key = "d-$day") { SectionHeader(when (day) { today -> "Today"; today.plusDays(1) -> "Tomorrow"; else -> DAY.format(day) }) }
                            items(list, key = { when (it) { is AgendaItem.Event -> "e${it.e.id}"; is AgendaItem.Todo -> "t${it.p.key}" } }) { item ->
                                when (item) {
                                    is AgendaItem.Event -> TwoLineRow({ Avatar(item.e.courseId?.let(codes::get)?.take(3)?.uppercase() ?: "•", item.e.courseId) },
                                        item.e.title, listOfNotNull(item.e.location, item.e.courseId?.let(codes::get)).joinToString(" · "),
                                        if (item.e.allDay) "All day" else time(item.e.start), false, { open = item.e.id })
                                    is AgendaItem.Todo -> TwoLineRow({ Avatar(item.p.courseId?.let(codes::get)?.take(3)?.uppercase() ?: "?", item.p.courseId) },
                                        item.p.title, listOfNotNull("Due " + time(item.p.dueAt), item.p.courseId?.let(codes::get)).joinToString(" · "),
                                        "", false, { onOpenPlanner(item.p) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

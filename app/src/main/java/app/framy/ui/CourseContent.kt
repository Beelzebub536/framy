package app.framy.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.framy.Course
import app.framy.canvas.CanvasApi
import app.framy.canvas.CanvasException
import app.framy.canvas.CanvasLogic
import app.framy.canvas.CourseLogic
import app.framy.canvas.Fail
import app.framy.canvas.Reply
import app.framy.canvas.Topic

private val PAD = PaddingValues(16.dp)

/** A full-screen HTML body (syllabus, page) that still supports pull-to-refresh. */
@Composable
private fun HtmlBody(html: String, empty: String) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PAD) {
    item { if (html.isBlank() || html == "null") EmptyState(empty) else EmailView(html, loadImages = true) }
}

@Composable
fun Syllabus(course: Course) = Loaded("syl" to course.id, { CanvasApi.syllabus(course.id) }) { HtmlBody(it, "No syllabus for this course") }

@Composable
fun Pages(course: Course) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(open != null) { open = null }
    val url = open
    if (url != null) Loaded(url, { CanvasApi.page(course.id, url) }) { HtmlBody(it, "This page is empty") }
    else Loaded("pages" to course.id, { CourseLogic.parsePages(CanvasApi.pages(course.id)) }) { pages ->
        LazyColumn(Modifier.fillMaxSize()) {
            if (pages.isEmpty()) item { EmptyState("No pages in this course.") }
            items(pages, key = { it.first }) { (u, title) -> TwoLineRow({}, title, "", "", false, { open = u }) }
        }
    }
}

/** Announcements (no replies) or Discussions (with the reply thread). */
@Composable
fun Topics(course: Course, announcements: Boolean) {
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    BackHandler(open != null) { open = null }
    Loaded("topics" to (course.id to announcements), {
        CourseLogic.parseTopics(if (announcements) CanvasApi.announcements(course.id) else CanvasApi.topics(course.id))
    }) { topics ->
        val t = topics.firstOrNull { it.id == open }
        if (t != null) TopicDetail(course, t, replies = !announcements)
        else LazyColumn(Modifier.fillMaxSize()) {
            if (topics.isEmpty()) item { EmptyState(if (announcements) "No announcements yet." else "No discussions yet.") }
            items(topics, key = { it.id }) { x ->
                TwoLineRow({ Avatar(x.author?.take(1)?.uppercase() ?: "?", null) }, x.title,
                    listOfNotNull(x.author, CanvasLogic.stripHtml(x.message).take(140).ifBlank { null }).joinToString(" · "),
                    x.at?.let { shortTime(it) } ?: "", false, { open = x.id })
            }
        }
    }
}

@Composable
private fun TopicDetail(course: Course, t: Topic, replies: Boolean) {
    val ctx = LocalContext.current
    val sub = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun body(extra: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) =
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PAD, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(t.title, fontSize = 22.sp, fontWeight = FontWeight.Medium, lineHeight = 28.sp) }
            item { Text(listOfNotNull(t.author, t.at?.let { CanvasLogic.formatDue(it) }).joinToString(" · "), color = sub, fontSize = 14.sp) }
            if (t.message.isNotBlank()) item { EmailView(t.message, loadImages = true) }
            extra()
        }
    if (!replies) return body {}
    Loaded("view" to t.id, {
        // topics that hide replies until you post answer 403; that's not "hidden for this course"
        try { CourseLogic.flattenView(CanvasApi.topicView(course.id, t.id)) to false }
        catch (e: CanvasException) { if (e.fail is Fail.Hidden) emptyList<Reply>() to true else throw e }
    }) { (list, locked) ->
        body {
            if (locked) item {
                Text("Replies show in Canvas after you post", color = sub, fontSize = 14.sp)
                if (t.htmlUrl.isNotBlank()) OutlinedButton(onClick = { openExternally(ctx, t.htmlUrl) }) { Text("Open in Canvas") }
            } else if (list.isNotEmpty()) item { SectionHeader("${list.size} ${if (list.size == 1) "reply" else "replies"}") }
            items(list) { r ->
                Column(Modifier.padding(start = if (r.nested) 24.dp else 0.dp)) {
                    Text(listOfNotNull(r.author, r.at?.let { shortTime(it) }).joinToString(" · "), color = sub, fontSize = 14.sp)
                    RichText(r.message)
                }
            }
        }
    }
}

@Composable
fun People(course: Course) = Loaded("people" to course.id, { CourseLogic.parsePeople(CanvasApi.people(course.id)) }) { groups ->
    LazyColumn(Modifier.fillMaxSize()) {
        groups.forEach { (role, names) ->
            item(key = "h-$role") { SectionHeader("$role (${names.size})") }
            items(names) { n -> TwoLineRow({ Avatar(n.take(1).uppercase(), null) }, n, "", "", false, {}) }
        }
    }
}

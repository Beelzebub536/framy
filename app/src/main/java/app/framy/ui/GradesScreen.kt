package app.framy.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.framy.Course
import app.framy.Store
import app.framy.canvas.Assignment
import app.framy.canvas.CanvasApi
import app.framy.canvas.CanvasLogic
import app.framy.canvas.CourseLogic
import org.json.JSONArray
import org.json.JSONObject

private fun num(d: Double) = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
private fun scoreText(a: Assignment) = a.score?.let { s -> a.points?.let { "${num(s)}/${num(it)}" } ?: num(s) } ?: a.grade ?: "–"

/** Grades (flat, with the course total) or Assignments (grouped: overdue, upcoming, no due date, past). */
@Composable
fun GradesList(course: Course, byGroup: Boolean, onOpen: (String) -> Unit) {
    Loaded(course.id to byGroup, {
        CourseLogic.parseAssignments(CanvasApi.assignments(course.id)) to
            if (byGroup) null else runCatching { CourseLogic.courseGrade(CanvasApi.enrollments(), course.id) }.getOrNull()
    }) { (list, total) ->
        @Composable fun row(a: Assignment) = TwoLineRow(
            {}, a.name, listOf(CourseLogic.status(a), a.dueAt?.let { "Due " + CanvasLogic.formatDue(it) } ?: "No due date").joinToString(" · "),
            scoreText(a), false, { onOpen("course:${course.id}/a/${a.id}") },
        )
        LazyColumn(Modifier.fillMaxSize()) {
            if (list.isEmpty()) item { EmptyState("No assignments in this course yet.") }
            if (byGroup) CourseLogic.groups(list, Store.canvas.value.done, System.currentTimeMillis()).forEach { (name, group) ->
                item(key = "h-$name") { SectionHeader(name) }
                items(group, key = { it.id }) { row(it) }
            } else {
                total?.let { item { Text("Current grade: $it", Modifier.padding(16.dp), fontSize = 18.sp, fontWeight = FontWeight.Medium) } }
                items(list.sortedBy { it.dueAt ?: Long.MAX_VALUE }, key = { it.id }) { row(it) }
            }
        }
    }
}

/** Everything Canvas shows about one assignment and your submission: description, rubric ratings, teacher comments. */
@Composable
fun AssignmentDetail(courseId: Long, aid: Long) {
    val ctx = LocalContext.current
    val sub = MaterialTheme.colorScheme.onSurfaceVariant
    Loaded(aid, {
        val a = CanvasApi.assignment(courseId, aid)
        runCatching { CanvasApi.mySubmission(courseId, aid) }.getOrNull()?.let { a.put("submission", it) } // the assignment still shows without it
        a
    }) { a ->
        val parsed = CourseLogic.parseAssignments(JSONArray().put(a).toString()).first()
        val s = a.optJSONObject("submission")
        val ratings = s?.optJSONObject("rubric_assessment")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(parsed.name, fontSize = 22.sp, fontWeight = FontWeight.Medium, lineHeight = 28.sp) }
            item {
                Text(listOfNotNull(parsed.points?.let { "${num(it)} points" }, parsed.dueAt?.let { "Due " + CanvasLogic.formatDue(it) }).joinToString(" · "), color = sub, fontSize = 14.sp)
                Text("${CourseLogic.status(parsed)} · ${scoreText(parsed)}", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            a.optString("description").takeIf { it.isNotBlank() && it != "null" }?.let { item { EmailView(it, loadImages = true) } }
            a.optJSONArray("rubric")?.let { rubric ->
                item { SectionHeader("Rubric") }
                items((0 until rubric.length()).map { rubric.getJSONObject(it) }) { c ->
                    val r = ratings?.optJSONObject(c.optString("id"))
                    val label = r?.optString("rating_id")?.let { id -> c.optJSONArray("ratings")?.let { rs -> (0 until rs.length()).map { rs.getJSONObject(it) }.firstOrNull { it.optString("id") == id }?.optString("description") } }
                    Text(c.optString("description"), fontSize = 16.sp)
                    Text(listOfNotNull(r?.takeIf { it.has("points") && !it.isNull("points") }?.let { "${num(it.optDouble("points"))}/${num(c.optDouble("points"))}" }
                        ?: "${num(c.optDouble("points"))} points", label).joinToString(" · "), color = sub, fontSize = 14.sp)
                }
            }
            s?.optJSONArray("submission_comments")?.takeIf { it.length() > 0 }?.let { cs ->
                item { SectionHeader("Comments") }
                items((0 until cs.length()).map { cs.getJSONObject(it) }) { c: JSONObject ->
                    Text(listOfNotNull(c.optString("author_name").ifBlank { null },
                        c.optString("created_at").takeIf { it.isNotBlank() }?.let { runCatching { CanvasLogic.formatDue(CanvasLogic.parseIso(it)) }.getOrNull() }).joinToString(" · "),
                        color = sub, fontSize = 14.sp)
                    Text(c.optString("comment"), fontSize = 16.sp)
                }
            }
            if (parsed.htmlUrl.isNotBlank()) item { OutlinedButton(onClick = { openExternally(ctx, parsed.htmlUrl) }) { Text("Open in Canvas") } }
        }
    }
}

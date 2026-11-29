package app.framy.canvas

import app.framy.PlannerItem
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class CourseTab(val id: String, val label: String, val htmlUrl: String)
data class Assignment(
    val id: Long, val name: String, val dueAt: Long?, val points: Double?, val noSubmission: Boolean,
    val htmlUrl: String, val score: Double?, val grade: String?, val submitted: Boolean, val graded: Boolean,
    val late: Boolean, val missing: Boolean, val excused: Boolean,
)
data class Topic(val id: Long, val title: String, val message: String, val author: String?, val at: Long?, val htmlUrl: String)
data class Reply(val author: String, val at: Long?, val message: String, val nested: Boolean)
data class CalEvent(val id: Long, val title: String, val start: Long, val allDay: Boolean, val location: String?, val description: String?, val courseId: Long?)
data class Convo(val id: Long, val subject: String, val people: String, val preview: String, val at: Long?, val unread: Boolean)

sealed interface AgendaItem {
    val time: Long
    data class Event(val e: CalEvent) : AgendaItem { override val time get() = e.start }
    data class Todo(val p: PlannerItem) : AgendaItem { override val time get() = p.dueAt }
}

/** Pure parsing for the course screens, calendar and Canvas inbox. No Android, no network. */
object CourseLogic {
    private val NO_SUBMISSION = setOf("none", "on_paper", "not_graded")

    private fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotEmpty() }
    private fun JSONObject.lng(k: String): Long? = if (isNull(k) || !has(k)) null else optLong(k)
    private fun JSONObject.dbl(k: String): Double? = if (isNull(k) || !has(k)) null else optDouble(k)
    private fun JSONObject.time(k: String): Long? = str(k)?.let { runCatching { CanvasLogic.parseIso(it) }.getOrNull() }
    private fun JSONArray?.objects() = this?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
    private fun arr(json: String) = JSONArray(json).objects()

    fun parseTabs(json: String, baseUrl: String): List<CourseTab> = arr(json)
        .filter { !it.optBoolean("hidden") && it.str("id") != "home" }
        .mapNotNull { t ->
            val id = t.str("id") ?: return@mapNotNull null
            val url = t.str("html_url") ?: ""
            CourseTab(id, t.str("label") ?: id, if (url.startsWith("/")) baseUrl.trimEnd('/') + url else url)
        }

    fun parseAssignments(json: String): List<Assignment> = arr(json).map { a ->
        val s = a.optJSONObject("submission")
        val types = a.optJSONArray("submission_types")?.let { t -> (0 until t.length()).map { t.optString(it) } } ?: emptyList()
        val state = s?.str("workflow_state")
        Assignment(
            id = a.getLong("id"), name = a.str("name") ?: "Assignment", dueAt = a.time("due_at"), points = a.dbl("points_possible"),
            noSubmission = types.isNotEmpty() && types.all { it in NO_SUBMISSION }, htmlUrl = a.str("html_url") ?: "",
            score = s?.dbl("score"), grade = s?.str("grade"),
            submitted = s != null && (s.str("submitted_at") != null || state in setOf("submitted", "pending_review", "graded")),
            graded = state == "graded", late = s?.optBoolean("late") == true, missing = s?.optBoolean("missing") == true,
            excused = s?.optBoolean("excused") == true,
        )
    }

    /** First match wins, so the label matches what Canvas shows. */
    fun status(a: Assignment): String = when {
        a.excused -> "Excused"
        a.graded -> if (a.late) "Graded · late" else "Graded"
        a.missing -> "Missing"
        a.late -> "Late"
        a.submitted -> "Submitted"
        a.noSubmission -> "No submission needed"
        else -> "Not submitted"
    }

    /** Overdue = past due and still owed (takes a submission, not handed in, not excused, not marked done here). */
    fun groups(list: List<Assignment>, done: Set<String>, now: Long): List<Pair<String, List<Assignment>>> {
        fun owed(a: Assignment) = !a.submitted && !a.graded && !a.excused && !a.noSubmission && "assignment:${a.id}" !in done
        val due = list.filter { it.dueAt != null }
        return listOf(
            "Overdue" to due.filter { it.dueAt!! < now && owed(it) }.sortedBy { it.dueAt },
            "Upcoming" to due.filter { it.dueAt!! >= now }.sortedBy { it.dueAt },
            "No due date" to list.filter { it.dueAt == null },
            "Past" to due.filter { it.dueAt!! < now && !owed(it) }.sortedByDescending { it.dueAt },
        ).filter { it.second.isNotEmpty() }
    }

    fun courseGrade(enrollmentsJson: String, courseId: Long): String? {
        val g = arr(enrollmentsJson).firstOrNull { it.lng("course_id") == courseId }?.optJSONObject("grades") ?: return null
        val score = g.dbl("current_score")?.let { "%s%%".format(if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()) }
        val letter = g.str("current_grade")
        return when { letter != null && score != null -> "$letter ($score)"; else -> letter ?: score }
    }

    fun parseTopics(json: String): List<Topic> = arr(json).map {
        Topic(it.getLong("id"), it.str("title") ?: "Untitled", it.str("message") ?: "",
            it.optJSONObject("author")?.str("display_name") ?: it.str("user_name"), it.time("posted_at"), it.str("html_url") ?: "")
    }

    fun flattenView(json: String): List<Reply> {
        val o = JSONObject(json)
        val names = o.optJSONArray("participants").objects().associate { it.optLong("id") to (it.str("display_name") ?: "Someone") }
        val out = mutableListOf<Reply>()
        fun walk(entries: List<JSONObject>, depth: Int) {
            for (e in entries) {
                if (!e.optBoolean("deleted")) e.str("message")?.let { out += Reply(names[e.optLong("user_id")] ?: "Someone", e.time("created_at"), it, depth > 0) }
                walk(e.optJSONArray("replies").objects(), depth + 1)
            }
        }
        walk(o.optJSONArray("view").objects(), 0)
        // replies newer than Canvas's cached thread come separately, flat, with their parent's id
        o.optJSONArray("new_entries").objects().filter { !it.optBoolean("deleted") }.forEach { e ->
            e.str("message")?.let { out += Reply(names[e.optLong("user_id")] ?: "Someone", e.time("created_at"), it, e.lng("parent_id") != null) }
        }
        return out
    }

    fun parsePeople(json: String): List<Pair<String, List<String>>> {
        val byType = arr(json).groupBy({
            when (it.optJSONArray("enrollments").objects().firstOrNull()?.str("type")) {
                "TeacherEnrollment" -> "Teachers"; "TaEnrollment" -> "TAs"; "StudentEnrollment" -> "Students"; else -> "Others"
            }
        }, { it.str("name") ?: "Someone" })
        return listOf("Teachers", "TAs", "Students", "Others").mapNotNull { g -> byType[g]?.let { g to it } }
    }

    fun parsePages(json: String): List<Pair<String, String>> = arr(json).mapNotNull { p -> p.str("url")?.let { it to (p.str("title") ?: it) } }

    /** Canvas takes at most 10 context codes per calendar request. */
    fun contextBatches(courseIds: List<Long>): List<List<String>> = (listOf("user_self") + courseIds.map { "course_$it" }).chunked(10)

    fun parseEvents(json: String): List<CalEvent> = arr(json).mapNotNull {
        CalEvent(it.getLong("id"), it.str("title") ?: "Event", it.time("start_at") ?: return@mapNotNull null, it.optBoolean("all_day"),
            it.str("location_name")?.takeIf { l -> l.isNotBlank() }, it.str("description"),
            it.str("context_code")?.takeIf { c -> c.startsWith("course_") }?.removePrefix("course_")?.toLongOrNull())
    }

    fun agenda(events: List<CalEvent>, todos: List<PlannerItem>, from: Long, zone: ZoneId): List<Pair<LocalDate, List<AgendaItem>>> =
        (events.map { AgendaItem.Event(it) } + todos.map { AgendaItem.Todo(it) })
            .filter { it.time >= from }.sortedBy { it.time }
            .groupBy { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }.toList()

    fun parseConversations(json: String): List<Convo> = arr(json).map { c ->
        val names = c.optJSONArray("participants").objects().associate { it.optLong("id") to (it.str("name") ?: "Someone") }
        val audience = c.optJSONArray("audience")?.let { a -> (0 until a.length()).map { a.optLong(it) } } ?: emptyList()
        Convo(c.getLong("id"), c.str("subject") ?: "(no subject)", audience.mapNotNull { names[it] }.joinToString(", "),
            c.str("last_message") ?: "", c.time("last_message_at"), c.str("workflow_state") == "unread")
    }
}

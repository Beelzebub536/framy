package app.framy.canvas

import app.framy.PlannerItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class CourseLogicTest {
    private val H = 3_600_000L
    private fun a(id: Long = 1, due: Long? = null, noSub: Boolean = false, submitted: Boolean = false, graded: Boolean = false,
                  late: Boolean = false, missing: Boolean = false, excused: Boolean = false) =
        Assignment(id, "A$id", due, 10.0, noSub, "", null, null, submitted, graded, late, missing, excused)

    @Test fun tabsDropHiddenAndHome() {
        val json = """[{"id":"home","label":"Home","html_url":"/courses/1"},{"id":"announcements","label":"Announcements","hidden":true,"html_url":"/x"},
            {"id":"grades","label":"Grades","html_url":"/courses/1/grades"},{"id":"external_tool_5","label":"Zoom","html_url":"https://x/courses/1/external_tools/5"}]"""
        val tabs = CourseLogic.parseTabs(json, "https://x")
        assertEquals(listOf("grades", "external_tool_5"), tabs.map { it.id })
        assertEquals("https://x/courses/1/grades", tabs[0].htmlUrl)
    }

    @Test fun statusPrecedence() {
        assertEquals("Excused", CourseLogic.status(a(excused = true, graded = true)))
        assertEquals("Graded · late", CourseLogic.status(a(graded = true, late = true)))
        assertEquals("Graded", CourseLogic.status(a(graded = true)))
        assertEquals("Missing", CourseLogic.status(a(missing = true)))
        assertEquals("Late", CourseLogic.status(a(late = true, submitted = true)))
        assertEquals("Submitted", CourseLogic.status(a(submitted = true)))
        assertEquals("No submission needed", CourseLogic.status(a(noSub = true)))
        assertEquals("Not submitted", CourseLogic.status(a()))
    }

    @Test fun assignmentsWithMissingFields() {
        val json = """[{"id":7,"name":"Lab","due_at":null,"points_possible":10,"submission_types":["online_upload"],"html_url":"u"},
            {"id":8,"name":"Paper","submission_types":["on_paper"],"html_url":"u","submission":{"score":8.5,"grade":"8.5","workflow_state":"graded","late":true}}]"""
        val (lab, paper) = CourseLogic.parseAssignments(json)
        assertNull(lab.dueAt); assertFalse(lab.submitted); assertFalse(lab.noSubmission)
        assertTrue(paper.noSubmission); assertTrue(paper.graded); assertTrue(paper.late); assertEquals(8.5, paper.score!!, 0.0)
    }

    @Test fun groupsOverdueRule() {
        val now = 1_000_000_000_000L
        val list = listOf(a(1, now - H), a(2, now - H), a(3, now - H, noSub = true), a(4, now + H), a(5, null))
        val g = CourseLogic.groups(list, setOf("assignment:2"), now)
        assertEquals(listOf("Overdue", "Upcoming", "No due date", "Past"), g.map { it.first })
        assertEquals(listOf(1L), g[0].second.map { it.id })
        assertEquals(setOf(2L, 3L), g[3].second.map { it.id }.toSet())
    }

    @Test fun courseGradeVariants() {
        assertEquals("A- (91.2%)", CourseLogic.courseGrade("""[{"course_id":5,"grades":{"current_score":91.2,"current_grade":"A-"}}]""", 5))
        assertEquals("91.2%", CourseLogic.courseGrade("""[{"course_id":5,"grades":{"current_score":91.2,"current_grade":null}}]""", 5))
        assertNull(CourseLogic.courseGrade("""[{"course_id":5}]""", 5))
        assertNull(CourseLogic.courseGrade("""[{"course_id":6,"grades":{"current_score":91.2}}]""", 5))
    }

    @Test fun discussionViewFlattens() {
        val json = """{"participants":[{"id":1,"display_name":"Ana"}],"view":[{"user_id":1,"message":"<p>hi</p>","created_at":"2026-11-01T00:00:00Z",
            "replies":[{"user_id":1,"message":"re","replies":[{"user_id":1,"message":"deep"}]}]},{"deleted":true}]}"""
        val r = CourseLogic.flattenView(json)
        assertEquals(listOf("<p>hi</p>", "re", "deep"), r.map { it.message })
        assertEquals(listOf(false, true, true), r.map { it.nested })
        assertTrue(r.all { it.author == "Ana" })
    }

    @Test fun peopleGrouped() {
        val json = """[{"name":"S1","enrollments":[{"type":"StudentEnrollment"}]},{"name":"T1","enrollments":[{"type":"TeacherEnrollment"}]},
            {"name":"X","enrollments":[{"type":"ObserverEnrollment"}]},{"name":"A1","enrollments":[{"type":"TaEnrollment"}]}]"""
        assertEquals(listOf("Teachers" to listOf("T1"), "TAs" to listOf("A1"), "Students" to listOf("S1"), "Others" to listOf("X")), CourseLogic.parsePeople(json))
    }

    @Test fun contextBatchesOfTen() {
        val b = CourseLogic.contextBatches((1L..12L).toList())
        assertEquals(2, b.size); assertEquals(10, b[0].size); assertEquals("user_self", b[0][0])
        assertEquals(13, b.flatten().toSet().size)
    }

    @Test fun agendaByDay() {
        val zone = ZoneId.of("UTC")
        val today = java.time.LocalDate.of(2026, 11, 29)
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val ev = CalEvent(1, "Lecture", start + 10 * H, false, "NAC", null, 1)
        val due = PlannerItem("assignment:1", "Lab", 1, start + 23 * H + 59 * 60_000, false, "")
        val old = PlannerItem("assignment:2", "Old", 1, start - H, false, "")
        val days = CourseLogic.agenda(listOf(ev), listOf(due, old), start, zone)
        assertEquals(1, days.size); assertEquals(today, days[0].first)
        assertEquals(listOf(AgendaItem.Event(ev), AgendaItem.Todo(due)), days[0].second)
    }

    @Test fun conversationsWithoutYou() {
        val json = """[{"id":3,"subject":"Hi","audience":[2],"participants":[{"id":1,"name":"Me"},{"id":2,"name":"Dr X"}],"workflow_state":"unread","last_message_at":"2026-11-01T00:00:00Z"}]"""
        val c = CourseLogic.parseConversations(json).single()
        assertEquals("Dr X", c.people); assertTrue(c.unread); assertEquals("", c.preview)
    }

    @Test fun pagesAndTopics() {
        assertEquals(listOf("intro" to "Intro"), CourseLogic.parsePages("""[{"url":"intro","title":"Intro"}]"""))
        val t = CourseLogic.parseTopics("""[{"id":4,"title":"Midterm","message":"<p>Room 5</p>","author":{"display_name":"Dr X"},"posted_at":"2026-11-01T00:00:00Z","html_url":"u"}]""").single()
        assertEquals("Dr X", t.author); assertEquals("<p>Room 5</p>", t.message)
        val e = CourseLogic.parseEvents("""[{"id":9,"title":"Quiz","start_at":"2026-11-02T10:00:00Z","all_day":false,"location_name":"","context_code":"course_7"}]""").single()
        assertNull(e.location); assertEquals(7L, e.courseId)
    }

    @Test fun discussionViewIncludesNewEntries() {
        val json = """{"participants":[{"id":1,"display_name":"Ana"}],"view":[{"id":10,"user_id":1,"message":"old"}],
            "new_entries":[{"id":11,"user_id":1,"parent_id":10,"message":"fresh reply"},{"id":12,"user_id":1,"message":"fresh top"}]}"""
        val r = CourseLogic.flattenView(json)
        assertEquals(listOf("old", "fresh reply", "fresh top"), r.map { it.message })
        assertEquals(listOf(false, true, false), r.map { it.nested })
    }
}

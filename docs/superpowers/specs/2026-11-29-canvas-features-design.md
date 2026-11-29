# Framy v0.3: the Canvas app's features, read-only

Builds on `2026-11-13-android-app-design.md` and `2026-11-15-mail-and-notifications-design.md`.
Where they disagree, this one wins.

## Why

The owner wants Framy to replace the official Canvas app, which logs students out
about every 12 hours. Today Framy shows only updates, a to-do list, modules and files.
The owner listed what else they open in the Canvas app:

- grades
- assignment details
- syllabus, pages, announcements and discussions
- people
- calendar
- inbox

They also want pull-down refresh instead of the refresh button, "cause that looks cool".

Success: the owner never needs to open the official Canvas app to read anything.

## Goals

1. **A course home menu** built from the course's own Canvas navigation, so it shows
   only the sections the teacher has turned on.
2. **Grades:** the course total (when the course shows it) and each assignment's score
   and status.
3. **Assignment details:** description, points, due date, submission status, score,
   rubric, and teacher comments.
4. **Course content:** Syllabus, Pages, Announcements, Discussions (topics and replies)
   and People.
5. **Calendar:** a day-by-day list of events and due dates for the next 30 days.
6. **Messages:** the Canvas inbox, listed and readable.
7. **Pull-down refresh** on Canvas, Calendar, Messages and Mail. It replaces the refresh
   button.

## Non-goals

- Sending anything to Canvas. That includes submitting, replying, posting, marking
  read, and RSVP.
- Taking quizzes.
- External tools (LTI), Collaborations, Conferences, Outcomes. These open in the browser.
- A month-grid calendar.
- Saving these screens for offline use. Each screen loads when opened, like Modules
  and Files do today. Only the existing Updates, To do and Courses data stays stored.
- Profile pictures in People. Initials, as elsewhere.

## Anti-goals

- **Anything that writes to Canvas or marks something read.**
  - Every Canvas call is a `GET` through the existing `CanvasApi.get`, which keeps the
    `sameHost` token guard.
  - Opening a conversation uses `auto_mark_as_read=false`.
- Faculty-hidden sections showing a scary error. A 401/403 outside `/users/self` stays
  `Fail.Hidden`, which shows "Hidden for this course".
- More battery use. Nothing new runs in the background tick.

## Approaches

| Option | Trade-off |
|---|---|
| **A. A course home menu built from Canvas's per-course tab list (chosen)** | Matches each course exactly. Sections the teacher hid never appear. One extra tap. |
| B. One row of tabs across the top for all sections | Nine tabs don't fit a phone, and sections the teacher hid still appear. |
| C. Show Canvas's website inside the app | Not possible: the token works for the data API, not for logging into the website. |

The owner chose A.

## Design

### Navigation

The bottom bar grows from 2 buttons to 4: **Canvas · Calendar · Messages · Mail**.

- "Messages" is the Canvas inbox. It's named that so it isn't confused with Gmail.
- *(Builder call:)* there is **no** Messages badge. Unread Canvas conversations already
  arrive in Updates and count in the Canvas badge. A second badge would need a new
  background call and would count the same message twice.
- The **Canvas** tab keeps its Updates · To do · Courses segments.
- Tapping a course opens its **course home**.

### Course home

- Load `GET /api/v1/courses/:id/tabs`. Drop tabs with `hidden: true`, and keep Canvas's
  order.
- Each tab becomes a row: an icon and the tab's label.

| Tab `id` | Opens |
|---|---|
| `home` | Nothing. Skip it: the course home *is* this screen. |
| `announcements` | Announcements list |
| `assignments` | Assignments list (also reachable from Grades) |
| `grades` | Grades |
| `modules` | The existing Modules screen |
| `files` | The existing Files screen |
| `pages` | Pages list |
| `discussions` | Discussions list |
| `syllabus` | Syllabus |
| `people` | People |
| anything else (`quizzes`, `external_tool_*`, `collaborations`, …) | The tab's `html_url` in the browser, with a small open-in-browser icon |

- If the tab list itself fails, show the fixed list: Announcements, Assignments,
  Grades, Modules, Files, Pages, Discussions, Syllabus, People. Each section then
  handles "hidden" by itself.
- The existing Modules and Files screen becomes two of these rows, instead of tabs on
  the course screen.

### Grades

- **Course total:** `GET /api/v1/users/self/enrollments?type[]=StudentEnrollment&state[]=active`.
  Find this course's enrollment and read `grades.current_score` and
  `grades.current_grade`.
  - When the course hides totals (both missing or null), show no total.
  - Otherwise show "Current grade: A- (91.2%)".
- **Per assignment:** `GET /api/v1/courses/:id/assignments?include[]=submission&order_by=due_at&per_page=100`.
  *(Builder call)* Status precedence, first match wins:
  1. "Excused"
  2. "Graded" (shows the score; adds " · late" when `late`)
  3. "Missing"
  4. "Late"
  5. "Submitted"
  6. "No submission needed", when `submission_types` is only `none`, `on_paper`
     or `not_graded`
  7. "Not submitted"

  Each row shows:
  - the title
  - the due date
  - the score as `score / points_possible`, or the letter `grade`
  - a status: "Graded", "Submitted", "Missing" (`submission.missing`), "Late"
    (`submission.late`), "Excused", or "Not submitted"
- Tapping a row opens Assignment details.

### Assignments list

The same data as the Grades rows, grouped:

1. Overdue
2. Upcoming
3. No due date
4. Past

*(Builder call:)* **Overdue** means past due, not submitted, not graded, not excused, it
takes a submission, and it isn't in Framy's "Mark done" set. Anything else past its
due date is **Past**.

### Assignment details

- `GET /api/v1/courses/:id/assignments/:aid` for the description, points, due date,
  lock date and rubric.
- `GET /api/v1/courses/:id/assignments/:aid/submissions/self?include[]=submission_comments&include[]=rubric_assessment`
  for the submission.
- The screen shows:
  - title, points and due date
  - status and score
  - the description (HTML, see "Canvas HTML" below)
  - the rubric: each criterion, its points, and the rating the teacher gave when
    there's a `rubric_assessment`
  - teacher comments: author, date and text
  - an **Open in Canvas** button to submit there
- The existing Planner detail screen (from To do and reminders) gets a **Details**
  button that opens this screen. It needs the `assignment` planner type and an id from
  `plannable_id`.

### Syllabus, Pages, Announcements, Discussions, People

| Section | List | One item |
|---|---|---|
| Syllabus | — | `GET /api/v1/courses/:id?include[]=syllabus_body` |
| Pages | `GET /api/v1/courses/:id/pages?sort=title&per_page=100` | `GET /api/v1/courses/:id/pages/:url` |
| Announcements | `GET /api/v1/announcements?context_codes[]=course_:id&start_date=<180 days ago>&per_page=50` (Canvas's default window is only 14 days) | the item's `message` from the list |
| Discussions | `GET /api/v1/courses/:id/discussion_topics?per_page=50` | The topic's `message` comes from the list response, since `/view` doesn't include it. Replies come from `GET …/discussion_topics/:tid/view` as a flat thread (author, date, message), with nested replies indented one level. *(Builder call:)* if `/view` is refused (topics where you must post first), show the topic and the note "Replies show in Canvas after you post" with **Open in Canvas**. |
| People | `GET /api/v1/courses/:id/users?include[]=enrollments&per_page=100`, grouped Teachers · TAs · Students | — |

- Lists page through Canvas's `Link` header with the existing `getAllPages` (5-page cap).
- An empty syllabus shows "No syllabus for this course".

### Canvas HTML

Syllabus, pages, assignment descriptions, announcements and discussion messages
render in the existing `EmailView` (a script-less WebView, with tracking pixels
removed). Images load, so Canvas-hosted images, which come with a signed `verifier`
link, show up. Links open in the browser only when tapped. The token is never sent:
the WebView makes its own requests.

### Calendar

- One list for the next 30 days, grouped by day: Today, Tomorrow, then "Mon 1 Dec".
- **Sources:**
  - `GET /api/v1/calendar_events?type=event&start_date=…&end_date=…&context_codes[]=user_self&context_codes[]=course_<id>…&per_page=100`.
    Canvas allows at most 10 context codes per request, so batch them.
  - The stored planner items (to-dos). They're already there, so no extra request.
    *(Builder call:)* only items in `CanvasLogic.todo` that are due from today onward.
    Overdue work lives in the To do tab.
- **Rows:**
  - Events show their time and title, plus the location when there is one.
  - To-dos show "Due 11:59 PM" and the course code.
- Tapping an event opens a detail view: description (Canvas HTML), time, location.
  Tapping a to-do opens the existing Planner detail.

### Messages (Canvas inbox)

- `GET /api/v1/conversations?scope=inbox&per_page=50` lists:
  - the subject
  - the participants' names, without "you"
  - the last message preview
  - the date
  - unread, when `workflow_state == "unread"`
- Tapping a conversation opens a thread view:
  - `GET /api/v1/conversations/:id?auto_mark_as_read=false`
  - all messages, oldest first, each with author, date, body and attachments
  - attachments download with the existing `Downloads.enqueue`
- There's no reply box. A small note reads "Reply in the Canvas app or website" with
  an **Open in Canvas** button.

### Pull-down refresh

- Material 3 `PullToRefreshBox`, already in the Compose BOM.
- Remove the refresh icon from the top bar.

| Screen | A pull does |
|---|---|
| Canvas tab | Runs `Tick.run`, as the button did |
| Calendar, Messages, every course section | Re-fetches that screen |
| Mail tab | Calls `MailService.renew` (reconnects if the connection dropped) |

### Errors

Every new screen uses the same three states the Modules screen already uses:

- loading: a progress bar
- `Fail.Hidden`: "Hidden for this course"
- any other failure: "Couldn't load. Pull to try again."

### Existing entry points

*(Builder call:)* Updates rows and notifications keep opening the existing detail
screen, which already shows a conversation or topic. Only the Planner detail gets the
new **Details** button. That keeps the routing change small.

## Testing

Unit tests (pure parsing, JVM), in `CanvasLogic` or a new `canvas/CourseLogic.kt`:

- tab list: hidden tabs dropped, `home` skipped, unknown ids become browser rows
- grades: the hidden total, and each status (`missing`, `late`, `excused`, graded,
  submitted, not submitted)
- the assignments grouping (overdue, upcoming, no due date, past)
- the calendar merge and day grouping, including the 10-context batching
- conversation participants without "you", and the unread flag
- assignment status precedence and the Overdue rule (no-submission types, Mark done)
- discussion `view` flattening (one level of indent)

Emulator smoke test: the four bottom-bar buttons open, and pulling down on Canvas
doesn't crash.

Owner checks on a real phone:

- A course shows the same menu as in the Canvas app.
- Grades match.
- A rubric shows the teacher's ratings.
- The calendar has this week's events.
- Messages lists the inbox, and opening one leaves it unread in the Canvas app.

## Left to the builder

- Row icons for each section. Reuse existing drawables where they fit; add simple
  vector icons otherwise.
- Exact layout and spacing, following the existing `TwoLineRow`, `SectionHeader` and
  `DetailScaffold`.
- Whether Grades and Assignments share one screen with a toggle, as long as both
  entries exist.

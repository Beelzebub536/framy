# Framy

Canvas and Gmail in one small Android app that stays signed in.

The official Canvas app signs students out about every 12 hours, and its notifications
come late or not at all. Framy uses a personal access token instead, so it stays
signed in until the token expires. It checks Canvas every few minutes and gets new
email within seconds.

- **Free and open source** (GPL-3.0). Anyone can read the code and check what it does.
- **Light:** a 2 MB app with one background connection to Gmail.
- **Private:** your Canvas token and Gmail password are encrypted on your phone and
  never sent to the developer.

## What it does

**Canvas**
- Announcements, messages and comments from your active courses, with notifications.
- A **To do** list with overdue work first, and reminders 24 hours and 3 hours before
  anything is due.
- Each course has the same menu as in the Canvas app: Announcements, Assignments,
  Grades, Modules, Files, Pages, Discussions, Syllabus and People.
- Grades, assignment details, rubrics and teacher comments.
- A **Calendar** of the next 30 days, and **Messages** (your Canvas inbox).
- Downloads of course files to `Downloads/Framy/`.
- A reminder one day before your Canvas token expires.

**Gmail**
- New mail shows up within about 10 minutes, with no ongoing notification.
- Emails open instantly and fit your phone like in Gmail, with tracking pixels removed.
- Reply to the sender from inside the app.
- Hide senders you don't want to see, or block their images.
- Company senders show their logo.

**Also**
- **Global chat:** a small public chat for Framy users. It appears once Framy has 1,000 phones in use on one day.
- Themes: your wallpaper colours (Android 12+) or 5 soft colour presets, in light or
  dark mode.
- Pull down to refresh.
- Links open in Framy's own browser. Canvas opens there already signed in.
- Checks for a new version once a day; update with one tap in Settings.
- Settings → **What happened** shows when Framy checked and why Android stopped it.

**What Framy never does**
- It never posts, submits or replies on Canvas, and never marks anything read there.
  It only reads.
- It never marks Gmail messages as read, moves them or deletes them.
- It sends something only when you tap **Send** on an email reply or **Post** in
  Global chat, plus one update check a day (see Privacy).

## Install

You need an Android phone with Android 8.0 or newer.

1. Download `framy-vX.Y.Z.apk` from the
   [latest release](https://github.com/Beelzebub536/framy/releases/latest), or use the
   one a friend sent you on Telegram.
2. Open the file and tap **Install**. If Android asks, allow **Install unknown apps**
   for your browser or Telegram.
3. Open Framy and tap **Allow** for notifications.

To update, install the newer APK over the old one. Your settings stay.

## Set up (about 10 minutes)

Framy opens on Settings the first time.

### 1. Canvas

1. In Framy, open **Settings**, check that the **Canvas address** is your university's,
   and tap **Get a token**. Your Canvas settings page opens (in Chrome if your school
   signs in with Google).

   <img src="docs/img/framy-settings.png" width="300" alt="Framy Settings: Canvas address, Access token, Save token and Get a token">

2. Signed in to Canvas, you're on **Account → Settings**.

   <img src="docs/img/token-1-settings.png" width="200" alt="Canvas sidebar with Account and Settings selected">

3. Scroll down to **Approved Integrations** and tap **+ New Access Token**.

   <img src="docs/img/token-2-new.png" width="360" alt="The New Access Token button">

4. Purpose: `Framy`. Pick the furthest expiry date allowed (at NSU it's 30 days).
   Tap **Generate Token** and copy the token.

   <img src="docs/img/token-3-dialog.png" width="360" alt="New Access Token dialog with Purpose, Expiration date and Generate Token">

5. Back in Framy, paste the token and tap **Save token**.
6. Framy reads the token's expiry date from Canvas. If Canvas doesn't say, Framy asks
   you for the date. You'll get a reminder the day before it expires.

### 2. Gmail

Framy uses an *app password*, a separate password that only works for email apps.
Your real Google password never goes into Framy.

1. Turn on **2-Step Verification** for your Google account if it's off.
2. Open <https://myaccount.google.com/apppasswords>, name it `Framy`, tap **Create**,
   and copy the 16-letter password.
3. In Framy, enter your Gmail address, paste the app password, and tap **Save**. Wait
   for "Connected."

### 3. Keep Framy running

Android, and especially Infinix, Tecno, itel, Xiaomi and Samsung phones, likes to
stop apps in the background. Two settings stop that:

1. Settings → **Keep Framy running** → **Allow background**, then **Allow**.
2. Settings → **Keep Framy running** → **Open auto-start** → turn Framy on. Then open
   your recent apps and **lock** Framy (pull its card down, or tap the lock icon).

Without step 2, swiping Framy away from recent apps stops it until you open it again.

### Done

You're set up when the Canvas tab shows your courses and the Mail tab shows your
latest emails. Send yourself an email: it should notify within about 10 minutes.

## Troubleshooting

| Problem | Fix |
|---|---|
| "Canvas rejected your token" | It expired or was deleted. Make a new one (step 1) and paste it. |
| "Gmail rejected your app password" | Make a new app password (step 2). Changing your Google password deletes old app passwords. |
| No notifications after swiping Framy away | Do step 3, especially auto-start and locking Framy in recent apps. Settings → **What happened** shows why it stopped. |
| Mail is slow at night | Settings → **Allow background**. |
| "Hidden for this course" | The teacher turned that section off. The Canvas app can't show it either. |
| Notification sound | Settings → **Notification sounds** → Mail, Canvas or Reminders. |
| Global chat unavailable | The chat server is down or you're offline. Pull down to retry. |

### Settings → What happened

Shows each check and why Android stopped Framy. "force-stopped" means the phone killed
it (usually swiping it away): do step 3.

<img src="docs/img/framy-log.png" width="300" alt="The What happened log: checks and why Android stopped Framy">

## Privacy

- Your Canvas token and Gmail app password are encrypted with a key kept in your
  phone's secure hardware. They're never backed up and never sent to the developer.
- The token is sent only to your Canvas server. The app password is sent only to
  Gmail (`imap.gmail.com` and `smtp.gmail.com`).
- Email images load from the senders' servers, with tracking pixels removed. You can
  turn images off in Settings.
- Sender logos come from DuckDuckGo's icon service, which sees company domain names
  only, never your address or your emails.
- Global chat stores your chosen name, a random 4-character tag and your message. No
  IP addresses are stored. Messages are deleted after 60 days.
- Once a day Framy asks Framy's server whether a new version exists. The server adds 1
  to that day's count (that's how the developer knows roughly how many phones use
  Framy) and stores nothing else: no id, no IP address.
- The in-app browser keeps its own sign-ins, separate from Chrome. Canvas pages open
  signed in through a one-time link that your token asks Canvas for; your password is
  never typed or stored by Framy.
- There are no analytics, no ads and no trackers.

## Check that an APK is genuine

Every release is built by GitHub Actions from the public code. Anyone can check that an
APK came from this repository:

```bash
sha256sum framy-v0.3.0.apk          # compare with the .sha256 file on the release
gh attestation verify framy-v0.3.0.apk --repo Beelzebub536/framy
```

## For developers

- Kotlin and Jetpack Compose, Material 3. minSdk 26, targetSdk 35.
- No Retrofit, Room or Hilt. The only libraries are AndroidX, Compose and JavaMail.
- One inexact alarm every 6–10 minutes polls Canvas (read-only `GET`s) and Gmail (one
  short read-only IMAP connection). No foreground service. Email bodies are cached when
  they arrive.
- `chat-worker/` is the Cloudflare Worker (Neon Postgres): Global chat, `/update` (the
  daily check and phone count) and `/dashboard` (owner only, password = `ADMIN_KEY`).

Build and test:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

```bash
./gradlew connectedDebugAndroidTest     # needs an emulator or phone
```

```bash
cd chat-worker && npm ci && npm test
```

Gradle downloads JDK 17 by itself if you don't have it.

**Docs:**
- [docs/SETUP.md](docs/SETUP.md): the owner's full setup (GitHub, Cloudflare, Neon,
  signing key, releases)
- [docs/ci.md](docs/ci.md): what CI checks, and how releases work
- [docs/qa-2026-11.md](docs/qa-2026-11.md): the real-phone test checklist
- [docs/superpowers/specs/](docs/superpowers/specs/): design documents

Bug reports and ideas: open an issue, or post in Global chat inside the app.

## License

[GPL-3.0](LICENSE). You can use, study, change and share Framy. Shared changes must
stay open source under the same license.

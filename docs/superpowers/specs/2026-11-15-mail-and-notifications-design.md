# Framy v0.2: mail that reads like Gmail, replies, better notifications

Builds on `2026-11-13-android-app-design.md`. Where the two disagree, this one wins.

## Why

The owner used v0.1 for about 12 hours on a real phone. Canvas and Gmail both work.
Day-to-day use showed what to fix next:

- Fancy HTML emails break: the chess.com newsletter shows raw CSS.
- Long links take over the screen. This was common in the old Telegram setup too.
- Every sender looks the same, so you can't tell who an email is from at a glance.
- Answering an email means leaving Framy for the Gmail app. "That's a hassle."
- The always-on "Watching for new email" notification may worry friends.
- There's no app icon: Android shows its default green robot.
- Canvas tokens at NSU expire after 30 days. That's NSU's own setting; Canvas
  allows students up to 120 days. Framy can't extend it, so it has to remind.

Success: friends open an email in Framy and it looks like it does in Gmail; they reply
without leaving the app; they always know when their token is about to run out.

## Goals

1. HTML emails render like in Gmail, with images on by default and tracking pixels
   filtered out.
2. Long links show as short labels.
3. Company senders show their logo. People keep their coloured initial.
4. Reply to the sender from inside an email.
5. A pleasant default sound, a way to change it, and silence while Framy is open.
6. The persistent notification is explained and easy to hide.
7. A choice of two mail list layouts: sender first, or subject first.
8. A reminder one day before the Canvas token expires.
9. An app icon.

## Non-goals

- Reply all, forward, writing new emails, attachments in replies, saved drafts.
- Replying, posting or commenting on Canvas. Students don't send mail from Canvas.
- Real Gmail profile photos (they need Google's sign-in API, which is ruled out).
- Hiding the user's IP address from image hosts (Gmail does this with its own proxy;
  Framy has none).
- Renewing the Canvas token automatically (that would write to Canvas).

## Anti-goals

- Framy sending anything the user didn't tap Send or Post for. The v0.1 rule changes
  from "only receives" to: **Framy sends only when you tap Post in Global chat or Send
  on a reply.** Nothing is ever sent automatically or in the background.
- Running a sender's scripts, or letting an email read files on the phone.
- A notification sound or pop-up while the user is already looking at Framy.
- Breaking what works in v0.1: instant mail, Canvas polling, battery use.

## What changes for the "network" rule

Allowed hosts are now:

| Host | Why | When |
|---|---|---|
| The user's Canvas host + its file host | As in v0.1 | Polling, opening items, downloads |
| `imap.gmail.com` | As in v0.1 | Always-on connection |
| `smtp.gmail.com` | **New:** send a reply | Only when the user taps Send |
| Image hosts named inside an email | **New:** show the email's images | Only while that email is open, unless blocked |
| `icons.duckduckgo.com` | **New:** sender logos | When a mail row with a company sender is shown and its logo isn't cached |
| The owner's chat Worker | As in v0.1 | Only on the Global chat screen |

The Canvas token still goes only to the Canvas host. The Gmail app password goes only
to `imap.gmail.com` and `smtp.gmail.com`. The Settings privacy text and the README
say this plainly.

## Approaches considered

**Email rendering.**

| Option | Trade-off |
|---|---|
| **Android's built-in WebView, scripts off (chosen)** | Renders email HTML and CSS the way a browser does, so it matches Gmail. No new dependency. Needs locking down. |
| Keep `HtmlCompat` and clean the HTML harder | Can't do tables, CSS or layout; newsletters will always look broken. |
| A third-party HTML-to-Compose library | Adds a dependency and still handles CSS poorly. |

**Sender logos.** The owner chose **DuckDuckGo's icon service** over fetching each
sender's own website. One request per company domain gives consistent results. The
trade-off, which the owner accepted: DuckDuckGo sees which company domains email the
user. It never sees the user's email address or the emails themselves.

**Sending replies.** There's one sensible way: Gmail's SMTP server with the same app
password, through the `android-mail` library Framy already ships. The Gmail API
needs a Google Cloud project, which is ruled out.

**Token expiry.** There's one sensible way: ask Canvas for the token's expiry date
(read-only GET), and ask the user for the date only if Canvas won't say.

## Design

### 1. Email body (Mail detail screen)

- Fetch the HTML part when there is one, otherwise plain text. (v0.1 preferred plain
  text.)
- **HTML emails** show in a `WebView`, on a light card even in dark mode, because
  emails are designed for a white background. Settings:
  - JavaScript off. File and content access off.
  - Tapping a link opens it outside Framy (`http`, `https` and `mailto` only). The
    WebView itself never navigates anywhere.
  - Remote loads are allowed only when images are on for this email (see below).
    Otherwise all network loads are blocked.
- **Clean the HTML before loading it:**
  - Remove `script`, `iframe`, `object`, `embed`, `form`, `meta http-equiv=refresh`,
    `link` tags, and `on*=` event attributes.
  - Remove tracking pixels: `img` tags with width or height of 2px or less (by
    attribute or inline style), hidden ones (`display:none`, `visibility:hidden`,
    `opacity:0`), and ones whose host matches a short built-in list of open-tracking
    hosts (Mailchimp, SendGrid, HubSpot, Mailgun, Salesforce Marketing Cloud and
    similar).
  - This doesn't need to be perfect. A sender can still make a normal image unique
    to the user. The owner accepted this: it's the same exposure as in Gmail.
- **Images:** on by default. They are off for an email when:
  - the Settings switch "Load images automatically" is off, or
  - the sender is in the "images blocked" list.
  When images are off, a **Show images** bar sits above the body and loads them for
  this email only.
- **Plain-text emails and Canvas posts:** links become short tappable labels.
  - `https://www.chess.com/play/online?ref=abc…` shows as `chess.com/…`.
  - A bare domain shows as just the domain.
  - The full link opens when tapped.
- Notification text and list snippets replace URLs with their short label too.

### 2. Reply

- A **Reply** button at the bottom of an email opens a compose screen (route
  `reply:<uid>`).
- **To:** the `Reply-To` address if the email has one, otherwise `From`. Shown, not
  editable.
- **Subject:** `Re: <subject>`, without stacking `Re: Re:`. Editable.
- **Body:** an empty text box, then the quoted original underneath, collapsed by
  default: `On 15 Nov 2026, 1:48 PM, Dr. Cynthia McKinney wrote:` followed by the
  plain text of the original, each line prefixed with `> `.
- **Headers:** `In-Reply-To` = the original `Message-ID`, and `References` = the
  original's `References` plus its `Message-ID`, so Gmail threads it. Read these
  headers when the body is fetched.
- **Send:** `smtps` to `smtp.gmail.com:465` with the saved address and app password,
  and server-identity checking on. Gmail files the reply in Sent automatically.
  - On success: a "Sent" toast, then back to the email.
  - On failure: stay on the screen, keep the text, and show "Couldn't send. Check
    your connection." With no network, say so before trying.
  - Auth rejected by SMTP: say "Gmail didn't accept the app password for sending" on
    the compose screen. *(Builder call:)* this does **not** set `authRejected` or stop
    the IMAP service. A Workspace admin could block SMTP while IMAP still works, and
    one failed reply must never turn off instant mail. No problem notification: the
    user is looking at the screen.
- **Check SMTP first.** *(Builder call:)* the plan's first task is a quick check that
  `smtp.gmail.com` accepts the owner's app password (for example a debug-only "send a
  test to myself"). If it doesn't, stop and come back before building the reply UI.
- Plain text only. No attachments.
- If the user leaves with unsent text, ask "Discard reply?".

### 3. Sender logos

- Use a logo only for "company" domains. Keep the coloured initial for:
  - free mail: Gmail, Googlemail, Yahoo, Outlook, Hotmail, Live, MSN, iCloud, me.com,
    Proton, AOL, GMX, Zoho, Yandex;
  - universities: `*.edu`, `*.edu.<cc>`, `*.ac.<cc>` (so every NSU teacher doesn't show
    the same crest).
- URL: `https://icons.duckduckgo.com/ip3/<domain>.ico`, using the sender's
  registrable domain (`mail.chess.com` becomes `chess.com`).
- Cache the image file per domain in app storage. Keep hits for 30 days and misses
  (404, a tiny or blank image) for 7 days. Never fetch during the background tick:
  only when a row is shown on screen, off the main thread.
- If the image fails to decode, use the initial.
- The mail notification uses the cached logo as its large icon when there is one.

### 4. Notifications

- **Silent while open:** while `MainActivity` is in the foreground, new mail and new
  Canvas items post no notification. The list updates live instead. Reminders and
  login problems still notify.
- **Default sound:** a short, soft two-note chime made for Framy, generated by a
  script in `tools/` and shipped as `res/raw/framy_chime.ogg`. It's original, so
  there's no licence question. Keep it under 30 KB.
- Android fixes a channel's sound when the channel is created. So create new channels
  (`mail_v2`, `canvas_v2`, `reminders_v2`) with the chime and vibration on, and delete
  the old ones. Mail and reminders stay high importance, so they pop up; Canvas stays
  default.
- **Change the sound:** Settings gets a **Notification sounds** section with one row
  per channel (Mail, Canvas, Reminders). Each opens Android's own channel settings,
  where the user picks any sound, vibration, or turns it off.
- **The persistent notification:**
  - Text: "Mail is live", with a second line: "Keeps one connection to Gmail open so
    new mail arrives instantly."
  - A **Hide this** action opens that channel's system settings, so the user can turn
    it off. The service keeps running; only the notification is hidden.
  - Settings gets a short explanation of the same thing.

### 5. Mail list layout

- In Settings → Appearance: **Mail list**: `Sender first` (default, as today) or
  `Subject first`.
- Subject first: sketch of one row:

```
[logo]  Chess.com                                   1:14 PM
        You're One Cool Chess Player ❄️              ●
        Play your next game, check out the new puzzles
        and see how your rating compares this week…
```

  The small top line is the sender. The bold line is the subject. Then two lines of
  the body. The row grows to fit, so it's about 96dp, not 72dp.
- Raise the stored snippet from 120 to 200 characters to fill two lines.

### 6. Canvas token expiry

- When a token is saved, Framy asks Canvas for its expiry date with a read-only GET.
  - Candidate: `GET /api/v1/users/self/tokens/<token_hint>`, whose `id` may be the
    token hint. Canvas's own docs say this API is buggy and poorly documented, so the
    builder must check it against the owner's live token. If it doesn't work, try
    listing `GET /api/v1/users/self/user_generated_tokens` and matching by hint.
  - If neither works, a date picker opens at once and can't be dismissed until the user
    picks the date (owner, 29 Nov: the date is mandatory on every token save). *(Builder call:)* nothing is stored and no reminder is set
    until the user picks a date, because a guessed default could fall after the real
    expiry. Tip under the picker: "It's on the Canvas token page."
  - If Canvas says the token never expires (`expires_at: null`), show "Doesn't
    expire" and set no reminder.
  - *(Builder call:)* users upgrading from v0.1 saved their token before this
    existed, so the first background tick after the upgrade runs the same lookup once.
- Store the expiry date (not secret) with the Canvas state.
- Settings shows "Token expires in N days (date)".
- One day before expiry (checked on each tick): one notification, "Your Canvas token
  expires tomorrow", on a new channel `token` ("Token reminders", default importance)
  that the user can silence. Its action **Get a new token** opens
  `<canvas host>/profile/settings` in the browser.
- When the token is rejected (expired or revoked), the existing problem notification
  gets the same action.

### 7. App icon

- An adaptive launcher icon: a simple Framy mark on the slate colour, with a
  monochrome layer for Android 13 themed icons. Vector drawables only.
- The notification small icon stays as it is.

### 8. Settings additions (summary)

- Gmail: nothing new. Replies use the same app password.
- Images: "Load images automatically" switch (on), and a "Images blocked for" list
  (tap to unblock), shown only when not empty.
- Notification sounds: Mail, Canvas, Reminders rows.
- Appearance: Mail list layout.
- Canvas: token expiry line or date picker.
- Privacy text updated to the new sending rule and host list.

The long-press sheet on a mail row gets a second action: **Block images from
<address>**, with Undo, like "Hide sender".

## Testing

Unit tests (pure Kotlin, no Android):

- HTML cleaning: scripts, iframes, event attributes removed; pixel rules (size
  attribute, inline style, hidden, tracker host); normal images kept.
- Link shortening: www stripping, a bare domain, a path, query strings, `mailto`.
- Reply building: `Re:` without stacking, quoting, choosing `Reply-To` over `From`,
  and `References` chaining.
- Logo domain rules: free mail, `.edu`, `.ac.uk`, a subdomain becoming its
  registrable domain.
- Token reminder: fires once inside the 24-hour window, not before, not after expiry.

Emulator smoke test: also opens the reply screen and the new Settings rows.

Owner checks on a real phone (add to the QA file):

- The chess.com email looks like it does in Gmail.
- A reply arrives in the sender's inbox, threaded, and shows in Gmail's Sent.
- Logos show for chess.com, but not for an NSU teacher.
- No sound while Framy is open; the chime when it's closed.
- The token expiry date shown matches the Canvas token page.

## Left to the builder

- Whether to fetch inline `cid:` images (email signatures) by serving them from the
  message parts. Nice to have.
- The exact tracker host list, the chime's notes, and the icon artwork.
- How the WebView sits in the screen layout (it may need to be the scrolling element).
- Whether to strip remote CSS `url()` loads when images are blocked: blocking all
  network loads in the WebView already covers it.

# Money Inbox

An Android app that turns bank alerts into a personal ledger, privately. Think of it as a modern *bahi-khata*, the
red cloth-bound ledger Indian shops keep: ruled lines, amounts in a margin column, a total for each day.

**The problem:** UPI payments in India send an SMS but often no email, some banks now send chat messages (RCS) instead
of SMS, and cash leaves no trace at all. So spending gets logged by hand, or not at all.
**The fix:** the phone filters bank messages on-device and posts only real money alerts to *your own* server. Cash
takes three taps.

<p>
  <img src="docs/home_dark.png" width="260" alt="Home: today's total, the week, next bill and a day-by-day ledger">
  <img src="docs/cash_sheet_dark.png" width="260" alt="Cash quick-add sheet with a keypad and categories">
  <img src="docs/home_light.png" width="260" alt="Home in the light theme">
</p>

## How it works

```
 Bank SMS ───────────┐
                     ├─▶ on-device filter ─▶ Room (PENDING) ─▶ WorkManager ─▶ POST /v1/sms ─▶ your server ─▶ ledger
 Bank notification ──┘     │                                    (retry, backoff)                    │
 (RCS chat / app alert)    ├─ phone-number sender → never read                                      │
                           ├─ "-P" promotional sender → dropped                                     │
                           ├─ blocked sender → dropped                                              ▼
                           ├─ OTP / PIN / code → dropped, never stored              GET /v1/summary (the truth)
                           └─ no amount, or no money/bill word → ignored                            │
                                                                                                    ▼
 Cash (+ button, widget, shortcut, Quick Settings tile) ─▶ outbox ─▶ POST /v1/cash      Home: today · week · bills ·
 Category picked on a row ──────────────────────────────▶ outbox ─▶ POST /v1/txns/<id>  needs a category · ledger
```

## What gets read, exactly
An SMS is kept only when **all** of these hold, in this order:
1. The sender is a business header (it has a letter and isn't a phone number), e.g. `AX-BANKXX-S`.
   **Messages from phone numbers are never read**, so personal chats stay out.
2. It isn't promotional (`-P` suffix).
3. The sender isn't on your **blocked senders** list (empty to start).
4. It doesn't look like an OTP, PIN, CVV or verification code. These are dropped before anything is saved.
5. It has an amount (`Rs`, `INR`, `₹`) and a money word (debited, credited, paid, refund…) or a bill word
   (due, bill, EMI, statement, premium, balance, salary, mandate…).

**Bank notifications** (off until you turn on notification access):
- In the default Messages app, only conversations whose name matches your **bank names** list (whole word or the start
  of one, any case). A friend writing "paid Rs.500" is dropped.
- In other apps, only apps you tick in a picker. Likely money apps are listed first; none are ticked by default.
- Group chats and group summaries are skipped. Then the same OTP and amount rules as SMS.

## Privacy by design
- OTPs never leave the phone. No analytics, crash reporters, ads or SDKs that phone home. Bodies are never logged.
- Server URL, token and the last summary live in `EncryptedSharedPreferences`, keyed by the Android Keystore.
  The summary (it has amounts) is never written to the plain database.
- Optional fingerprint lock; while it's on, screenshots and the recents preview are blocked. The widget never shows amounts.
- Backups disabled (`allowBackup=false`). The app picker uses a `<queries>` launcher intent, not `QUERY_ALL_PACKAGES`.

## Features
| | |
|---|---|
| Home | today's spend (one big number), the last 7 days (tap a bar for that day), this month vs last month, next bill, rows that need a category, then a ledger grouped by day with a day total in the margin |
| Cash | bottom sheet with its own keypad: amount → category (most used first) → optional note → Save. Works offline; Undo while it's still unsent |
| Categorise | tap a "Needs a category" row, pick a chip, save. Goes through the offline outbox |
| Bills | name, amount, "in N days", and whether the bank balance covers it |
| Import past year | 365 days of SMS, with progress ("Sending 120 of 640"); runs as a foreground job and is safe to repeat |
| Is it working? | SMS permission, notification access, battery, last message caught, last sync, each with a button to the right system screen |

## Server contract
```
Authorization: Bearer <token>        (every call)

POST /v1/sms      {"id": "<sha256>", "sender": "VM-BANKXX", "body": "<text>", "received_at": "<ISO 8601>",
                   "channel": "sms" | "notif"}
                  → {"status": "added"|"duplicate"|"skipped"|"otp_dropped"|"noted", "txn": null | {…}}
POST /v1/cash     {"id": "<uuid>", "amount": 120.0, "direction": "debit"|"credit", "category": "food"|null,
                   "note": "tea"|null, "at": "<ISO 8601 with offset>"}        → {"status": "added"|"duplicate", "txn"}
POST /v1/txns/<id>  {"category": "food", "note": null}                         → {"status": "ok", "txn"} · 404 unknown id
GET  /v1/summary  → {"as_of", "today", "week": [{"date","spent"} ×7], "month": {"spent", "last_month_same_days",
                     "by_category"}, "balance", "bills": [{"id","name","amount","due","days_left","covered"}],
                     "categories": […], "review": [txn], "recent": [txn]}
GET  /v1/health   → {"ok": true}

400 bad input · 401 bad token. Ids are stable, so every retry is safe: the server dedupes.
```
SMS ids are `sha256(sender|body|epochMillis)`; notification ids are `sha256(notif|title|body|yyyy-MM-dd)` because
notifications get re-posted. Any server that speaks this contract works, e.g. `https://example.com`.

## Install
SMS permissions are restricted on the Play Store, so the app ships as an APK:
1. Download `money-inbox-<version>.apk` from [Releases](../../releases) and open it. New versions install over old ones.
2. If Play Protect blocks it, that's because it reads SMS. Install from a computer with `adb install`, or turn off
   Play Protect scanning just for the install.
3. Open Money Inbox → allow SMS → (optional) bank notifications → Settings → server URL + token → **Test connection**.
4. **Greyed-out switch?** Sideloaded apps need one extra step on Android 13+: App info → ⋮ → *Allow restricted settings*.
5. Settings → **Import past year** to backfill.

## Stack
Kotlin 2 · Jetpack Compose + Material 3 · Navigation Compose · Room (KSP, real 1→2 migration) · WorkManager ·
OkHttp · kotlinx.serialization · AndroidX Security Crypto · Biometric · Glance (widget) · Anek Latin (OFL, bundled) ·
Robolectric + Roborazzi (JVM screenshot tests) · GitHub Actions (tests, screenshots and a signed APK on every push,
a GitHub Release on `v*` tags).

## Development
```
./gradlew testDebugUnitTest      # filter, notification, format and migration tests + screenshots → app/build/screenshots
./gradlew assembleDebug          # debug APK
```
minSdk 26 · target/compile SDK 35 · JDK 17. Every number in the code, tests and screenshots is made up.

## License
MIT. The Anek Latin font is © The Anek Project Authors, SIL Open Font License 1.1 (`fonts-OFL.txt`).

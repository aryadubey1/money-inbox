# Money Inbox 📥

An Android app that turns bank SMS alerts into a personal ledger, privately.

**The problem:** UPI payments in India send an SMS but often no email, so they are logged by hand or not at all.
**The fix:** the phone filters bank SMS on-device and posts only real transaction alerts to *your own* server.

## How it works

```
 Bank SMS ──▶ SmsReceiver ──▶ on-device filter ──▶ Room (PENDING) ──▶ WorkManager ──▶ POST /v1/sms ──▶ your server ──▶ ledger
                                 │                                        (retry,                       │
                                 ├─ sender not on allow-list → ignored     backoff)                     ▼
                                 ├─ OTP / PIN / code → dropped, never stored            {"status":"added","txn":{…}}
                                 └─ no money keyword or amount → ignored                         │
                                                                                                  ▼
                                                                     Home: today's spend · pending · recent list ✅⏳⚠️
```

## Privacy by design
- **OTPs never leave the phone.** Anything that looks like an OTP, PIN, CVV or verification code is dropped *before* it
  is saved, let alone sent.
- **Allow-list only.** Only SMS from bank senders you list are read (operator prefixes like `VM-`/`AD-` and `-S`/`-T`
  suffixes are stripped). Personal messages are never touched.
- **Money only.** A message must mention a transaction word *and* an amount (`Rs`, `INR`, `₹`).
- **Your server, nobody else's.** No analytics, crash reporters, ads or SDKs that phone home. SMS bodies are never
  written to Logcat.
- **Secrets encrypted at rest.** Server URL and token live in `EncryptedSharedPreferences`, keyed by the Android Keystore.
- Backups disabled (`allowBackup=false`).

## Screenshots
_Coming soon._

## Server contract
```
POST {server}/v1/sms
Authorization: Bearer <token>
Content-Type: application/json

{"id": "<sha256 of sender|body|epochMillis>", "sender": "VM-BANKXX", "body": "<sms>", "received_at": "2026-12-01T21:30:00+05:30"}

200 → {"status": "added" | "duplicate" | "skipped" | "otp_dropped",
       "txn": null | {"id": 1, "amount": 500.0, "direction": "debit" | "credit",
                      "merchant": "x@okaxis", "category": "food", "account": "Bank a/c ••1234"}}
401 bad token · 400 bad JSON · 413 body > 4 KB. Retries are safe: the server dedupes on `id`.

GET {server}/v1/health  (same header) → {"ok": true}
```
Any server that speaks this contract works, e.g. `https://example.com`.

## Install
SMS permissions are restricted on the Play Store, so the app ships as an APK:
1. Download `money-inbox-<version>.apk` from [Releases](../../releases).
2. Open it on your phone and allow "install unknown apps" for your browser/files app.
3. Open Money Inbox → allow SMS access → Settings → server URL + token → **Test connection**.
4. Optional: **Import last 30 days** to backfill.

Releases are signed with the same key, so new versions install over old ones.

## Stack
Kotlin 2 · Jetpack Compose + Material 3 · Navigation Compose · Room (KSP) · WorkManager · OkHttp ·
kotlinx.serialization · AndroidX Security Crypto · GitHub Actions (tests + signed APK on every push, GitHub Release on `v*` tags).

## Development
```
./gradlew testDebugUnitTest      # filter unit tests (JVM)
./gradlew assembleDebug          # debug APK
```
minSdk 26 · target/compile SDK 35 · JDK 17.

## License
MIT

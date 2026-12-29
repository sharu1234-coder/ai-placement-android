# M4 Job Hunt OS — physical-device acceptance checklist

**Status: NOT RUN. No physical Android device is attached to this environment, so no row in
§3–§5 is marked PASS.** Every row there is `NEEDS DEVICE`. Rows that a CI emulator or an
automated test *does* cover are in §2 and are marked with what actually covered them.

```
$ adb devices -l
List of devices attached
emulator-5554   device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64
```

The only attached target is the `p27_api36` AVD. It is used for §2 and is **not** a substitute
for §3–§5: an emulator has no OEM battery manager, no real Doze cycle, no Play services on this
image, and no vendor launcher — which is precisely what §3–§5 exist to test.

## 1. How to read this document

Three categories, and they are not interchangeable:

| Category | What it means | Where it appears |
|---|---|---|
| **Automated** | A unit or instrumented test asserts it, and CI runs that test on every push | §2 |
| **Emulator-verified** | Observed by hand on the API 36 AVD during the 2026-12-26 post-merge audit | §2 |
| **Needs device** | Nothing here can establish it. A human must run it on real hardware | §3, §4, §5 |

A row is only ever marked PASS by the person who ran it, with the device and build recorded.
An emulator result is never promoted into §3–§5.

## 2. Already covered — do not re-test by hand

| Behaviour | Automated | Emulator-verified |
|---|---|---|
| Signing in arms the account's alarms | `AlarmArmingAuthRepositoryTest` (3 unit tests) | Yes — 2 alarms armed ~4 s after login |
| Signing out disarms everything and clears notifications | `JobHuntAlarmSyncTest` — `reconcile does nothing signed out`, `purge disarms, retracts and forgets everything` | Yes — 0 alarms, 0 notifications |
| A sign-out mid-request writes nothing back for the old account | `JobHuntAlarmSyncTest` — `a sign-out during the request writes nothing back for the old account` | — |
| Account switching leaks no data | `LocalAccountIsolationTest` (instrumented, Room-level) | Yes — account B saw an empty pipeline; account A's application returned 404 on all four endpoints |
| Done and Snooze from the notification go through the server | `JobHuntAlarmSyncTest` — `done from the notification goes through the server`, `snooze from the notification carries its idempotency key and re-arms` | Yes — `POST /reminders/4/complete` 200, `POST /reminders/5/snooze` 200 (+60 min, re-armed exact) |
| Done and Snooze are inert while the action is in flight | `ReminderCardTest.whileAnActionIsInFlightTheButtonsCannotBeTappedAgain` (instrumented) | — |
| Alarms are re-armed after a reboot from the local table | `JobHuntAlarmSyncTest` — `after a reboot alarms are re-armed from the local table and a sync is queued`, `nothing is re-armed after a reboot when signed out` | Yes — `BOOT_COMPLETED` ~21 s after boot, 2/2 re-armed |
| Firing offline shows provisionally, then confirms or retracts | `JobHuntAlarmSyncTest` — four tests covering provisional, confirm, retract and timeout | Yes — retracted ~14 s after the network returned |
| The exact-timing notice appears only when timing is inexact and something is scheduled | `ExactTimingAccessTest` (5 unit), `ExactTimingNoticeTest` (instrumented) | Yes |
| Granting exact timing re-arms immediately | `ExactTimingAccessTest` — grant acted on once, no re-arm without a change | Yes — `window=0 exactAllowReason=permission` after a forced reconcile |
| A busy button keeps its accessible name and cannot be tapped twice | `LoadingButtonSemanticsTest` (instrumented, 4 tests) | — |
| Timezone changes do not move an alarm | — | Yes — UTC instants unchanged across Asia/Calcutta → America/New_York |

**Known coverage gap, automated:** tapping a reminder notification and landing on the right
application is emulator-verified only. It spans the notification shade, a `PendingIntent` and
`MainActivity`'s single-top deep-link handling, none of which a Compose rule can drive. UiAutomator
would reach it; that is a dependency this phase did not add. See §5.

## 3. Per-device matrix

Run the whole of §4 on each. Record device, Android version, OEM skin version and app
`versionName` at the top of each column.

| # | Device class | Example | Why it is separate | Status |
|---|---|---|---|---|
| D1 | Stock Android | Pixel, Android 14+ | The reference behaviour. AOSP Doze, no vendor killer | NEEDS DEVICE |
| D2 | Samsung | Galaxy S/A series, One UI 6+ | "Put unused apps to sleep" and the Sleeping-apps list disable alarms outright, silently | NEEDS DEVICE |
| D3 | Xiaomi | Redmi/POCO, HyperOS or MIUI 14+ | MIUI Autostart is **off by default**: `BOOT_COMPLETED` is never delivered, so nothing is re-armed after a reboot. Also a separate per-app notification permission | NEEDS DEVICE |

D3 is the one most likely to fail. If any row is going to break on a real phone, it is "reboot
re-arms alarms" on a Xiaomi with Autostart off.

## 4. The checklist

Each row: do the action, record what happened, mark PASS/FAIL with the timestamp. "Within the
window" means within one minute of the scheduled time when exact alarms are permitted.

### 4.1 Permissions

| # | Step | Expected | Status |
|---|---|---|---|
| P1 | Fresh install, open the app, sign in | The notification-permission prompt appears once (Android 13+) | NEEDS DEVICE |
| P2 | Deny notifications, then schedule a reminder | The reminder is still created; the app does not claim it will notify | NEEDS DEVICE |
| P3 | Grant notifications later from Settings, reopen the app | Pending alerts appear without reinstalling | NEEDS DEVICE |
| P4 | With "Alarms & reminders" **off**, open an application with a reminder | The exact-timing notice appears above Reminders | NEEDS DEVICE |
| P5 | Tap "Allow exact timing" | The system "Alarms & reminders" page opens for this app | NEEDS DEVICE |
| P6 | Toggle it on, press back | The notice disappears and alarms re-arm within ~60 s | NEEDS DEVICE |
| P7 | Revoke it again from Settings | Alarms re-arm inexact; the notice returns on next open | NEEDS DEVICE |
| P8 | **Xiaomi only:** check Autostart and the per-app notification toggle | Both must be enabled for any of the above to hold | NEEDS DEVICE |

### 4.2 Battery, Doze and OEM policy

The point of the physical pass. None of this is reachable on an emulator.

| # | Step | Expected | Status |
|---|---|---|---|
| B1 | Leave battery optimization **on** (the default), schedule a reminder ~2 h out, lock the phone and leave it untouched | The alert arrives within the window | NEEDS DEVICE |
| B2 | Set the app to "Unrestricted" battery use, repeat B1 | Arrives within the window | NEEDS DEVICE |
| B3 | Force Doze: `adb shell dumpsys deviceidle force-idle`, wait past the scheduled time | `setExactAndAllowWhileIdle` fires in Doze; the alert arrives | NEEDS DEVICE |
| B4 | Repeat B3 with "Alarms & reminders" revoked | May be delayed up to ~1 h — this is expected and is what the notice warns about | NEEDS DEVICE |
| B5 | **Samsung:** add the app to "Sleeping apps", schedule a reminder, lock overnight | Document the result. A missed alert here is an OEM policy issue to surface in onboarding, not a code bug | NEEDS DEVICE |
| B6 | **Samsung:** disable "Put unused apps to sleep", repeat | Arrives within the window | NEEDS DEVICE |
| B7 | **Xiaomi:** leave MIUI battery saver at default, schedule overnight | Document the result | NEEDS DEVICE |
| B8 | Overnight soak: two reminders and one interview spanning 8+ h, phone idle and unplugged | All three arrive; none duplicated | NEEDS DEVICE |

### 4.3 Lifecycle

| # | Step | Expected | Status |
|---|---|---|---|
| L1 | Reboot with two alarms pending | Both re-armed. Verify with `adb shell dumpsys alarm \| grep aiplacementos` | NEEDS DEVICE |
| L2 | Reboot on a Xiaomi with Autostart **off** | Expected to FAIL to re-arm. Record it — it is the argument for an in-app warning on MIUI | NEEDS DEVICE |
| L3 | Force-stop from Settings, wait past a scheduled time | Nothing fires while force-stopped (Android drops the alarms) | NEEDS DEVICE |
| L4 | Reopen after a force-stop | Alarms re-arm on resume; the pending alert appears or is retracted correctly | NEEDS DEVICE |
| L5 | Install an older build, schedule a reminder, install the new build over it (`adb install -r`) | The Room `job_hunt_alarms` mirror survives; alarms re-arm without a re-login | NEEDS DEVICE |
| L6 | Clear app data, reopen | Signed out, no alarms, no stale notifications | NEEDS DEVICE |
| L7 | Airplane mode on, let an alarm fire | Shown as "Offline · not yet confirmed" | NEEDS DEVICE |
| L8 | Airplane mode off | Within ~30 s the alert is confirmed or retracted to match the server | NEEDS DEVICE |

### 4.4 Accounts

| # | Step | Expected | Status |
|---|---|---|---|
| A1 | Sign in as A (with reminders), confirm alarms armed | Armed within ~10 s of sign-in, no app restart needed | NEEDS DEVICE |
| A2 | Sign out | 0 alarms, 0 notifications, no cached pipeline | NEEDS DEVICE |
| A3 | Sign in as B on the same device | B's alarms only. A's applications unreachable | NEEDS DEVICE |
| A4 | With a notification posted for A, sign out and in as B | A's notification is retracted, not left in B's shade | NEEDS DEVICE |
| A5 | Sign back in as A | A's alarms re-armed without reopening the app | NEEDS DEVICE |

### 4.5 Reminder completion and snooze, on hardware

| # | Step | Expected | Status |
|---|---|---|---|
| R1 | Tap the notification body | The right application's detail screen opens; the app is not relaunched to Home | NEEDS DEVICE |
| R2 | Tap **Done** from the shade | Server records the completion; the notification retracts | NEEDS DEVICE |
| R3 | Tap **Snooze** from the shade | Moves +60 min, re-arms, notification retracts | NEEDS DEVICE |
| R4 | Let the snoozed alert fire | Arrives within the window | NEEDS DEVICE |
| R5 | Done with no network | Nothing is marked done locally; the failure is shown, not swallowed | NEEDS DEVICE |
| R6 | Two reminders fire close together | Both appear and are individually actionable | NEEDS DEVICE |
| R7 | Tap Android's **auto-group summary** for several alerts | Known defect A-3: opens Home and cancels every grouped alert. Confirm whether real hardware behaves the same before fixing | NEEDS DEVICE |

### 4.6 FCM

Cannot be tested on the CI or local emulator at all: the `android-36/default` system image has no
Google Play services, so FCM registration never completes there.

| # | Step | Expected | Status |
|---|---|---|---|
| F1 | Sign in on a device with Play services; confirm a token is registered | A token reaches the backend | NEEDS DEVICE |
| F2 | Trigger a server-side notification | Delivered in foreground | NEEDS DEVICE |
| F3 | Same, app backgrounded | Delivered | NEEDS DEVICE |
| F4 | Same, app swiped from recents | Delivered | NEEDS DEVICE |
| F5 | Same, after a reboot without opening the app | Delivered | NEEDS DEVICE |
| F6 | Sign out, trigger again | Not delivered to the signed-out device | NEEDS DEVICE |
| F7 | Confirm an FCM-driven sync does not duplicate a locally-armed alert | One alert, not two | NEEDS DEVICE |

## 5. Deliberate gaps

| Gap | Why it is open | What would close it |
|---|---|---|
| Notification-tap navigation is not automated | Crosses the shade, a `PendingIntent` and `MainActivity`; a Compose rule cannot drive it | A UiAutomator test — a new instrumented dependency, so out of this phase's scope |
| FCM is untested everywhere | No Play services on the emulator image | §4.6 on hardware |
| OEM battery managers are untested | Not modelled by any emulator | §4.2 on D2 and D3 |
| Multi-hour Doze is untested | The CI job has a 60-minute budget | §4.2 B8 overnight |
| Prod flavor is not instrumented | Its `API_BASE_URL` is the production backend; CI must not call it | A staging base URL, or a prod-flavor androidTest source set |

# OpenGenesis development plan

## First APK checkpoint

The [0.7.3-owner preview](owner-trial.md) is the current Android baseline. V097 identifies the design study. On the US 2025 Electrified GV70, owner testing confirmed sign-in, enrollment, dashboard readings, climate start and stop, and door lock and unlock. The service rejected remote seat heating.

Before publishing, run the [release checklist](releases.md), verify the signed build on both architectures and record results by vehicle in the [compatibility table](compatibility.md). Treat the roadmap below as development milestones.

## Release roadmap

Versions are targets, not promises of support. A simulator result never qualifies a real vehicle for the compatibility table.

| Milestone | Evidence required to advance |
| --- | --- |
| 0.1.0-demo · Offline Android | Two synthetic GV70s, account and connectivity failure cases, tested isolation, APK without internet permission, phone smoke test |
| 0.1.0 · Owner access | Community adapter tested offline, successful verification and enrollment on an owner device |
| 0.2.0 · Live status | Repeatable reads matching the official app, session renewal or safe reauthentication, capability report |
| 0.3.0 · Climate | Verified start, temperature selection and stop with safe handling of unknown outcomes |
| 0.4.0 · Locks | Physical lock and authenticated unlock checks on the selected vehicle |
| 0.5.0 · Core MVP | Command notifications and reliable left-unlocked reminders |
| 0.6.0 · Scheduling | Countdown and recurring weekday trials, including missed execution and cancellation |
| 0.7.0 · Production UI | Accessible controls, finished vehicle illustration, compact phone and large text checks |
| 0.8.0 · Compatibility | Independent owner tests and documented model-specific limitations |
| 0.9.0 · Closed beta | Signed builds, support process and validated rollback plan |
| 1.0.0 · Public Android | Distribution review complete and supported feature matrix published |

## Engineering validation

The [build instructions](../README.md#building-from-source) cover local builds. The Android app uses Compose and a pure Kotlin core. The demo has no credentials, transport, storage or command code. Its five-minute freshness limit is a test value. Determine real freshness and polling limits before live use.

1. Run the automated checks and inspect the merged APK permissions. Install the demo on a test phone. In Normal, verify Silver shows 76%, locked and climate off. Black should show 43%, unlocked and climate on. Switch back, refresh and sign out. Confirm no previous reading leaks into another selection.
2. Retry with each failure scenario. Check that unknown values are never shown as off or locked. Verify the original report time survives refresh. Test large text and portrait rotation. The diagnostic build resets on activity recreation.
3. Verify the [Android owner build](owner-trial.md) against the pinned community library. Keep the public demo offline. Use a mock transport to test challenges, cancellation, rate limits and session expiry before attempting a live session.
4. Record results locally in an ignored file under .tools. Share only sanitized, synthetic reproductions. No owner tests run in CI.

### Proposed implementation boundaries

Keep platform UI and secure storage in Android. Keep normalized vehicle reports, capabilities and command state independent of UI. Evaluate OkHttp, Retrofit and Kotlin serialization for authorized network calls, MockWebServer for response tests, DataStore for preferences and Room only if history is needed. Evaluate WorkManager for deferrable tasks. Precise scheduling needs separate timing tests. For iOS, plan SwiftUI with the same synthetic scenarios and acceptance criteria.

## 0 · Community integration

Develop independently using publicly maintained projects, their licenses, synthetic fixtures and owner-controlled tests. No manufacturer partnership, outreach, or hosted credential broker is part of the plan. Keep sensitive account details and individual vehicle identifiers out of the repository.

1. **Prove the US protocol.** Pin the Genesis-specific MIT Python adapter. Test sign-in, explicit enrollment selection and one cached read through a restricted transport. Reject unknown challenges and prevent automatic retries, live refreshes and location calls.
2. **Validate with one owner.** Use the [owner APK](owner-trial.md) on the owner’s Android phone. Record only outcome categories and field availability. A challenge or denial ends the session. Research compatible community releases before another attempt.
3. **Harden the Android integration.** Keep the phone independent of a computer or Home Assistant. Share synthetic response contracts across the embedded community adapter and Kotlin parser. Test cancellation, account isolation and expiry before offering an owner APK. Keep third-party private credentials out of distributed builds.
4. **Expand by evidence.** Batch climate, heated seat and lock checks into one owner trial before automation. Re-run the same compatibility suite when updating community dependencies. Never treat read access as evidence that a command works.

## 1 · Build the first Android slice offline

Use Kotlin and Compose with the [design guide](design/README.md). Keep the app phone-only initially. Separate session management, vehicle listing, cached status and later command execution behind small interfaces. Start with a simulator and a US implementation sharing the same tests. Reuse data definitions, synthetic fixtures and expected behavior for iOS later.

- Build a vehicle picker, monochrome status screen, manual refresh and sign-out. Use a simple vehicle placeholder. The first build has no command implementation or background jobs.
- Model each report with vehicle identity, observation time, retrieval time and optional readings. Preserve unknown values. Fetching an old report again must not reset its age.
- Run offline tests on every change. Cover no vehicles, two similar vehicles, missing EV fields, stale reports, expired sessions, rate limits, disconnection and switching vehicles while a response is in flight. Verify no request goes to Genesis in CI.

**Exit** — Install on an Android phone, switch between synthetic vehicles, and demonstrate fresh, stale and unavailable states without exposing one vehicle’s data on another.

## 2 · Read-only baseline (first owner pass complete)

Run the Android owner APK. The owner enters credentials only on their phone. Stop on an additional verification challenge. Never request them in chat. Keep the first session in memory. Disable network body logging, analytics and crash uploads.

| Step | Check | Stop condition |
| --- | --- | --- |
| Baseline | Confirm official app access, enrolled vehicle and service eligibility. Note lock, battery, range, climate and report time. | Resolve account or subscription issues in the official channel first. |
| Sign in | Start one interactive sign-in and complete any required verification. | On rejection, unexpected PIN prompt, unsupported challenge or throttling, stop. No automatic retries. |
| Select | List enrolled vehicles and explicitly select the Electrified GV70 using a locally masked identifier. | Stop if identity or authorization is ambiguous. |
| Read | Request cached status once. Compare each field with the baseline at comparable timestamps. Discard incidental location. | No forced wake, separate location lookup or command. Mark missing or inconsistent readings unknown. |
| End | Sign out, clear local state and reopen. Check the official app still works. | Investigate retained data or session interference before repeating. |

Record a sanitized result with model year, market, powertrain, reported generation, app version, verification method category, field availability, report age and pass/fail. Exclude VIN, account identifiers, secrets, coordinates, raw payloads and headers. Reproduce parsing problems with invented fixtures.

**Exit** — Demonstrate repeatable access in a second owner-initiated session. Before persistent login, test expiry, revoked access, refresh if supported, and sign-out with Android Keystore-backed protection for stored session material. Never retain the password or PIN.

## 3 · Verify manual controls individually

Add the command interface only after read-only validation. Bind each request to the selected vehicle, prevent duplicate taps and track pending, confirmed, rejected and unknown outcomes. A server acknowledgment alone is insufficient. Never resend an ambiguous command automatically.

1. With the owner present, vehicle parked outdoors, physical key available and official app ready, verify climate stop is available before starting. Test start, physically confirm airflow, test stop and confirm shutdown. Use the official controls if needed.
2. Test lock and then device-authenticated unlock separately. Verify physical door state and a newer vehicle report after each. Restore the intended lock state.
3. Simulate lost responses, app restart, stale status, expired authorization and account switching. Keep uncertain outcomes visible and block conflicting actions until resolved.

**Exit** — Record evidence per command. Investigate seat heating separately after basic HVAC works. The example generation 2 fixture and the community client's generation 3 seat handling leave support unresolved.

## 4 · Complete the MVP and test scheduling

- **Core MVP** — Manual climate start and stop, lock and unlock, command outcome notifications and a left-unlocked reminder. Require fresh parked and unlocked observations spanning a grace period. Alert once and clear on confirmed relock. If fresh data is unavailable, disclose the monitoring gap. Establish acceptable polling limits before background use.
- **Next milestone** — Cancellable countdown, then weekday pre-warm starts. Prove unattended authorization is supported without storing a PIN. Bind schedules to account and vehicle, recheck eligibility, skip missed runs and prevent duplicates. Test reboot, clock changes, offline mode, battery restrictions and sign-out. If unattended execution is unavailable, offer a clearly labeled reminder with manual start.

**Exit** — Verify notifications on a physical phone with permissions granted and denied. Measure actual timer delivery before making reliability claims. Release manual controls independently if automation is blocked.

## 5 · Expand and publish

Track market, model, year, powertrain, reported generation and service entitlement per feature. Distinguish unknown, advertised, verified and unsupported. Keep unverified commands disabled in public builds. Never infer EV behavior from the GV70 name alone.

| Vehicle cohort | Initial test scope |
| --- | --- |
| US 2025 Electrified GV70 | Owner pilot, then independent confirmation from another owner |
| Other US Electrified GV70 years | Repeat enrollment, status and each command before adding coverage |
| US GV60 and Electrified G80 | Read-only beta first, then separate command trials |
| Combustion models and other regions | Separate access and remote-start assessments. No inherited EV automation. |

Before external testing, document connection requirements and limitations, retain the AGPL-3.0-only project license and third-party notices, audit dependencies and remove private data and any unlicensed design references from public artifacts and repository history. Publish synthetic demo data, compatibility table, setup instructions, privacy notice and a private security reporting channel. Keep the project clearly independent of Genesis.

Start with a signed closed Android beta. Test upgrades, logout, accessibility, network outages and recovery from upstream changes. Pause rollout on account lockouts, wrong-vehicle data, duplicate commands or false success. Before public distribution, review store requirements, signing key custody, incident response and rollback procedures. Publish known limitations alongside each release.

**Later** — Charge status and limits, charging commands, health, location, lights and horn, then iOS as capacity permits. Treat proximity unlock and digital key as separate projects.

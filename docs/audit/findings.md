# OpenGenesis audit

## 2026-12-30 · Initial local baseline

Working tree including uncommitted changes. Core passed 35 tests and the Python community suite passed 42. The owner manifest checker passed against existing build output. Owner unit tests were blocked at Kotlin compilation. No live requests to Genesis or device tests.

| Priority | Finding | Evidence and next check |
| --- | --- | --- |
| P1 | Connected build fails | Dashboard.kt 1499–1511 declares chargingActive and limitReached twice. Only one limit check includes the capability guard. Resolve that difference and rerun the owner unit task. |
| P2 | Partial status can turn active widget indicators off | PreWarmReceiver.kt 169–174 defaults missing charging and climate flags to false. Check a partial report against a previously active snapshot and distinguish absent fields from explicit false. |
| P2 | Background polling can mislabel a lost session as vehicle rejection | owner_api.py 952–975 returns HALTED on session expiry or Stop. Background runners at 1071, 1120 and 1165 group it with ERROR. Preserve an unconfirmed outcome when polling stops. Widget handling already uses generic unconfirmed wording. |
| P2 risk | Slow background work may outlast the receiver | PreWarmReceiver.kt 66–103 holds goAsync through network work. The Python quick action can spend 12 seconds sleeping plus sign-in, status, submission and three progress calls. Check execution lifetime before changing scheduling. |

Coverage so far includes selected status, climate and lock paths in the Python bridge and background receiver. Foreground orchestration, remaining subsystems and performance measurements are pending.

## Follow-up · 2026-12-30

- Removed the duplicate charging declarations and retained the capability guard. The connected debug Kotlin build and all three owner unit tests passed.
- Partial widget reports now retain charging, climate and lock values when the corresponding flags are absent or null.
- Interrupted polling after submission now retains SUBMITTED. A mocked lock regression test distinguished HALTED from ERROR and verified a single command call. The existing scheduled and extended climate test passed.
- Moved receiver network work into a non-exported JobService. Redelivered items are skipped. Timers and schedules retain their existing alarm window. Other jobs expire after one minute and widget approval still expires after five seconds. The merged manifest check passed.

Still unverified on device: partial widget reports, delayed dispatch, process interruption and slow-network behavior. Android can defer jobs. Stopping a coroutine cannot forcibly interrupt a blocking Python call already in progress.
## Release stabilization · 2026-12-30

- Traced foreground session reuse, renewal, refresh, command polling, cancellation and sign-out. A successful renewal already returns its first report to refresh. The foreground widget writer now keeps previous per-vehicle readings on partial reports, including lock, charging and climate. Missing climate state no longer drops the saved session on opening a vehicle.
- Reviewed saved account removal, background access checks, app logging, manifest exposure and the offline demo. Disabled the main activity's Recents screenshot on Android 13 and later. Earlier Android versions retain existing behavior.
- Reviewed capability checks and unsupported command handling. Compatibility beyond the documented vehicle trials remains unverified.
- Both local debug builds, adapter verification, manifest check and Kotlin suites passed (35 core tests cached and three owner tests). The demo APK has no internet permission. Python passed 43 tests. Lint reported zero errors, 49 owner warnings and four demo warnings. The exact alarm call checks availability and falls back on permission failure.
- Reviewed candidate paths and scanned text for common secret and personal data patterns. No matching credentials found. This does not establish distribution rights or replace inspection of the final signed APK.

Device follow-up remains necessary for partial reports, background job delays and sign-out during in-flight requests. No live vehicle operations were performed.

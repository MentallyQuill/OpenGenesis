# Multi-account garage review

Local development build, 31 December 2026. No release artifact or live account was used for this review.

## What changed

| Area | Failure addressed | Regression coverage |
| --- | --- | --- |
| Identity | An enrolled sibling could pass a membership check without being the vehicle that returned the report. Commands now require the selected vehicle to match the active session. | UsGarageTest, GarageAccessTest, test_providers.py |
| Switching | Opening a cached vehicle changed the active widget target before the switch succeeded. Screens now keep their state per vehicle, and a failed switch restores the prior context or shows a labeled offline report. | Device check required |
| Credentials | A saved account switched to session-only could retain a primary record. The vault updates affected records in one commit and retains other accounts. | GarageAccessTest covers primary selection. Android Keystore and disk failure still require device checks. |
| Access removal | A queued job could outlive the registration that authorized it. Work now checks a per-registration identifier, and retirement disables schedules. | GarageAccessTest covers stale work. Alarm delivery and process death require device checks. |
| Shared vehicles | A shared VIN could be hard to disambiguate in widgets and confirmations. Account choice is now visible, and changing the preferred account leaves unrelated defaults alone. | Device check required |
| Provider data | Duplicate Kia vehicle keys, conflicting nested VINs, inactive enrollments and stale capability overrides could lead to incorrect authorization. | Offline response fixtures in test_providers.py |
| Recovery | A damaged primary record could block access to other saved accounts. Restoring a hidden vehicle could use an unrelated primary login. | Device check required |
| Navigation | Generic launcher intents could open the wrong account from a pinned widget or notification. Navigation now requires a visible vehicle and its current registration. | GarageAccessTest covers destination resolution. Android intent delivery needs a device. |

## Device checks before a public preview

Use test accounts or simulated services. Record only service, masked account label, VIN suffix and outcome. Keep credentials, identifiers, coordinates and response bodies out of screenshots and logs.

1. Upgrade an existing Genesis installation. Verify that profile, login, schedules and widget bindings stay attached to the original vehicle.
2. Connect two accounts with the same email on different services and a second account on one service. Check one shared VIN and two different vehicles with matching model names and VIN suffixes.
3. Switch repeatedly with a slow connection. Cancel during login and status fetch. Verify the previous dashboard, climate presets, history and follow-active widget stay together. Check a temporary outage separately from an expired login.
4. Change a default, then prefer a different account for a shared vehicle. Verify that schedule ownership and pinned widget bindings do not change. Tap each widget and notification with the app running, locked and cold.
5. Disconnect while work is queued, then re-add the same account. Confirm old work is rejected, old widget links require reassignment and retired schedules remain disabled. A command already submitted can still complete.
6. Change a saved login to session-only. Lock and reopen. Verify a different saved login still works and the session-only account cannot run timers or schedules.
7. Hide all cars for one account, reconnect it and restore one. Simulate an unreadable primary record, a revoked enrollment and a failed credential commit separately. Confirm recovery never requires clearing other accounts.
8. Exercise Kia verification, cancellation and token renewal. Compare real enrollment flags and charge targets against the offline fixtures before enabling any additional commands. Verify that unknown capabilities fail closed.

## Remaining limitations

Credential records and garage metadata use separate Android stores. Interrupting the process between updates still needs recovery testing. The Python transport cannot recall a submitted request. Scheduling uses the existing inexact fallback when exact alarms are unavailable. The provider fixtures demonstrate routing behavior and do not establish live compatibility for a specific vehicle.

# Early project research

Historical design notes and comparisons. See [current compatibility](compatibility.md) for preview behavior. The early seat-heating hypothesis below was superseded by the Gen 2 test.

## What to build on

| Project | Evidence and use |
| --- | --- |
| [US Home Assistant integration, MIT](https://github.com/MarcusTaz/ha_kia_hyundai_USA/blob/5ace3720a006276732336eb31724bd69b5a35555/custom_components/ha_kia_hyundai/kia_hyundai_api/us_genesis.py) | Best first protocol reference. Dedicated US Genesis implementation covers sign-in, enrollment, cached status, lock, unlock, EV climate start and stop, command tracking, charging and charge limits. Study its [polling tests](https://github.com/MarcusTaz/ha_kia_hyundai_USA/blob/main/tests/test_genesis_polling.py) before enabling background work. |
| [BetterBlueKit, MIT](https://github.com/schmidtwmark/BetterBlueKit/blob/main/Tests/BetterBlueKitTests/GenesisUSATests.swift) | Strongest model match. US Genesis tests use a 2025 GV70 EV enrollment and status example from [kia_uvo issue 1455](https://github.com/Hyundai-Kia-Connect/kia_uvo/issues/1455). Covers brand selection, parsing and a cached-status error. Use synthetic equivalents in our tests. [BetterBlue](https://github.com/schmidtwmark/BetterBlue) is the native iOS app reference. |
| [Bloo](https://github.com/ServerReset/Bloo) | Android and Wear OS reference for phone controls and climate presets. GitHub reported no repository license. Use for design research only unless reuse rights are established. |
| [Hyundai Kia Connect API](https://github.com/Hyundai-Kia-Connect/hyundai_kia_connect_api/blob/master/hyundai_kia_connect_api/VehicleManager.py) and [kia_uvo](https://github.com/Hyundai-Kia-Connect/kia_uvo#readme), MIT | Python routes US Genesis to the Hyundai US client. The integration matrix marks US Genesis updates and locks, leaving climate and charging blank. Treat each command as independently unverified. |
| [Bluelinky](https://github.com/Hacksore/bluelinky), [Bluelocke](https://github.com/devindxdev/bluelocke) and [E-GMP Scriptable](https://github.com/andyfase/egmp-bluelink-scriptable), MIT | Node.js comparison and iOS widget, shortcut and dashboard examples. No confirmed US GV70 seat control from these references. |

## Heated seats are the key uncertainty

The Swift fixture reports vehicleGeneration 2. The US Python adapter sends seatHeaterVentInfo and optional duration only for EV generation 3 or later. For the example car, that implementation would omit both. This is a client decision, not proof of a vehicle restriction. A seat status reading alone cannot establish remote control.

Check the owner's enrollment generation, climate availability and seat capabilities. Verify ordinary climate first. Only test a documented supported seat setting with the owner present, then confirm physical heating independently of cabin warming. The private owner build offers experimental seat heat only for seats with explicit heating support and recognized levels. Keep it out of public builds pending verification. Do not infer generation from model year or override enrollment flags.

## Android MVP and acceptance checks

Proposed stack is Kotlin and Compose with a small, isolated US Genesis client. Keep Android scheduling, notifications and device authentication separate from vehicle models and command state so iOS can reuse the same test cases. Begin phone-only, with no hosted credential store or Home Assistant requirement.

1. **Read-only connection.** Complete account sign-in and any verification locally. Select the enrolled vehicle explicitly. Display lock state, climate state and source timestamp. Mark missing or old data unknown. Protect session material with Android Keystore-backed storage. Exclude credentials, PIN, tokens, VIN and location from logs and fixtures.
2. **Manual controls.** Test lock, unlock, climate start with Fahrenheit temperature, and stop individually while parked with a physical key available. Require an unlocked phone and fresh strong biometric authentication for each unlock and widget command. Track pending, confirmed, failed and unknown outcomes. Confirm with command results and fresh state where available. Never replay an ambiguous command automatically.
3. **Notifications.** Report failures and uncertain outcomes. For a left-unlocked reminder, require fresh parked and unlocked observations spanning a configurable grace period, then notify once per episode. Cancel on relock. Test stale data, denied notification permission and duplicate updates. Avoid location polling. [Issue 47](https://github.com/MarcusTaz/ha_kia_hyundai_USA/issues/47) documents repeated PIN failures during background location requests. Stop on authentication or PIN rejection.
4. **Pre-warm timers.** Once manual climate works, add a cancellable “start in 20 minutes” countdown and a repeating local start time with weekday selection. Show the next run and distinguish delay from HVAC runtime. Check vehicle identity and eligibility at execution, deduplicate runs, skip expired starts and report missed runs. Test offline operation, reboot, time-zone changes and daylight saving transitions. Phone scheduling depends on connectivity and Android background execution. Do not promise exact delivery.

Defer automatic locking and unlocking, horn and lights, charging controls, health, location and digital key. Verify each separately. Keep the official app available during validation.


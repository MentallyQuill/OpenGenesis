# Contributing to OpenGenesis

OpenGenesis is an open-source alternative to the official Genesis companion app. Right now, active testing is focused on the **Gen 1 US Electrified GV70 (2023–2025)**, and **contributions that add or verify support for other Genesis models, trims, and regions are especially welcome**.

**Own a Genesis?** You can help without writing code. [Test the Android release and share your results](docs/vehicle-testing.md), even if everything works.

Start with the [build guide](docs/build.md), [vehicle compatibility matrix](docs/compatibility.md), and [development plan](docs/development-plan.md). For UI work, see the [design guide](docs/design/README.md).

By submitting original contributions, you agree to license them under [AGPL-3.0-only](LICENSE). Identify third-party material and include its license notices.

## Adding support for another vehicle

Expanding OpenGenesis to other Genesis models (such as 2026+ Electrified GV70, GV60, Gasoline GV70, Electrified G80, or non-US regions) relies on community testing and pull requests.

- Describe the model, model year, region, powertrain, and capability you want to add or verify before changing a capability gate.
- Keep vehicle capabilities capability-driven rather than hardcoding assumptions from model names or years.
- Use synthetic test fixtures that mirror the relevant response shapes and edge cases — never commit raw responses, VINs, tokens, or account identifiers.

## Pull request workflow

1. Work on a branch. Keep changes focused and preserve unrelated local edits.
2. Reproduce the behavior with synthetic data. Include missing fields, stale reports, and rejected requests when relevant. Never use live credentials, real vehicle commands, or raw service payloads in tests.
3. Complete the checks below for the parts you changed.
4. Explain the user-visible change, what you tested, and any unknowns. Document new permissions and supply provenance and redistribution terms for every new asset or dependency.

Do not attach APKs, signing files, or account screenshots. For security concerns use [private reporting](SECURITY.md).

## Testing before a pull request

For documentation alone, check the rendered Markdown, links, and any instructions against the current app or workflow. For code changes, run these checks from the repository root after [setting up the build](docs/build.md). In PowerShell replace `./gradlew` with `.\gradlew.bat`.

### All code changes

- Add or update a test for the behavior you changed. For a bug fix, confirm it fails before the fix and passes afterward.
- Run the core tests, build the offline demo, and run Android lint.

```sh
./gradlew :core:test :app:assembleDebug :app:lintDebug
```

If you changed permissions, dependencies, or packaging, inspect the demo APK with Android Studio's APK Analyzer. Its merged manifest must still omit `android.permission.INTERNET`.

### Connected app, adapter, or shared behavior affecting owners

Follow the [connected build setup](docs/build.md#connected-owner-build) for Python 3.14 and the pinned adapter. In your activated virtual environment, also run the [CI checks](.github/workflows/android.yml) below. Stop and investigate any adapter or dependency checksum mismatch.

```sh
./gradlew -Powner :owner:verifyAdapter :owner:assembleDebug :owner:lintDebug :owner:testDebugUnitTest
python tools/check_owner_manifest.py
python tools/check_owner_apk.py
python -m pip install --require-hashes --only-binary=:all: -r tools/community/requirements.txt
python -B -m unittest discover -s tools/community
```

### Check the affected flow

- For UI changes, open the affected screen with sample data on a device or emulator. Try the normal path, an empty or error state, and leaving and reopening the screen. Record the Android version. For connected startup, stop at the sign-in form.
- For vehicle support, cover both an eligible vehicle and one with missing or unsupported capabilities. Verify unrelated models retain their existing controls.
- For commands, simulate rejection and timeout. Check that neither appears as confirmed success and that stale data stays labeled.

In the PR, list commands and outcomes, manual steps and observations, and anything skipped with a reason. A live account or vehicle is never required for a PR.

## Gallery updates

The current images were captured in Chromium from the supplied V095 HTML prototype. For Android replacements, use an isolated presentation build rendering the actual screens with synthetic state and no live service access. Keep production screenshot protection intact. Review every frame for identifiers and locations. Capture Home, Climate, Charging, Health, schedules, activity, Garage, vehicle editing, enrollment, settings, and telemetry. Add Android widgets when available. Label the source and version accurately.

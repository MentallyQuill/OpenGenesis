# Contributing to OpenGenesis

OpenGenesis is an open-source alternative to the official Genesis companion app. Right now, active testing is focused on the **Gen 1 US Electrified GV70 (2023–2025)**, and **contributions that add or verify support for other Genesis models, trims, and regions are especially welcome**.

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
3. Run the [local build checks](docs/build.md#offline-demo). For connected changes also run the [owner and Python checks](SECURITY.md#building-and-reviewing-updates).
4. Explain the user-visible change, what you tested, and any unknowns. Document new permissions and supply provenance and redistribution terms for every new asset or dependency.

Do not attach APKs, signing files, or account screenshots. For security concerns use [private reporting](SECURITY.md).

## Gallery updates

The current images were captured in Chromium from the supplied V095 HTML prototype. For Android replacements, use an isolated presentation build rendering the actual screens with synthetic state and no live service access. Keep production screenshot protection intact. Review every frame for identifiers and locations. Capture Home, Climate, Charging, Health, schedules, activity, Garage, vehicle editing, enrollment, settings, and telemetry. Add Android widgets when available. Label the source and version accurately.

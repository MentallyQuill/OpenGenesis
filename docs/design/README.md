# OpenGenesis design guide

[Project overview](../../README.md) · [Reference gallery](#reference-gallery)

OpenGenesis should feel like an extension of the vehicle's instrument panel. A driver opening the app should be able to tell whether the doors are locked, how far the car can go, and whether climate is running before touching a control.

## V097 visual identity

Use the [OpenGenesis wordmark](../media/wordmark.svg) on dark surfaces. The splash screen pairs the thin silver OPEN and heavier platinum GENESIS with a large illuminated GV70 profile. Keep the original spacing and stroke weights.

Use side silhouettes with fine champagne highlights for Home and Garage. Reserve the overhead diagram for tire and opening reports. Avoid photographic vehicle cutouts. Keep paint selection distinct from the accent used for active controls.

The [README gallery](../../README.md#interface-preview) pairs sample screens with crops of the original obsidian artwork. Use the [header](../media/obsidian-header.jpg) at 1500 × 570, [Rise](../media/obsidian-rise.jpg) or [Fold](../media/obsidian-fold.jpg) at 1500 × 1010, and [reports](../media/obsidian-reports.jpg) at 1040 × 1010. Place lettering in the quiet areas and keep champagne highlights outside the phone displays. Use only sample accounts, masked identifiers and simulated locations.

## Home screen

Use the upper portion for vehicle state and the lower portion for frequent actions. Keep the primary controls visible on compact phones by reducing the illustration first.

1. Show the vehicle name and the age of the last vehicle report.
2. Pair estimated range with battery percentage. A pair of thin parallel lines can show charge level. Both lines represent the same value.
3. Center the illuminated vehicle profile on the dark canvas. Keep the vehicle in place as state changes.
4. Summarize locks and climate in plain language. Use platinum for key values and readable gray for connecting words.
5. Place labeled lock and climate actions within thumb reach. Show the next scheduled start below them, with a way to edit or cancel it.
6. Use a short list for secondary destinations such as Schedules and Settings. Align a thin icon, label, optional summary and trailing chevron on each row. Reserve chevrons for navigation. A command button should say what it does.

If the connection drops, keep the last report visible. “Offline · Last reported locked at 8:42 AM” separates connection status from the last known door state.

For the MVP, omit unavailable features. Add charging controls once supported. Keep technical details available on demand.

## Color and materials

Build a complete grayscale interface first. Separate surfaces with small changes in brightness. Use a fine border only where adjacent controls would otherwise merge. Keep most screens to one visible accent.

| Role | Starting value | Use |
| --- | --- | --- |
| Carbon | `#0A0B0C` | Main canvas |
| Graphite | `#151719` | Panels |
| Gunmetal | `#222529` | Raised controls |
| Brushed steel | `#393D42` | Selected surfaces and tracks |
| Titanium | `#858B92` | Secondary labels where contrast permits |
| Silver | `#C2C7CD` | Icons, controls and supporting text |
| Platinum | `#F2F4F6` | Primary values and headings |

| Chromatic role | Starting value | Use |
| --- | --- | --- |
| Gold | `#F5B82E` | Selected action, current marker or key information |
| Blue | `#329DFF` | Confirmed cooling |
| Vermilion | `#FF4938` | Confirmed heating or critical alert, distinguished by icon and copy |

Prototype the idle home screen in **monochrome silver first**. Compare gold and electric mint (`#00E5AD`) against that baseline with identical layout and data. Champagne and ice blue remain alternatives. Each replaces the primary accent. Never add a fourth hue. If ice blue becomes primary, distinguish cooling with a snowflake and explicit text. Use silver for charging progress.

For segmented controls such as Timer and Schedule, use a compact rectangular graphite track with a 4–6 dp radius. Give the selected segment a platinum fill and carbon text. Keep the other labels silver. Preserve the full touch area even when the visible control is compact.

Use dark text on bright fills where it improves contrast. Check actual foreground and surface pairs, especially titanium on raised surfaces. Target at least 4.5 to 1 for normal text and 3 to 1 for large text and essential control graphics. Pair every color cue with a label, icon or shape.

## Shape and detail

Combine long, continuous lines with crisp corners. Use a consistent spacing scale of 4, 8, 12, 16, 24 and 32 dp. Start with 20 dp screen margins. Adapt to platform conventions and text scaling.

| Component | Corner radius |
| --- | --- |
| Small indicator | 2 dp |
| Input | 4–6 dp |
| Button | 6–8 dp |
| Card | 8–12 dp |
| Large panel | 12–16 dp |
| Bottom sheet | 16–20 dp |

- **Parallel lines** echo the vehicle lighting. Use them once per view for a progress track, selected tab or loading indicator.
- **Angular details** work best at a point of emphasis. Try a chamfered edge or a diamond marker on a scale. Keep ordinary buttons simple.
- **Curves** belong on the vehicle silhouette, airflow paths and rotary controls. Reserve pills for compact groups where the shape clarifies the interaction.
- **Materials** should suggest matte graphite and brushed metal. Use smoked glass over imagery only when text stays readable. Keep diamond textures faint and away from text. Avoid heavy shadows, glossy panels and stacks of nested cards.

## Type and icons

Prototype with Geist and Geist Mono. Use the sans serif for controls and sentences, tabular figures for changing values, and monospace sparingly for technical readings. Start at 36–44 sp for the main reading, 20–24 sp for headings, 16 sp for controls and body text, and 14 sp for supporting labels.

> Doors **locked** · Climate **off**<br>
> Pre-warming starts at **7:10 AM** on **weekdays**.

Use sentence case. Reserve spaced capitals for short instrument labels. Keep units next to values and allow labels to wrap at larger font sizes.

Draw icons on a consistent grid with medium strokes, squared or gently rounded ends and simple automotive silhouettes. Pair consequential actions with verbs such as **Lock** and **Unlock**. Give controls at least 48 × 48 dp touch areas on Android and 44 × 44 pt on iOS.

## Vehicle and motion

Use a simplified isometric or near-orthographic GV70 with satin metal, soft studio lighting, subtle contact shadows and no scenery. Keep the vehicle legible at phone size. Use a top-down cabin view when spatial relationships matter, such as seat selection on supported vehicles.

Use subtle silver edge lighting at rest. While a climate request is pending, show “Starting climate…” beside the control and leave the cabin unchanged. Illuminate the cabin only after confirmation. Use neutral light if the vehicle reports climate activity without specifying heating or cooling.

Keep transitions short and interruptible. Use a gentle haptic tick at each temperature step and offer direct adjustment buttons alongside the ruler. Respect reduced motion. Avoid decorative loops and delays before actions become available.

## Interaction examples

| Situation | What the driver sees |
| --- | --- |
| Unlock requested | “Unlocking…” with a pending indicator. Require device authentication before sending. Show “Unlocked” only after confirmation. |
| No confirmation | “Unlock not confirmed” with the last known state, timestamp and a refresh action. Never silently resend. |
| Climate active | “Climate on · Set to 72°F” with a visible Stop action. Illuminate the cabin in blue or red only when the mode is known. |
| Countdown | “Starts in 20 min · 7:10 AM” with Cancel. Label runtime separately so the delay cannot be mistaken for heating duration. |
| Recurring schedule | Show the next local start time, selected weekdays and an enabled switch. Distinguish a scheduled start from a confirmed start. |
| Stale report | “Last reported locked at 8:42 AM” with Refresh. Avoid a reassuring current-state indicator. |
| Unlocked reminder | Identify the vehicle and observation time. Clear the reminder after a confirmed relock. |

## Reference gallery

These notes describe five visual references and a Starlink collection. The original images and preview gallery are kept locally in docs/design/references and excluded from distribution.

| Reference | What to carry forward |
| --- | --- |
| Dark calendar and isometric stacked chart | **01 · Data and depth**. Borrow the tonal layers and simple isometric forms. Reduce the palette and tighten the corners. |
| Illuminated three-dimensional form above a slider | **02 · Lighting**. Use one dimensional focal point with soft edge lighting. Keep the surrounding canvas quiet. |
| Summary with bright key phrases and a segmented activity track | **03 · Hierarchy**. Emphasize key words within a sentence. Use a single marker to locate the present on a timeline. |
| Transit map paired with route progress and upcoming stops | **04 · Time and progress**. Align events along a continuous track. Subdue elapsed events and emphasize the next one. |
| Photo editor with adjustment ruler and technical data grid | **05 · Control layout**. Keep the subject above the tools. Borrow the fixed index, fine ticks and compact telemetry grid for climate and vehicle details. |

### 06 · [Starlink for iOS on Mobbin](https://mobbin.com/apps/starlink-ios-cf097b0c-a402-4ea8-9fba-1fdced94de9b)

The strongest pattern across these supplied examples is how the hardware sits directly on the black canvas. Light defines its silhouette. The controls below use simple rows, with bright fills reserved for the selected option. Test this composition in silver before introducing an accent.

Starlink montage including the Online home screen and its navigation rows

**Home.** Place the GV70 directly on graphite with a soft contact shadow. Keep the last report time beside vehicle status. If the connection drops, show both facts separately, for example “Offline · Last reported locked at 8:42 AM”. Keep lock and climate actions visible above the secondary navigation rows.

| Reference | OpenGenesis application |
| --- | --- |
| Dish above a selected metric and comparison chart | **Telemetry.** Lead with one reading. Use a solid silver line for the current period and a muted dotted line for the previous one. Label both directly or in a legend. |
| Network diagram above a list of connected devices | **Cabin.** Pair a spatial diagram with labeled rows. For supported seat controls, highlight the selected seat in the overhead view and repeat its position and setting in the row below. |
| Compact segmented selector, settings rows and slide controls | **Scheduling.** Try a platinum selection on a graphite track for Timer and Schedule. Show only the relevant fields below. If testing slide confirmation for unlock, retain device authentication and an accessible button alternative. |
| Single blue arc with a large numeric speed reading | **Climate.** Give the target temperature the strongest type and label it “Set to”. Keep any measured cabin temperature separate. Use an arc only if it adds useful scale information. |

## Review before shipping

- Does the GV70 remain the focal point without a surrounding card or decorative glow?
- Can someone distinguish a navigation row from a command before tapping?
- Does illumination reflect confirmed activity, even when a command takes several seconds?
- Can someone identify vehicle state and freshness in grayscale?
- Are pending, confirmed, failed and unknown outcomes visually distinct?
- Can someone reach the main actions with large text enabled on a small phone?
- Is the next scheduled start clearly different from remaining runtime?
- Does each accent, texture and animation communicate something useful?

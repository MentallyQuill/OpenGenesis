# Chapter 3: Home and Everyday Controls

## While a command is running

You can open another screen while the vehicle responds. After 15 seconds, Home shows that it is waiting for the vehicle. If you tap another command, the app identifies the active request and does not queue the second one. Wait for the result before deciding whether to send another command.

If the result is unconfirmed, tap it to request live status. You can also tap the report timestamp to sync. Reports at least an hour old are marked stale. While offline, you can browse saved data. Check the timestamp again after reconnecting.

Tap the door status for Vehicle Health or the climate countdown for Cabin Climate. Manual climate settings are saved separately for each vehicle.

The **Home** screen is your instrument panel. Before you tap any command, you can see which vehicle is active, how old the report is, how much range you have, whether the doors are locked, whether climate is running, and whether any vehicle warning needs attention.

---

## Reading the Home screen

![Home shows battery level and range. Efficiency shows miles per kWh.](../media/0.8.1/hero.jpg)
*Home shows battery level and range. Efficiency shows miles per kWh. Sample data.*

From top to bottom, **Home** is organized into seven zones:

1. **Header bar:**
   - **Top-left:** Your active vehicle's name with a small down chevron (`⌄`). Tap it to open **MY GARAGE** and switch vehicles.
   - **Directly under the vehicle name:** The **observation age** and **sync source** — for example, `14m · Cached` or `Now · Live`.
   - **Top-right:** The **Live sync** icon (circular arrows) and the **Settings** gear icon.
2. **Range and energy bar:**
   - Large estimated range on the left (e.g., `212 mi` or `341 km`) and percentage on the right (e.g., `78%`), followed by a chevron (`›`).
   - Two thin parallel lines (**Twin Parallel Lines**) below the numbers show your charge or fuel level. On EVs, a small Champagne vertical tick marks your **AC charge limit**.
   - **Where tapping it goes:** On EVs, tapping this area opens **Charging**. On gas vehicles, it opens **Fuel & Efficiency**.
3. **Vehicle silhouette & status line:**
   - Your vehicle's painted side profile. Tap the car image to open **Vehicle Status** (tires, open windows/doors, 12V battery, location, and Surround View).
   - Beneath the car: door state and climate state on one line — for example, **`Locked · Climate off`**, **`Unlocked · Climate 72° · 7m 42s`**, or **`Lock — · Climate off`** if door state is missing.
   - Beneath that: either **`All systems normal · 12V 88%`**, a highlighted caution cue (e.g., **`Front left tire · 30 psi`**) that opens **Vehicle Status**, or temporary command/sync notices.
4. **Home Controls action row:**
   - Starts with **Lock**, **Unlock**, and **Climate** (up to 5 customizable tiles; long-press any tile to open **Home Controls**).
5. **Temperature strip** *(climate-capable vehicles)*:
   - `−` and `+` buttons around your target temperature (`62°–82°F`), an inline **`+10m`** extend pill when climate is running, and small icons on the right showing active defrost/wheel/seat selections. Tap the temperature number or right-side icons to open **Cabin Climate**.
6. **PRESETS grid** *(climate-capable vehicles)*:
   - Shows 1 to 4 pinned presets in 1 or 2 rows. Tap a preset's name to edit it; tap its play/clock button to run or arm it; tap **All ›** (or long-press a preset card) to open **Presets**.
7. **Pre-Warm row** *(climate-capable vehicles)*:
   - Shows your next armed timer or repeating schedule (or **`Pre-Warm · Off`**). Tap to open **Pre-Warm**.

---

## Understanding status indicators, observation times, and missing data

### Observation age and Cached vs. Live

The line under your vehicle name tells you two separate facts:

- **Observation age:** How long ago the **vehicle itself** recorded the report (`Now` for under 45 seconds, `14m` for minutes, `3h` for hours, `2d` for days, or `—` if the vehicle did not include a timestamp).
- **Source (`Cached` vs. `Live`):**
  - **Cached** means OpenGenesis read the most recent report already stored on Genesis servers. It is fast and does **not** wake your car's 12V battery, but the reading may be hours old if the car has been parked.
  - **Live** means you explicitly asked the car to wake up and send a fresh report.

> **Important:** A reading of `Locked` with `4h · Cached` only tells you the car reported being locked four hours ago — not that it is locked right now. Always check the age before relying on a status reading.

### Missing readings (`—`)

If the vehicle or Genesis omits a sensor field, OpenGenesis displays **`—`** (or **`Lock —`**). **A missing reading means unknown, never safe or "all clear."**

### Low energy escalation

When your battery or fuel drops to **20% or lower**, or estimated range drops to **45 mi (72 km) or lower**:

- **Low (`≤ 20%` or `≤ 45 mi`):** Twin bars switch to your accent color and display **`Low battery`** (EV) or **`Low fuel`** (gas).
- **Critical (`≤ 10%` or `≤ 25 mi`):** Numbers and bars switch to accent color, bars gently pulse (when motion is Smooth), and a solid **`Charge soon`** or **`Refuel soon`** badge appears.

### Energy flow animation on EVs

When **Screen transitions** is set to **Smooth**, the twin parallel bars animate directionally on EVs:

- **Left → right shimmer:** Actively charging.
- **Right → left reverse shimmer:** Driving, or unplugged while cabin climate is running.
- **Still:** Parked and idle, or plugged in and paused.

---

## Refreshing vehicle status

Use **Live sync** whenever you see an old lock, range, or climate reading and want the car to report its current state.

**Starting screen:** **Home**.

1. Check the vehicle name and observation age under it (for example, `3h · Cached`) *(Marker 1)*.
2. Tap the **Live sync** icon (circular arrows) in the top-right corner of **Home** *(Marker 2)*.
3. Wait while the icon spins and the status line beneath the car reads **`Syncing live…`** (up to 45 seconds) *(Marker 3)*.
4. Check the updated subtitle under your vehicle name *(Marker 4)*.

**How to tell it worked:** The spinning stops, the subtitle updates to **`Now · Live`**, and your readings update (your home-screen widgets and Efficiency log update automatically too).

**If it did not work:**

- **`Vehicle didn't wake in time (HTTP 502/504). Tap sync to retry.`** — The car's cellular modem did not answer in time (common in parking garages or poor coverage). Your previous report stays visible unchanged. Try once more after a moment, or check the car directly.
- **`Status transfer interrupted. Last report unchanged.`** — Your phone's network dropped mid-response. Check signal and tap **Live sync** again.
- **`Session expired.`** — OpenGenesis returns to **Connection stopped**; tap **Return** and unlock again.
- **Want a zero-wake cached check instead?** Open **Settings → Telemetry** and tap **Cached refresh**.

---

## Locking and unlocking doors

Sending a remote command is a multi-step check. OpenGenesis **never** marks a door locked or unlocked just because you tapped the button.

![Check the vehicle before you confirm. Activity lists recent requests.](../media/0.8.1/activity.jpg)
*Check the vehicle before you confirm. Activity lists recent requests. Sample data.*

### Lock doors

**Starting screen:** **Home** (with **Lock** in your Home Controls row).

1. Confirm the vehicle name at the top-left of **Home** is the car you mean to lock.
2. Tap **Lock**.
3. In the confirmation popup (**Lock doors** — `Lock [Your vehicle].`), tap **Confirm**.
4. Wait while the **Lock** tile shows **`Locking…`** with a moving accent border (**perimeter snake**), followed by **`Confirming… (1/6)`** through `(6/6)` (up to ~70 seconds) and **`Updating status…`**.

**How to tell it worked:** The confirmation finishes, the status line under the car reads **`Locked`**, and the **Lock** tile highlights. Any pending Walk-Away door alert is automatically cancelled.

### Unlock doors

**Prerequisites:** **Android 11 or newer**, phone unlocked, and an enrolled **strong biometric** (fingerprint or Class 3 face). A phone PIN, pattern, or password **cannot** approve door unlock.

**Starting screen:** **Home**.

1. Confirm the active vehicle name at the top-left.
2. Tap **Unlock**.
3. In the confirmation popup (**Unlock doors**), tap **Confirm**.
4. Complete the Android strong biometric prompt titled **`Unlock`** (you have 60 seconds; tapping **Cancel** stops without sending anything).
5. Wait for **`Unlocking…`** → **`Confirming…`** → **`Updating status…`**.

**How to tell it worked:** The status line updates to **`Unlocked`** in your accent color. If **Doors left unlocked** reminders are turned on in **Notifications & Guards**, OpenGenesis automatically arms a follow-up check in case you forget to relock.

**If Unlock is disabled or blocked:**

- On Android 8–10, the **Unlock** button is disabled (`Device authentication requires Android 11 or later.`).
- If no strong biometric is enrolled, OpenGenesis shows `Unlock requires an unlocked phone and an enrolled strong biometric.`. Enroll a fingerprint or Class 3 face in **Phone settings** first.

---

## Flashing lights and sounding the horn

You can trigger **Flash Lights** and **Horn & Lights** either from **Home** (if you added them in [Home Controls](08-garage-and-personalization.md#arranging-home-controls)) or anytime from **Vehicle Status** (scroll below the **LOCATION** card).

- **Flash Lights:** Sends immediately when tapped (no popup dialog) and flashes exterior lights silently. Success shows **`Exterior lights flashed.`**.
- **Horn & Lights:** Opens a confirmation popup titled **`Sound horn & flash lights?`** (`Triggers an audible horn and exterior lights on [Your vehicle].`). Tap **Honk & Flash** to send, or **Cancel** to back out. Success shows **`Horn & lights triggered.`**.

---

## Understanding command outcomes (Pending, Confirmed, Rejected, Unknown)

After you confirm a command, OpenGenesis sends it **once** (never silently resending) and polls Genesis up to 6 times over ~70 seconds to verify delivery.

| Outcome | What you see on Home / Activity | What it means | What to do |
| --- | --- | --- | --- |
| **Pending** | Moving border around the button; **`Locking…`** → **`Confirming… (2/6)`**; **`Pending`** in Activity | The request was accepted by Genesis and OpenGenesis is waiting for the vehicle to confirm. | Wait for confirmation. Do not tap repeatedly. |
| **Confirmed / State observed** | Button stops animating; status line updates; **`Confirmed`** or **`State observed`** in Activity | Genesis confirmed delivery (**Confirmed**) and a newer vehicle report matched the new state (**State observed**). | Done. |
| **Rejected / Failed** | **Diagnostic card** (shows HTTP code, server code, and plain explanation) or **`[Action] failed.`**; **`Failed`** in Activity | Genesis or the vehicle refused the command (for example, a door is open, ignition is on, or the feature is unsupported on your trim). Your session stays active. | Read the plain explanation, tap **Clear** on the card, check the vehicle condition, and adjust before retrying. |
| **Unknown / Unconfirmed** | **`[Action] unconfirmed. Sync live to verify.`** or **`Outcome unknown. Sync live to verify.`**; **`Unknown`** or **`Sent`** in Activity | Communication timed out or dropped before a final answer arrived. **The car may or may not have acted on the command.** | **Do not assume it failed or succeeded.** Tap **Live sync** (or check the car directly) to verify the vehicle's actual state before trying again. |

> **Why a button stays temporarily disabled after a command:** To prevent accidental double commands, OpenGenesis blocks repeating the same action (such as tapping **Lock** twice in a row) while its outcome is unknown or already confirmed, until a newer report shows the opposite state (or the request explicitly failed).

---

## Cancelling while waiting

If a sync, command, location lookup, or camera capture is taking too long, you can stop waiting:

1. Tap **Cancel** next to the busy text under the car (for reads/syncs), or press Android **Back** anytime the app is busy.
2. Read the notice that appears:
   - For reads (**Sync**, **Location**, **Surround View**): **`Stopped waiting.`**
   - For commands (**Lock**, **Unlock**, **Climate**, **Charging**): **`Stopped waiting. The command may still complete. Sync live to verify.`**

> **Important:** Cancelling stops your phone from waiting — it **cannot** recall a command that has already reached Genesis. Always run **Live sync** or inspect the car to verify what happened.

---

## Checking command history in Activity

**Activity** lists every remote command you sent during the current foreground session, newest first.

**Starting screen:** **Home**.

1. Tap the **Settings** gear icon in the top-right corner.
2. Tap **Activity** (the number on the right shows how many commands are in this session).
3. Review each command's name, local time sent, and status (**State observed**, **Confirmed**, **Failed**, **Pending**, **Sent**, or **Unknown**).

> **Note:** Activity is session-only. It clears when you lock the app, leave the app, or sign out.

---

## Inspecting Telemetry

**Telemetry** shows the detailed readings from your vehicle's most recent report in one place.

![The latest report includes tire pressure and 12 V battery level when available.](../media/0.8.1/health.jpg)
*The latest report includes tire pressure and 12 V battery level when available. Sample data.*

**Starting screen:** **Home**.

1. Tap the **Settings** gear icon in the top-right corner.
2. Tap **Telemetry** (the right side displays your vehicle's connected-service generation, such as `Gen 2`).
3. Review the fields:
   - **MODEL** and **POWERTRAIN** (`EV` or `ICE` + generation)
   - **ODOMETER** and **CAPACITY** (usable kWh or tank size)
   - **OBSERVED** (clock time the car recorded the report) and **SYNC** (`Live` or `Cached`)
   - **TARGET TEMP**, **DEFROST**, **WHEEL HEAT**, **REAR / MIRRORS**
   - **AC / DC LIMIT** (EV) or **FUEL LEVEL** (gas), and **12V AUX**
   - **GPS COORDS** (`Protected` until unlocked, or `Available`) and **UNITS**
   - **TPMS** (sensor mode such as `PSI`, `Parked (255)`, or `Lamps only`) and **TIRES**
4. Use **Cached refresh** (0 vehicle wakes) or **Live sync** (wakes vehicle) at the bottom to return to **Home** and refresh.

---

**Next:** [Chapter 4: Climate](04-climate.md)

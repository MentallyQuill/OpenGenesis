# Chapter 4: Climate

OpenGenesis lets you warm or cool your cabin before you get in, save favorite combinations as one-tap presets, and extend an active climate run for an extra 10 minutes.

---

## Which climate controls appear for your vehicle

Your connected service and saved equipment determine which controls appear. If a row is missing, review **My Garage → Edit vehicle → Features & equipment**. Front and rear heating are separate choices. Setting a feature to **Equipped** cannot grant an unsupported command.

- **Cabin temperature (`62°F–82°F` / `16.5°C–28°C`):** Available on all climate-capable vehicles.
- **Front** (front windshield defrost): Available on all climate-capable vehicles.
- **Rear & Mirrors** (rear window and side mirror defrost): Enabled unless your vehicle explicitly reports no support.
- **Wheel** (heated steering wheel): Enabled unless your vehicle explicitly reports no support.
- **Heated seats (top-down cabin seat diagram):** Shown **only** on vehicles whose enrollment and connected-service generation advertise remote seat heating — specifically eligible **Gen 3+ EVs** and capable **gasoline (ICE)** models.
  - On **Gen 2 EVs** (such as the verified US **2025 Electrified GV70**), Genesis rejects remote seat-heat commands, so OpenGenesis intentionally hides the seat map instead of offering a broken button.
  - When supported, front seats cycle through **Off → Low → Med → High** (1 to 3 bars) and rear seats toggle **Off / On** (1 bar). A small accent dot in the top-right corner of a seat indicates the car currently reports that seat as heated.

---

## Configuring and starting Cabin Climate



### Quick temperature change from Home

On **Home**, use the **−** and **+** buttons in the temperature strip to step your target temperature up or down before tapping the **Climate** tile (and confirming **Start climate**).

### Full Cabin Climate screen

**Starting screen:** **Home**.

1. Tap the temperature number or the small icons on the right side of the temperature strip to open **Cabin Climate**.
2. Set your target temperature (`62°F–82°F`, shown in `°F` or `°C` per your unit setting):
   - Tap **−** or **+** for 1-degree steps, or
   - Tap or drag horizontally along the **temperature ruler** (ticks mark `62`, `67`, `72`, `77`, `82°F`).
3. Tap any supported comfort tiles you want to include: **Front**, **Rear & Mirrors**, and **Wheel** (active tiles highlight in your accent color).
4. Choose your runtime using the segmented bar:
   - **10 min** — Standard single remote climate run.
   - **20 min · Extended** — Runs 10 minutes, then automatically sends a continuation request for 10 more minutes *(requires a saved login via **Use Biometrics**)*.
5. Tap supported seats to choose a heating level.
6. For an immediate start, leave **Start delay** at **Now**. Tap **Start** and confirm when prompted. For a later start, use the instructions below.

**How to tell it worked:** The **Start** button shows **`Starting…`** with a moving perimeter border while confirming. Once the vehicle confirms, the fan icon spins (when motion is Smooth), **Home** shows **`Climate [Temp] · 9m 59s`** with a depleting Champagne underline bar, and the cabin begins conditioning.

**If it did not work:**

- **`Choose 10 minutes. Extensions require a saved login.`** — Switch the duration back to **10 min**, or sign out and sign back in with **Use Biometrics** checked.
- **Diagnostic card (rejected):** Check that all doors, hood, and tailgate are closed, the vehicle is in Park with ignition off, and (for EVs) battery charge is not critically low.
- **`Start climate unconfirmed. Sync live to verify.`** — The confirmation timed out. Run **Live sync** on **Home** to see whether climate actually started before retrying.


### Start climate later

Before arming a timer, make sure the vehicle can run safely at the scheduled time. Never schedule an engine start in an enclosed garage. Use a saved secure login and keep the phone online.

![The start delay gauge with 20 minutes selected](../media/0.9.0/quick-delay.png)
*Cabin Climate with a 20-minute delay. Sample data.*

1. Open **Cabin Climate** and set temperature, runtime and comfort options.
2. Tap or drag the diamond on **Start delay** to **10**, **15**, **20**, **30**, **45** or **60** minutes. Return to **Now** to clear an unarmed selection.
3. Tap **Start in 20m** for a 20-minute delay. The button reflects your choice. The app saves a copy of these climate settings for this timer.
4. Look for **Timer armed** and the remaining wait. To change the delay or settings, tap **Cancel timer** and arm a replacement. If the vehicle has already started, use **Stop**.

For example, at 7:00 a 20-minute delay requests a start around 7:20. A 10-minute runtime then runs until about 7:30 if the service confirms promptly. Check vehicle status before relying on the cabin temperature.

---


## Stopping Cabin Climate

You can stop active climate from **Home** or from **Cabin Climate**:

- **From Home:** Tap the highlighted **Climate** tile (or the stop square on the active pinned preset card) → tap **Confirm** on **Stop climate**.
- **From Cabin Climate:** Tap **Stop** next to the **Start** button → tap **Confirm** on **Stop climate**.

**How to tell it worked:** After confirmation, the countdown bar disappears and **Home** displays **`Climate off`**.

---

## Countdowns and extending climate by +10 minutes

### How the countdown works

The 10-minute countdown (`Climate 72° · 7m 42s`) and its depleting underline bar **never start ticking until your vehicle confirms climate is running**. It is a local estimate anchored to confirmation time — your car's actual climate cutoff controls when heating or cooling stops.

### Extending an active session with `+10m`

**Prerequisites:** Climate is confirmed running, you signed in with **Use Biometrics** (saved login), and you have not already used an extension since the last time the car was started.

**Starting screen:** **Home** while climate is active.

1. Locate the **`+10m`** button in the center of the temperature strip.
2. Tap **`+10m`**.
3. Confirm the notice **`Extended +10m armed.`** appears and the pill changes to **`Extended`**.

### What happens automatically at the end of the first 10 minutes

- About 10 minutes 35 seconds (`635 seconds`) after confirmation, OpenGenesis checks your car's live status in the background and sends a second **Start climate** command with the same settings.
- If the first 10-minute run is still active when OpenGenesis checks, it automatically retries **once** 45 seconds later.
- **Safety aborts:** OpenGenesis automatically cancels the extension if:
  - You already turned on or started driving the vehicle, or
  - Your EV battery is **below 20%**.
- **Maximum remote limit:** After a confirmed extension starts, the center pill changes to **`Max`** and the status line shows **`Max extended · Start vehicle to reset`**. Genesis vehicles limit consecutive remote starts until you start the car normally.

### How to recognize an unsuccessful extension

Because the extra 10 minutes is a **separate continuation command**, it can fail even when the first 10 minutes succeeded:

- If the extension succeeded, a fresh 10-minute countdown starts and the strip shows **`Max`**.
- If the extension did **not** succeed, the **`Extended`** label disappears, the countdown stops, and **Home** returns to **`Climate off`** after your next sync. Tap **Live sync** to confirm the cabin state before starting a new request.

---

## Creating, editing, and pinning presets

Presets save your favorite temperature, defrost, wheel, seat, duration, and optional **start delay** so you can trigger them in one tap.

OpenGenesis includes three starter presets (automatically adjusted to your vehicle's capabilities):

- **Heat-Up** — `82°F`, 20 min extended, Front defrost, Rear & Mirrors, Wheel, and front seats (where supported).
- **Cool-Down** — `62°F`, 10 min.
- **Defrost** — `78°F`, 10 min, Front defrost, Rear & Mirrors, Wheel.



### Create a new preset

You can create a preset in two ways:

- **From Cabin Climate:** Adjust your settings, then tap the **Save preset** bookmark icon in the top-right corner. This saves a new preset named `Custom` and opens **Edit Preset** so you can rename and refine it.
- **From Presets:** On **Home**, tap **All ›** on the **PRESETS** header → tap **`+`** (top-right) or **+ New Preset** (bottom).

### Edit a preset (including Start Delay)

**Starting screen:** **Home** (tap any pinned preset's name) or **Presets** (tap any preset row in **ALL PRESETS**).

1. Enter a name under **PRESET NAME** (up to 24 characters).
2. Set the target temperature using **−** / **+** or the temperature ruler.
3. Choose comfort options and a runtime. Scroll to **Start delay** just above **Save Preset**.
4. Drag the diamond from **Now** to any five-minute step up to **120m**. Read the exact delay beside the heading. With a screen reader, use its slider adjustment gesture.
5. Tap **Save Preset**. Saving does not arm a timer. Run the preset when you want the countdown to begin.

![Preset editor showing the delay gauge](../media/0.9.0/preset-delay.png)
*The preset is set to wait one hour before requesting climate. Sample data.*

> **Important distinction — Start Delay vs. Runtime:** A preset with a **20m** start delay (`In 20m` with a clock icon) waits 20 minutes before **starting** the cabin climate. It does **not** mean the cabin will run for 20 minutes. Runtime (`10 min` vs `20 min · Extended`) is controlled separately.

### Pin up to 4 presets to Home (drag and drop)

**Starting screen:** **Home → PRESETS → All ›** (or long-press any pinned preset on Home).

1. Look at the **ON HOME SCREEN** box at the top. It holds **SLOT 1** through **SLOT 4**.
   - Filling only Slot 1 and/or Slot 2 keeps **Home** to **1 row**.
   - Filling Slot 3 or Slot 4 automatically expands **Home** to **2 rows**.
2. To pin a preset from **ALL PRESETS**, drag its grip handle (`⋮⋮`) — or long-press anywhere on the preset card — and drop it onto **SLOT 1–4**.
3. To swap two pinned presets, drag one slot card onto another slot.
4. To clear a slot, tap the **−** button on that slot card, or drag the slot card down onto the **ALL PRESETS** area (**DROP HERE TO CLEAR SLOT**).

### Run, arm, or cancel a preset

- **Immediate preset (`Now`):** Tap the play triangle (`▶`) on the preset card → tap **Confirm** if prompted, or wait for climate to start. While that preset is running, the button turns into a stop square (`■`); tap it to stop climate.
- **Delayed preset (`15m`, etc.):** Tap the clock icon (`🕒`) on the preset card. You will see **`[Preset] armed · Starts in Xm`** and the badge updates to **`Armed`** with remaining minutes. Tap the **`×`** button on the armed preset card anytime to cancel the countdown.

### Delete a preset

1. Open **Edit Preset** for the preset you want to remove.
2. Tap the **trash icon** in the top-right corner.

> **Note:** OpenGenesis keeps at least **1 preset** in your garage, so the trash icon is hidden when only one preset remains. Deleting a preset automatically removes it from any pinned Home slot and cancels any active timer using that preset.

---

**Next:** [Chapter 5: Charging and Range](05-charging-and-range.md)

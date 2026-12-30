# Chapter 7: Vehicle Reports, Location, and Cameras

Tapping your vehicle silhouette on **Home** opens **Vehicle Status** — your central screen for tires, open windows and doors, 12V auxiliary battery, key fob and fluids, live GPS compass guidance, Maps directions, **Surround View** 360° cameras, and **Flash Lights** / **Horn & Lights**.

---

## Reading Vehicle Status

**Starting screen:** **Home**.

1. Tap your vehicle's silhouette (or tap the **`All systems normal`** / caution cue line directly beneath it).
2. The **Vehicle Status** screen opens. Tap the **Live sync** icon in the top-right corner anytime if you want a fresh reading from the car.

### Tires and openings diagram

The top-down outline shows all four tires (**FL**, **FR**, **RL**, **RR**), side windows, and the rear tailgate:

- **Numeric pressure (e.g., `36 psi`, `248 kPa`, `2.5 bar`):** Shown when your car reports individual tire pressure values. A tire below `33 psi` or flagging a TPMS warning lamp highlights in your accent color.
- **`OK` / `Low`:** Shown on vehicles that report TPMS warning lamps without numeric PSI values.
- **`—` (dash):** Shown when the car has not reported tire pressure — for example, many Genesis models send a parked placeholder value (`255`) until you drive for a few minutes. **A dash (`—`) means no reading was reported, NOT that the tire is fine.**
- **Open windows & tailgate:** An open window lights up along the side of the diagram with **`Window open`**. An open tailgate highlights the rear seam with **`Tailgate open`**.

### Stacked caution list

Directly under the diagram, OpenGenesis lists every active warning reported by the car in plain language:

- Low tire pressure (`Front left tire · 30 psi` or `Front left tire low`)
- Open windows (`Front right window open`)
- Open doors (`Front left door open`), `Tailgate open`, `Hood open`, or `Doors unlocked`
- `12V aux battery low · X%` (when below `65%`)
- `Washer fluid low`, `Brake fluid check`, or `Key fob battery low`

If no warnings are reported, the line reads **`All systems normal · 12V X%`** (or **`All systems normal`** if 12V wasn't reported). Remember: missing sensor fields do not guarantee an all-clear.

### Auxiliary health cards (`12V AUX`, `KEY FOB`, `FLUIDS`)

- **12V AUX:** Shows your 12-volt auxiliary battery percentage and progress bar (highlights in accent color below `65%`).
- **KEY FOB:** Shows **`OK`**, **`Low`**, or **`—`** (for the smart key battery).
- **FLUIDS:** Shows **`OK`**, **`Check`** (washer or brake fluid warning), or **`—`**.

---

## Finding your vehicle with Location and Compass

OpenGenesis protects your car's coordinates behind **device authentication** (fingerprint, face, or device PIN/pattern/password on **Android 11 or newer**). Coordinates are hidden again automatically after **60 seconds** or as soon as you leave **Vehicle Status**.

### Step 1: Unlock the live compass

**Prerequisites:** **Android 11 or newer** with a screen lock. Optional **Location** permission in Android enables live walking distance and the rotating 3D arrow.

**Starting screen:** **Vehicle Status** (scroll down to **LOCATION**).

1. Tap the **LOCATION** card (initially reads **`Authenticate to locate`**).
2. Complete the device authentication prompt titled **`Vehicle location`**.
3. If your vehicle's last status report did not include coordinates, OpenGenesis automatically performs **one** explicit locate request (**`Locating vehicle…`**) and halts immediately on any PIN or auth error.
4. If Android asks for **Location** permission, allow it to turn on your phone's GPS and compass heading (or decline if you only want to send the pin to Maps).

**How to tell it worked:** A notice says **`Compass unlocked. Tap again for Maps.`**, and the card displays:

- **Distance and cardinal direction** (e.g., `240 ft NE` or `~0.4 mi West`) using your chosen distance unit (`mi`/`ft` or `km`/`m`).
- **3D isometric compass arrow** pointing toward your car in real time as you turn your phone.
- **GPS precision bars (1 to 3 bars):**
  - **3 bars (solid rim):** Strong phone GPS (`≤ 22 m`) and vehicle report under 2 hours old.
  - **2 bars (dashed rim, `~` prefix):** Approximate phone GPS (`22–65 m`) or vehicle report 2–24 hours old.
  - **1 bar (`Est.` badge, dashed rim, `~` prefix):** Weak phone GPS (`> 65 m`) or vehicle report older than 24 hours — run **Live sync** if the car may have moved.

### Step 2: Open exact directions in your Maps app

> **Privacy notice:** Opening your Maps app sends your car's exact latitude and longitude outside OpenGenesis. Your Maps app has its own privacy policy and history settings. Close **Vehicle Status** when you are done.

1. While the compass is unlocked (within 60 seconds), tap the **LOCATION** card a **second time**.
2. Complete the **`Vehicle location`** authentication prompt again.
3. Your default Maps app opens directly to the car's exact raw coordinates (`geo:0,0?q=lat,lon`, with Google Maps web fallback if no native maps app handles it). OpenGenesis never sends coordinates to a separate address-lookup service.

**What still works if you decline phone Location permission:** After authenticating once, the card shows **`Open map · Enable compass`**. You will not see a live walking distance or pointing arrow, but tapping again and authenticating still hands the exact coordinates to your Maps app.

**If Location did not work:**

- **`Device authentication requires Android 11 or later.`** — Location is unavailable on Android 8–10.
- **`Vehicle did not report GPS coordinates.`** — The car may be parked indoors or underground without satellite lock.
- **`No maps app installed.`** — Install a maps app or web browser on your phone.

### Flash Lights and Horn & Lights from Vehicle Status

Directly beneath the **Surround View** row in **Vehicle Status**, you always have quick access to **Flash Lights** (flashes silently immediately) and **Horn & Lights** (asks **`Sound horn & flash lights?`** → **Honk & Flash**) to help spot your car in a crowded lot — even if you did not pin them to **Home Controls**.

---

## Using Surround View (360° cameras)

Where your Genesis is equipped with Surround View Monitor (SVM) and enrolled for remote camera capture, **Surround View** lets you request a fresh 360° exterior still image or view the last cached snapshot stored by Genesis.

> **Availability & verification notice:** Surround View availability varies by model, trim, and Genesis Connected Services plan, and remains **unverified on a live vehicle** as of 0.8.1.

> **Privacy notice:** Camera images stay **in memory (RAM) only** and are automatically wiped when you leave the app or sign out. OpenGenesis never saves camera photos to your phone unless you explicitly tap **Save**. Keep people, license plates, driveways, and identifiable surroundings out of screenshots and public bug reports.

![Vehicle Status includes location. Camera access depends on the vehicle.](../media/0.8.1/cameras.jpg)
*Vehicle Status includes location. Camera access depends on the vehicle. Sample data.*

### Request a new 360° capture

**Prerequisites:** **Android 11 or newer** with device lock, supported vehicle with Surround View enrollment, and doors/tailgate/mirrors in a valid parked state.

**Starting screen:** **Vehicle Status** → tap **Surround View**.

1. Notice OpenGenesis starts on a calm ready screen (**`360° Exterior Cameras`**) — it does **not** automatically flash an old cached photo from a previous location.
2. Tap **Capture New 360°**.
3. Complete the device authentication prompt titled **`Capture Surround View`**.
4. Wait while OpenGenesis reads the baseline timestamp, wakes the vehicle cameras, and polls for the fresh composite every 15 seconds (usually 15–30 seconds; times out after **120 seconds**). You can tap **Cancel** anytime to stop waiting.

**How to tell it worked:** The viewer appears with the capture timestamp (`MM/DD HH:MM UTC · Live`) in the header and your 360° top-down view ready to inspect.

### View the last cached snapshot (no vehicle wake)

1. On the **Surround View** ready screen, tap **View last cached snapshot**.
2. Complete the **`Surround View`** device authentication prompt.
3. Always check the timestamp and **`Cached`** badge in the top-left — a cached photo may show an **earlier parking spot** from a prior day.

### Inspecting angles, dewarping, zooming, saving, and clearing

Once an image is loaded in the viewer:

- **Switch camera angles:** Use the bottom bar (**360°**, **Front**, **Rear**, **Left**, **Right**, **Grid**), or tap the front/rear/left/right edges directly on the **360°** top-down view, or tap any quadrant inside **Grid**.
- **Straighten fisheye lenses:** On Front, Rear, Left, Right, or Grid views, use the bottom-left toggle to switch between **Straight** (rectilinear dewarped view, default) and **Wide** (native fisheye lens view).
- **Zoom and pan:** Tap the bottom-right **`1×` / `2×`** pill, tap the image, or pinch-to-zoom (`1×` to `3.5×`) and drag to pan.
- **Save a photo intentionally:** Tap **Save** in the top-right corner of the viewer. Only the currently selected view is saved to your phone's **`Pictures/OpenGenesis`** folder (`Saved [Angle] to Photos`).
- **Check camera info or wipe from memory immediately:** Tap the **`i`** (info) icon in the top-right header to view image dimensions, lens FOV, and dewarp mode, or tap **Clear from memory** to wipe the snapshot from RAM immediately.

### If Surround View did not work

- **`Previous capture still pending (HT_533)`** — Your car is still finishing an earlier capture request. Wait a moment, then tap **View last cached snapshot** instead of triggering another capture.
- **`Timed out after 120s — tap Read Cached to check again`** — The car took longer than two minutes or had weak signal. Wait a moment and tap **View last cached snapshot** to see if the image arrived.
- **Diagnostic card (HTTP 400/404 or rejected):** Your vehicle trim or Connected Services plan may not support remote Surround View, or a door/mirror/trunk may be open.

---

**Next:** [Chapter 8: Garage and Personalization](08-garage-and-personalization.md)

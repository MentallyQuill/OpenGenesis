# Chapter 8: Garage and Personalization

OpenGenesis works smoothly with one vehicle or a multi-vehicle garage. This chapter explains how to switch vehicles, customize nicknames and vehicle artwork, style the app's appearance, arrange **Home Controls**, and choose measurement units — including which settings stay with one vehicle and which apply across the whole app.

---

## Which settings follow a vehicle vs. the whole app

| Scope | Settings included |
| --- | --- |
| **Per vehicle** *(follows each individual car)* | Nickname, Genesis model silhouette & paint (or custom photo), **Home Controls** button row, **Climate Presets** and 4 pinned Home preset slots, **Pre-Warm** timers and weekly schedules, **Notifications & Guards** (Walk-Away, Bluetooth device, Evening Plug-In, 12V, TPMS, fluids/fob, widget confirmations), **Efficiency** history and usable battery / fuel tank capacity, and **Trip Boost** state. |
| **App-wide** *(applies to every vehicle on your phone)* | **Appearance** (accent color, background, rim highlight, button fill, corner geometry), **Screen transitions** (`Smooth` / `Reduced` / `Off`), **Units & Region** (and updates all widgets), and **Auto-select vehicle**. |

---

## Switching and managing vehicles in Garage

![Set a nickname and choose a model and paint color for the illustration.](../media/0.8.1/garage.jpg)
*Set a nickname and choose a model and paint color for the illustration. Sample data.*

### Check which vehicle is active and switch cars

Always check the vehicle name in the **top-left corner of Home** before sending a command.

**Starting screen:** **Home**.

1. Tap your vehicle name and chevron (`⌄`) at the top-left to open the **MY GARAGE** dropdown.
2. Each car shows its thumbnail, nickname, odometer (if reported), and last saved summary (range, `%`, and `Charging` / `Climate` / `Locked` / `Unlocked`). A checkmark (`✓`) marks your currently active car.
3. Tap another vehicle in the list to switch to it.
4. Wait while OpenGenesis shows **`Opening [Vehicle]…`**.

**How to tell it worked:** The **Home** header updates to the new vehicle's name, silhouette, range, and per-vehicle presets and controls.

**If switching fails while offline:** If you have already opened that vehicle during this session, OpenGenesis can show its saved snapshot with the notice **`Offline · Showing saved report.`**. Otherwise, it keeps your previous vehicle active (`Could not switch. Previous vehicle retained.`).

### Add another vehicle or connect a second Genesis account

1. Open **MY GARAGE** (tap top-left on **Home**) and tap **＋ Add Vehicle** (or go to **Settings → Manage Garage → ＋ Add vehicle**).
2. Choose one of the options:
   - **＋ Restore [Vehicle]:** Re-adds a vehicle you previously removed from Garage.
   - **Refresh enrolled vehicles:** Re-checks Genesis Connected Services for newly enrolled vehicles on the current account.
   - **Connect another account:** Returns to **Sign in** while linking the new account into the same Garage group (check **Use Biometrics** when signing in so both accounts stay available for quick switching).

### Customize nickname, model silhouette, paint, order, and default vehicle

**Starting screen:** **Settings → Manage Garage** (or **MY GARAGE → Manage**).

1. Tap the vehicle you want to edit.
2. Review its **ODOMETER** card and **VIN** card (masked by default; tap **Show** / **Hide** to reveal only the last 4 characters for identification).
3. **Nickname:** Type a custom name (up to 32 characters) under **Nickname**, then tap **Save nickname**.
4. **Model silhouette, year, and factory paint:**
   - Choose from all **9 Genesis models** (`GV70 EV`, `GV60`, `G80 EV`, `GV70`, `GV80`, `GV80 Coupe`, `G70`, `G80`, `G90`), pick a model year, and tap any paint swatch (tap **All 22** / **Year colors** to browse all 22 factory Genesis colors).
   - **Important:** Changing the silhouette or paint only changes the artwork — it **never** enables EV charging, heated seats, or other features your real car does not support.
5. **Custom photo:** Tap **Choose vehicle image** to pick a local photo from your phone (or tap **Reset image** to go back to the painted Genesis silhouette).
6. **Default vehicle & list order:**
   - Tap **Use as default vehicle** so future sign-ins open this car automatically (when **Settings → Auto-select vehicle** is on).
   - Tap **Move up** or **Move to top** to change the vehicle's order in **MY GARAGE**.
7. **Reassign widgets:** If you already placed home-screen widgets, you can tap **Pin widget #[N] to this vehicle** here (or tap **Widget #[N] · Follow active vehicle** on the main **Manage garage** list).
8. Tap **Done** when finished.

### Remove a vehicle from Garage

> **Warning:** Removing a vehicle deletes its local saved credentials, schedules, timers, efficiency history, and widget bindings on this phone (your actual Genesis Connected Services enrollment is untouched, and commands already sent to the car may still complete). If you remove the currently active vehicle, OpenGenesis returns you to the **Sign in** screen.

1. Open **Settings → Manage Garage** and tap the vehicle.
2. Scroll to the bottom and tap **Remove from Garage**.
3. Read the confirmation popup (**`Remove vehicle?`**) and tap **Remove from Garage** to confirm.

---

## Customizing Appearance and Motion

![Change the accent color and choose which buttons appear on Home.](../media/0.8.1/personalization.jpg)
*Change the accent color and choose which buttons appear on Home. Sample data.*

**Starting screen:** **Home** → **Settings** (gear icon).

### Appearance studio

1. Tap **Appearance**.
2. Use the **Resting** and **Active** preview tiles at the top to see every change live as you adjust:
   - **ACCENT COLOR:** Pick from 6 presets (**Champagne**, **Titanium**, **Copper**, **Mint**, **Glacier**, **Magma**) or tap the color well on the right to open the custom color picker (touch pad, hue rail, `#HEX` entry, and an automatic dark-mode contrast guard offering **Lighten** if your chosen color is too dark).
   - **BACKGROUND:** Choose **Carbon** (default obsidian gradient), **Solid** (includes a one-tap **OLED Black** `#000000` button or custom dark color with a **Deepen** contrast guard), or **Custom** (set **Top** and **Bottom** colors, swap `⇄`, **Angle** `0°–360°`, **Blend horizon** `20%–90%`, or pick from 5 presets: **Carbon Depth**, **Champagne Warmth**, **Midnight**, **Espresso**, **Storr Pine**).
   - **BUTTONS & SURFACES:** Adjust **Rim highlight** (`Off` to `100%` in 5% steps), **Button fill** (**Gradient**, **Smoked Glass** with **Glass tint density** `35%–88%`, or **Flat**), **Gradient style** (**Top-Lit**, **Deep**, **Reverse**), and **Corner geometry** (**Sharp**, **Tailored**, **Soft**).
3. Tap **Reset** in the top-right corner anytime to restore default Obsidian & Satin Champagne styling (your **Screen transitions** preference is kept).

### Screen transitions (Motion & Interface)

On the main **Settings** screen under **MOTION & INTERFACE → Screen transitions**, choose:

- **Smooth** — Subtle slide & crossfade, spinning fan, breathing alerts, and charging flow animations.
- **Reduced** — Gentle crossfades only; pauses ambient animation loops (automatically selected by default if Android's system animations are turned off).
- **Off** — Instant screen cuts and zero motion; pending buttons show a static accent outline instead of a moving perimeter snake.

---

## Arranging Home Controls

**Home Controls** lets you customize the action button row on **Home** for each vehicle (from 1 to 5 buttons).

**Starting screen:** **Settings → Home Controls** (or **long-press any action button** directly on **Home**).

1. Check the **LIVE ROW PREVIEW** at the top:
   - **1–3 buttons:** Spacious labeled tiles.
   - **4 buttons:** Tight labeled tiles.
   - **5 buttons:** Compact **icon-only** tiles (labels hidden to fit cleanly across phone widths).
2. Quickly apply a layout preset using **3 Classic** (`Lock, Unlock, Climate`), **4 + Lights**, or **5 Compact** (`Lock, Unlock, Climate, Lights, Horn`), OR customize individually:
   - Under **PINNED ON HOME**, use the **up (`↑`)** and **down (`↓`)** arrows to reorder buttons, or **`×`** to remove one (at least 1 button must remain).
   - Under **AVAILABLE COMMANDS**, tap **+ Add** next to **Lock**, **Unlock**, **Climate**, **Flash Lights**, **Horn & Lights**, or **Charge · EV** (maximum 5 buttons; **Charge** appears only on EVs).
3. Tap **Reset** in the top-right corner to restore `Lock`, `Unlock`, and `Climate`.

---

## Choosing measurement units

**Units & Region** changes display units across every screen and home-screen widget immediately without altering your underlying vehicle data.

![Choose units for distance, temperature, tire pressure and efficiency.](../media/0.8.1/units.jpg)
*Choose units for distance, temperature, tire pressure and efficiency. Sample data.*

**Starting screen:** **Settings → Units & Region** (also reachable from the top-right region pill on **Efficiency**).

1. Under **REGION PRESET**, tap **US**, **Canada**, or **Europe** for a one-tap bundle:
   - **US:** `mi`, `°F`, `psi`, `mi/kWh`, `MPG (US)`
   - **Canada:** `km`, `°C`, `kPa`, `kWh/100km`, `L/100km`
   - **Europe:** `km`, `°C`, `bar`, `kWh/100km`, `L/100km`
2. Or mix and match under **INDIVIDUAL UNITS**:
   - **Distance & Odometer:** `Miles (mi)` or `Kilometers (km)`
   - **Temperature:** `Fahrenheit (°F)` or `Celsius (°C)` *(displayed in 0.5°C increments)*
   - **Tire Pressure:** `psi`, `kPa`, or `bar`
   - **EV Efficiency:** `mi/kWh`, `Wh/mi`, `kWh/100km`, or `km/kWh`
   - **Gas Fuel Economy:** `MPG (US)` or `L/100km`
3. Check the 4 live preview pills (**Range**, **Cabin**, **Tires**, **Eff.**) right under the region bar, or tap **US** in the top-right header to reset to US defaults.

> **Region reminder:** Changing display units to Canada or Europe only changes how numbers are displayed. The app still connects only to **US** Genesis Connected Services accounts.

---

**Next:** [Chapter 9: Schedules, Reminders, and Widgets](09-schedules-reminders-and-widgets.md)

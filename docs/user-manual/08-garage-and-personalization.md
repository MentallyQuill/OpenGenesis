# Chapter 8: Garage and Personalization

OpenGenesis works smoothly with one vehicle or a multi-vehicle garage. This chapter explains how to switch vehicles, customize nicknames and vehicle artwork, style the app's appearance, arrange **Home Controls**, and choose measurement units — including which settings stay with one vehicle and which apply across the whole app.

---

## Which settings follow a vehicle vs. the whole app

| Scope | Settings included |
| --- | --- |
| **Per vehicle** *(follows each individual car)* | Nickname, vehicle identity, equipment & paint (or custom photo), **Home Controls** button row, **Climate Presets** and 4 pinned Home preset slots, **Pre-Warm** timers and calendar schedules, **Notifications & Guards** (Walk-Away, Bluetooth device, Evening Plug-In, 12V, TPMS, fluids/fob, widget confirmations), **Efficiency** history and usable battery / fuel tank capacity, and **Trip Boost** state. |
| **App-wide** *(applies to every vehicle on your phone)* | **Appearance** (accent color, background, rim highlight, button fill, corner geometry), **Screen transitions** (`Smooth` / `Reduced` / `Off`), **Units & Region** (and updates all widgets), **Auto-select vehicle** and **Update notifications**. |

---

## Switching and managing vehicles in Garage

Tap the vehicle name at the top of **Home** to open **My Garage**. Check the account and last four VIN digits before switching cars. Select a configured vehicle under **My vehicles** to open it.

![Two configured vehicles and two VINs awaiting setup](../media/0.9.0/garage.png)
*The lower entries still need a profile. The mileage and account help identify each one. Sample data.*

### Set up a vehicle

1. Find the VIN under **Awaiting setup** and choose **Configure**. If it is missing, tap **Refresh enrolled vehicles**. To connect another account, open **Accounts & Services**.
2. In **Vehicle identity**, choose **Genesis**, **Hyundai** or **Kia**, then the model and model year. Use the vehicle's model year, which can differ from the registration year. When the catalog distinguishes generations, that year selects the matching body style.
3. Check **Powertrain**. One available choice is filled in for you. If you see a list, choose the type listed on the vehicle paperwork. A hybrid and a plug-in hybrid are separate choices. If the model is missing, choose **Custom model**, enter its name and select the year and powertrain.
4. Tap **Continue**. In **Features & equipment**, mark each feature **Equipped** or **Unequipped**. Choose automatic climate before setting seat heating, heated steering wheel or rear defrost. Electric and plug-in profiles can show remote charging and charge limits. Camera and location choices depend on the service.
5. Tap **Continue** to open **Appearance**. Choose a paint swatch or **Custom**. You can add a nickname and use **Choose vehicle photo**. To remove the photo, select **Use vehicle artwork**.
6. Tap **Save vehicle**. Find the vehicle under **My vehicles** and open it. Verify its identity and controls before sending a command.

If the powertrain conflicts with the connected service, check the VIN, year and powertrain again. Refresh the account if necessary. Do not choose a different powertrain just to enable a control.

### Edit, reorder or hide a vehicle

Open the vehicle's **…** menu in **My Garage**.

- **Edit vehicle** opens a summary. Choose a section, make your edits, tap **Done**, then **Save vehicle**. Check the powertrain and paint again if you change the year. **Cancel** discards unsaved edits.
- **Set as default** selects a preferred car for **Auto-select vehicle**. Drag the handle to change the list order. Screen reader users can choose **Move up** or **Move down**.
- **Assign widgets** lets you pin an existing widget here or have it follow the active vehicle.
- **Hide from Garage** removes an inactive vehicle from the visible list. Switch cars first if needed. Hiding keeps schedules and widget links active. To restore the entry, open **Hidden vehicles** and tap **Show** beside the VIN.

### Manage accounts

Open **Accounts & Services** to give an account a recognizable nickname or choose **Refresh / reconnect**. If the same VIN is shared by two accounts, schedules stay with the original account.

**Before disconnecting**, check Trip Boost, cancel unwanted timers and record any schedules you need. **Disconnect** removes the account's saved login, local vehicle profiles, schedules, history and widget links. Use **Hide from Garage** if you only want a shorter list. **Lock garage** keeps the account connected.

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

Changing units does not change which US connected services you can use.

---

**Next:** [Chapter 9: Schedules, Reminders, and Widgets](09-schedules-reminders-and-widgets.md)

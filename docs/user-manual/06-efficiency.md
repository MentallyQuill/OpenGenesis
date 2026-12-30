# Chapter 6: Efficiency

The **Efficiency** screen (titled **Fuel & Efficiency** on gasoline vehicles) tracks your real-world driving efficiency over time using your car's own odometer and battery or fuel percentage readings. Everything is calculated and stored locally on your phone — no cloud analytics or external servers are used.

---

## How to open Efficiency

- **Electric vehicles (EV):** **Home** → tap the range/battery bar (**Charging**) → tap the **EFFICIENCY** card.
- **Gasoline vehicles (ICE):** **Home** → tap the range/fuel bar directly (**Fuel & Efficiency**).

![The chart shows estimated miles per kWh for the selected period.](../media/0.8.1/efficiency.jpg)
*The chart shows estimated miles per kWh for the selected period. Sample data.*

---

## What the chart measures and where readings come from

Every time OpenGenesis receives a vehicle report containing both a valid **odometer** reading and an **energy percentage** (battery `%` on EVs or fuel `%` on gas models), it stores a compact sample on your phone (up to the most recent **400 samples** per vehicle).

To avoid cluttering the history, repeated refreshes are skipped unless your odometer changed by at least `0.1 mi`, your energy `%` changed, your charging state changed, or at least 6 hours have passed.

### How samples become driving legs

Because vehicles report battery and fuel levels in whole percentages (`1%` steps), very short trips can look noisy due to rounding. OpenGenesis groups consecutive driving samples into a **driving leg** only when:

- **Normal driving leg:** You have driven at least **10.0 mi** (`16 km`) **and** used at least **5%** battery or fuel since the previous leg.
- **Leg before a charge or fill-up:** If you plug in to charge or refuel, any accumulated driving of at least **6.0 mi** (`10 km`) **and** **3%** is saved as a leg before recording the charge/refuel event.

### What gets filtered out automatically

- **Parked / pre-warm drain:** If your energy `%` drops by `1%–15%` while the odometer moved less than `0.25 mi` (for example, running remote climate while parked), OpenGenesis separates that energy into the **PRE-WARM** (`Parked drain`) stat on EVs so it does **not** drag down your driving efficiency curve.
- **Untracked charges or fill-ups:** If you drive a long distance and charge or refuel while never opening OpenGenesis, the analyzer detects the implausible mileage-per-percent jump and resets the accumulator cleanly instead of plotting a bogus spike.
- **Implausible outliers:** Unedited legs outside `0.6–10.0 mi/kWh` (EV) or `5.0–85.0 MPG` (gas) are automatically excluded.

### Why history may be empty or show "Collecting baseline"

On a fresh install (or after clearing history), OpenGenesis never invents sample data. Until your vehicle has recorded at least two valid reports covering **10 mi and 5% energy use**, the card displays **`Collecting baseline`** (or **`Living curve collecting baseline`**) with a progress bar showing miles and `%` accumulated so far. Simply drive normally and open/sync OpenGenesis occasionally — your curve builds automatically.

---

## Worked example (verified against the app's math)

Here is the exact calculation OpenGenesis runs in `core/src/main/kotlin/Efficiency.kt` and `Units.kt`:

Suppose you drive a **2025 Electrified GV70** with the default usable battery capacity of **`74.0 kWh`**:

1. **Start sample:** Odometer `12,410.0 mi`, battery `78%`.
2. **End sample (after driving):** Odometer `12,438.8 mi`, battery `66%`.
3. **Distance driven (`Δmi`):** `12,438.8 − 12,410.0 = 28.8 mi` (meets `≥ 10.0 mi`).
4. **Battery used (`Δ%`):** `78% − 66% = 12%` (meets `≥ 5%`).
5. **Energy used (`kWh`):** `(12 ÷ 100) × 74.0 kWh = 8.88 kWh` (shown as `8.9 kWh`).
6. **Leg efficiency (`mi/kWh`):** `28.8 mi ÷ 8.88 kWh = 3.243 mi/kWh` (shown as `3.2 mi/kWh`).
7. **Converted to other EV units (when you switch units):**
   - **`Wh/mi`:** `1000 ÷ 3.243 = 308 Wh/mi`
   - **`kWh/100km`:** `62.1371 ÷ 3.243 = 19.2 kWh/100km`
   - **`km/kWh`:** `3.243 × 1.60934 = 5.2 km/kWh`
8. **Real Full Range (100% projected from your actual driving):** `round(3.243 × 74.0) = 240 mi`.
9. **Multi-leg average:** Across multiple legs in your selected window (`7D`, `30D`, `90D`, or `All`), OpenGenesis computes a **distance-weighted average** (`total miles ÷ total energy used`), so a 100-mile highway leg naturally carries more weight than a 12-mile errand leg.

> **Tip — What happens if you adjust usable battery capacity?** If you calibrate the GV70 usable battery from `74.0 kWh` to `76.0 kWh`, every leg's `kWh` and `mi/kWh` recalculates instantly (`8.88 → 9.12 kWh`, `3.24 → 3.16 mi/kWh`), while **REAL FULL RANGE** stays `240 mi` because your real distance per 1% of battery has not changed.

---

## Reading the chart, time windows, and units

1. **Time window bar (`7D` | `30D` | `90D` | `All`):** Tap to filter legs and averages to the last 7, 30, or 90 days, or your entire stored history.
2. **Hero average and quick unit cycling:**
   - The large number shows your distance-weighted average for the chosen window.
   - **Tap the large number or accent unit label** (e.g., `mi/kWh`) to cycle quickly through units (`mi/kWh → Wh/mi → kWh/100km → km/kWh` for EVs; `MPG → L/100km` for gas).
   - Tap the top-right region pill (`US`, `CAN`, `EUR`, or `CUS`) to open **Units & Region**.
3. **Interactive curve:**
   - The solid accent line plots each recorded leg; the dashed horizontal line shows your window average.
   - Small dots along the bottom rail mark legs that began after a **charge** or **refuel** (`Charged 34% → 80% (+34.0 kWh) before leg`).
   - Scroll horizontally across the chart if you have many legs, and tap any point on the curve (or any row under **RECORDED LEGS**) to move the diamond marker and inspect that leg's date, distance, `%` used, and efficiency.
4. **3-column summary strip:**
   - **DRIVEN:** Total distance and leg count in the window.
   - **ENERGY** (EV) or **FUEL USED** (gas): Total kWh or gallons/liters used while driving.
   - **PRE-WARM** (EV, when parked drain `≥ 0.2 kWh`) or **BEST LEG** (highest-efficiency leg in the window).

---

## Calibrating usable battery or fuel tank capacity

OpenGenesis starts with factory usable estimates for each US Genesis model:

| Powertrain | Model | Default usable capacity | Adjustable range (step) |
| --- | --- | --- | --- |
| EV | Electrified GV70, GV60 | `74.0 kWh` *(2026+ GV60 owners can raise to `80.0 kWh`)* | `40.0–120.0 kWh` (`0.5 kWh`) |
| EV | Electrified G80 | `83.0 kWh` | `40.0–120.0 kWh` (`0.5 kWh`) |
| Gas | GV70 | `17.4 gal` | `10.0–30.0 gal` (`0.2 gal`) |
| Gas | GV80 / GV80 Coupe | `21.1 gal` | `10.0–30.0 gal` (`0.2 gal`) |
| Gas | G90 | `19.3 gal` | `10.0–30.0 gal` (`0.2 gal`) |
| Gas | G80 | `17.2 gal` | `10.0–30.0 gal` (`0.2 gal`) |
| Gas | G70 | `15.8 gal` | `10.0–30.0 gal` (`0.2 gal`) |

**Starting screen:** **Efficiency** (or **Fuel & Efficiency**).

1. Scroll to the **Usable battery** (or **Fuel tank capacity**) card near the bottom.
2. Tap **−** or **+** to adjust the capacity for this vehicle.
3. Watch the chart, average, and leg energy figures recalculate immediately.

Capacity is stored per vehicle on your phone.

---

## Editing or deleting a single data point

If a single leg looks skewed (for example, after a short untracked top-off or an odometer glitch), you can correct or remove that one leg **without disturbing neighboring legs**.

**Starting screen:** **Efficiency** (or **Fuel & Efficiency**).

1. Scroll to **RECORDED LEGS** (labeled `Hold to edit`).
2. **Press and hold** the leg row you want to fix.
3. The **Edit data point** popup opens.
4. **To edit the leg:**
   - Update **Distance driven** (in your current `mi` or `km` unit).
   - Adjust **Battery used (%)** (or **Fuel used (%)**) using **−** and **+** (`1%–100%`).
   - Check the live **Recalculated** preview at the bottom of the popup.
   - Tap **Save**. The edited leg is marked **`· Edited`** in **RECORDED LEGS** and still recalculates automatically if you later change units or capacity.
5. **To delete the leg instead:**
   - Tap the **trash icon** in the top-right corner of the **Edit data point** popup.
   - In the **Delete data point?** confirmation dialog, tap **Delete**.

**How to tell it worked:** The curve, window average, and **RECORDED LEGS** list update immediately.

> **Can deleting a point be undone?** No. Once confirmed, that leg is hidden from your efficiency curve permanently (unless you clear all history and start fresh).

---

## Clearing efficiency history

> **Warning — Cannot be undone:** Clearing efficiency history **permanently deletes** all recorded driving legs, raw samples, and point edits for the active vehicle on this phone. Your vehicle's odometer and usable battery / tank capacity setting are kept.

**Starting screen:** **Efficiency** (or **Fuel & Efficiency**).

1. Scroll to the bottom of the screen.
2. Tap **Clear efficiency history** (if there are no samples yet, the button is disabled and reads **`Efficiency history empty`**).
3. Read the **Clear efficiency history?** warning carefully.
4. Tap **Clear History** to permanently erase history, or **Cancel** to keep it.

**How to tell it worked:** The chart resets to **`Living curve collecting baseline`** and the button changes to **`Efficiency history empty`**.

> **Privacy note on Sign out vs. Remove from Garage:** Signing out from **Settings → Sign out** leaves your local Efficiency history on the phone so you do not lose months of driving logs when re-authenticating. Removing a vehicle via **Manage Garage → Remove from Garage**, tapping **Clear efficiency history**, or clearing app storage in **Phone settings** deletes it permanently.

---

**Next:** [Chapter 7: Vehicle Reports, Location, and Cameras](07-vehicle-reports-location-and-cameras.md)

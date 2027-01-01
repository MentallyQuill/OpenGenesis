# Chapter 5: Charging and Range

This chapter explains how to read battery level, estimated range, and charging status, how to adjust separate **AC** and **DC** charge limits, how to start or stop charging, and how **Trip Boost · 100%** works on eligible electric Genesis vehicles.

> **Vehicle support:** The **Charging** screen appears only on electric vehicles (`EV`) whose enrollment advertises charging support. On gasoline (`ICE`) vehicles, tapping the range and fuel bar on **Home** opens **Fuel & Efficiency** directly (see [Chapter 6: Efficiency](06-efficiency.md)).

---

## Understanding battery level, range, and charging state

![On supported EVs, you can set separate limits for AC and DC charging.](../media/0.8.1/charging.jpg)
*On supported EVs, you can set separate limits for AC and DC charging. Sample data.*

**Starting screen:** **Home**.

1. Tap the large range number, battery percentage, or twin parallel lines near the top of **Home**.
2. The **Charging** screen opens.

### What each area shows

- **Top-left hero readout:**
  - Large **battery percentage** (state of charge, e.g., `78%`) and the **active target** next to it (`→ 80% AC` when using a home/Level 2 plug or unplugged, or `→ 90% DC` when connected to a DC fast charger; shows a checkmark `✓ 80% AC` when the limit is already reached).
  - Status line beneath the percentage:
    - **`Charging · 1h 45m left`** (or **`Charging active · Target 80%`**) while charging.
    - **`Charged to 80% limit · 212 mi`** when plugged in and your battery has reached or passed the active limit.
    - **`Plugged in · Paused · 212 mi`** when plugged in below the target and not charging.
    - **`Unplugged · 212 mi available`** (or **`Draining · Climate active`** / **`Draining · Driving`**) when unplugged.
- **Top-right (`AT AC TARGET` or `AT DC TARGET`):**
  - Estimated range at your active charge limit, projected from your car's current range and battery percentage (`(current range ÷ current %) × target %`).
- **CHARGING & LIMITS gauge:**
  - A two-track mirrored gauge showing **AC LIMIT** on the upper bar and **DC LIMIT** on the lower bar, with 10% snapping ticks from **`50%`** to **`100%`**.
  - When actively charging (and motion is **Smooth**), a bright wave glides left to right along the active bar with a white bead marking your current battery percentage.
- **Estimate cards (`LEVEL 2`, `DC FAST`, `PLUG`):**
  - **LEVEL 2:** Estimated time to finish AC charging (or **`Done`** when battery is at or above your AC limit, or `—` if not reported).
  - **DC FAST:** Estimated time to finish DC fast charging (or **`Done`** when battery is at or above your DC limit).
  - **PLUG:** **`Connected`** or **`Unplugged`**.
- **EFFICIENCY card:**
  - Compact 30-day efficiency average and sparkline. Tap it to open the full **Efficiency** screen ([Chapter 6](06-efficiency.md)).

---

## Viewing and changing AC and DC charge limits

Electric vehicles store **two separate charge targets**:

- **AC LIMIT (upper half):** Used for home wall connectors, Level 1, and Level 2 public AC chargers.
- **DC LIMIT (lower half):** Used for high-speed public DC fast chargers.

Genesis accepts limits from **50% to 100% in 10% steps** (`50%`, `60%`, `70%`, `80%`, `90%`, `100%`). Both limits are saved directly on your vehicle and **persist** until you change them again (either in OpenGenesis, in the official vehicle service app, or in **Settings in the car**).

**Starting screen:** **Charging** (**Home** → tap range/battery bar).

1. To change your **AC LIMIT**, tap or drag horizontally across the **upper half** of the mirrored gauge (the upper diamond marker snaps to `50%`–`100%` in 10% increments, and the lower DC half dims while you drag).
2. To change your **DC LIMIT**, tap or drag horizontally across the **lower half** of the mirrored gauge.
3. Release your finger. A confirmation dialog opens: **`Change AC charge limit?`** (or **`Change DC charge limit?`**), showing the old percentage → new percentage and estimated range at the new limit.
4. Review the change and tap **Accept** (or tap **Cancel** to keep your current limit).
5. Wait while OpenGenesis sends the request and polls your vehicle for confirmation (up to ~46 seconds).

**How to tell it worked:** A notice confirms **`Limits saved · AC X% · DC Y%`**, and the diamond marker and **AT TARGET** readout update.

**If it did not work:**

- **`Limits unconfirmed. Sync live before trying again.`** — The vehicle did not confirm within the polling window. Return to **Home**, tap **Live sync**, and re-open **Charging** to check whether the new target took effect.
- **`Vehicle rejected charge limits.`** or a **Diagnostic card** — Read the explanation; verify the car is not in a restricted charging state and try again after syncing.

---

## Starting and stopping charging

**Prerequisites:** Your EV must be plugged into a powered charger. To **Start Charging**, your battery percentage must also be **below** your active charge limit.

### From the Charging screen

1. Open **Charging** (**Home** → tap the range/battery bar).
2. Check the **PLUG** card says **`Connected`** and the button at the bottom reads **`Start Charging`** (or **`Stop Charging`** if already charging).
   - If the button says **`Plug in to charge`**, the car reports being unplugged.
   - If the button says **`Charge limit reached`**, your battery is already at or above your active AC/DC limit; raise the limit or enable **Trip Boost · 100%** if you need more charge.
3. Tap **Start Charging** (or **Stop Charging**).
4. In the confirmation popup, tap **Confirm**.
5. Wait while the button displays **`Starting…`** (or **`Stopping…`**) with a moving perimeter border until confirmation completes.

### From a pinned Home shortcut

If you added **Charge** to your **Home Controls** row ([Chapter 8](08-garage-and-personalization.md#arranging-home-controls)):

- When plugged in, tapping **Charge** prompts **Start charging** or **Stop charging** → **Confirm**.
- When unplugged, tapping **Charge** opens the **Charging** screen instead of sending a command.

**How to tell it worked:** The status updates to **`Active · AC`** (or **`Active · DC`**), the twin lines animate left to right (when motion is Smooth), and the button changes to **`Stop Charging`**.

**If it did not work:** Check that the charge cable is latched firmly, the charger itself is authorized/powered, and no charge schedule in **Settings in the car** is holding the session paused. If the result says **`unconfirmed`**, run **Live sync** on **Home** before trying again.

---

## Using Trip Boost for a one-time 100% charge

**Trip Boost · 100%** temporarily raises your **AC charge limit** to **100%** for a road trip and schedules OpenGenesis to automatically restore your previous AC limit at **6:00 AM the next morning**.

![Trip Boost sets the AC limit to 100% until 6 AM.](../media/0.8.1/boost.jpg)
*Trip Boost sets the AC limit to 100% until 6 AM. Sample data.*

### What changes temporarily and what stays permanent

- **Temporary (AC limit):** Raised to **100%**. Your previous AC target (capped at **90%** so it restores below 100%, or **80%** if unknown) is saved on your phone for the 6:00 AM automatic restore.
- **Unchanged (DC limit):** Your DC fast-charge limit is **not** changed by Trip Boost.
- **Important nuance:** Because the 6:00 AM restore is a scheduled job on your phone, it **requires a saved login (`Use Biometrics`)**, internet access at 6:00 AM, and the app still being installed and signed in. If you manually drag the AC gauge while Trip Boost is active, check or turn off Trip Boost afterward so the 6:00 AM restore does not overwrite your manual choice.

### Turn on Trip Boost

**Prerequisites:** EV with charging support + saved login (**Use Biometrics** enabled).

**Starting screen:** **Charging** (**Home** → tap range/battery bar).

1. Tap the **Trip Boost · 100%** card (labeled **Boost** on the right).
2. Wait for OpenGenesis to send and confirm the `100%` AC limit with your vehicle.

**How to tell it worked:** The card border highlights, the button changes from **Boost** to **Active**, and the subtitle reads **`AC set to 100% · Reverts to [X]% at 6:00 AM`**.

### Cancel Trip Boost early or restore your target manually

1. Open **Charging**.
2. Tap the **Trip Boost · 100%** card while it shows **Active**.
3. Wait for confirmation that your saved AC limit (for example, `80%`) has been restored.

### Verify restoration — especially before signing out or switching phones

> **Warning:** Signing out, removing the vehicle from Garage, or uninstalling OpenGenesis cancels the 6:00 AM restore job, leaving your car's **AC limit at 100%**. Always turn off **Trip Boost** (or verify your AC limit directly in **Charging** or in **Settings in the car**) before signing out, switching phones, or uninstalling.

If the 6:00 AM automatic restore succeeds, you receive a notification: **`Trip Boost complete — AC charge limit reverted to X%.`** If it could not confirm, you receive **`Trip Boost reset unconfirmed — Check your charge limits in OpenGenesis.`** Open **Charging**, run **Live sync**, and manually set your AC limit back to your daily target (such as `80%`).

---

**Next:** [Chapter 6: Efficiency](06-efficiency.md)

# OpenGenesis 0.8.2 Alpha 2

Build 17 adds powertrain checks and an interactive vehicle preview. It uses the same Android application ID as the stable app. Record settings before testing. Returning to an older version normally requires uninstalling and erases local data.

## Explore a different vehicle

In **My Garage → Manage**, choose a VIN, model, year and paint. Tap **Explore with sample data** before saving. Try a GV80 and tap the range to open fuel efficiency. Try an Electrified GV70 to see charging and efficiency. **Exit preview** returns to the unsaved editor.

The sample banner stays visible while exploring. Changes remain in memory and are discarded on exit. Preview cannot send commands, change live schedules or update widgets. Existing live schedules continue independently. Sample equipment, generation and readings are illustrative and do not certify a particular trim or model year.

## Live vehicles

- Connected Services determines the powertrain and available commands for the selected VIN. A compatible model sets the default capacity estimate unless you saved a custom value. Year selection uses the supported model and paint catalog.
- A conflicting model can be explored as a sample. If Alpha 1 saved a conflicting profile, correct it in Manage or clear the model, year and paint to resume live use. An inactive VIN without a cached powertrain is checked when opened.
- The dashboard and widgets distinguish fuel from EV battery readings. Widgets with a detected conflict direct you to review the garage.

## Device checks requested

Verify upgrades from Alpha 1, switching between real VINs, widget layout, and that exiting preview restores your live settings. No live vehicle commands are needed to check these changes. Omit VINs, locations and account information from reports.

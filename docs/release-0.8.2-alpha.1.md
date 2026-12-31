# OpenGenesis 0.8.2-alpha.1

Build 16 is an opt-in Android preview for testing vehicle appearance. It replaces the stable installation. Record settings before updating. Returning to 0.8.1 normally requires uninstalling and erases local data. Wait for a newer stable build to avoid uninstalling.

## Manual garage setup

Open a vehicle after signing in. If its appearance is incomplete, choose a VIN ending, model and variant, year, and paint. Review the preview and save. A nickname is optional. Skip for now keeps the vehicle accessible through My Garage → Manage. A custom photo takes precedence over the rendered preview on the dashboard.

Existing complete profiles are retained. Older versions sometimes saved suggested years and colors alongside manual selections. Review these in Manage. Appearance is stored locally for each account and vehicle.

## Testing requested

Physical device upgrades, retained settings and live vehicle behavior have not been verified for this preview. Please omit VINs, account details and location from reports.

- Start with two enrolled vehicles. Set up the inactive one and verify the active vehicle stays selected. Confirm distinct names and widget artwork after relaunch.
- Skip the active vehicle, reopen the app, and finish through Manage. Verify a neutral placeholder before saving.
- Change model and year, then back out. Verify the previous profile survives. Repeat and save, checking the dashboard, custom photo override, and pinned widget.
- Upgrade a signed 0.8.1 test installation with a matching signed candidate. Check existing nicknames, images, schedules, widget bindings, and vehicle capabilities without sending commands.
- Check long model names, swatch accessibility, and scrolling with large text on folded and unfolded screens.

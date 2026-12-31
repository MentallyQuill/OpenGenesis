# Privacy and permissions

The offline demo uses in-memory sample sessions and has no internet permission. The connected preview runs the community integration on your phone. Account authentication, vehicle status and commands travel to the connected service. OpenGenesis does not require a project-hosted login server.

## What stays on the phone

The owner app can keep garage details, cached observations, preferences, widget bindings and schedules. Saved credentials use Android Keystore protection. The key permits unattended access so enabled automation can run while locked. Locking the app ends foreground access but leaves saved accounts available to scheduled work. Android backup and cleartext traffic are disabled in the owner manifest.

| Access | Why it matters |
| --- | --- |
| Internet | Sign-in, vehicle reports and commands require connectivity. |
| Device authentication | Protects saved sessions and sensitive actions. Each unlock and widget command needs a fresh strong biometric. |
| Notifications | Shows reminders and climate controls. Interactive actions require an unlocked phone. |
| Location | Compares phone and vehicle positions. Opening Maps sends exact coordinates outside OpenGenesis. |
| Bluetooth connection | Supports the Walk-Away feature. |
| Boot completed | Lets the app restore scheduled work after a restart. |

Review permissions in Android Settings under Apps → OpenGenesis. Widget information can be visible to someone looking at your home screen. Other apps have their own privacy policies and screen-capture behavior.

## Surround View and diagnostics

Surround View can request a new camera image or retrieve a previous capture from the connected service. A cached image can show an earlier location. Keep people, license plates and surroundings out of public reports. When reporting a failure, share the model year and result instead of a camera image, VIN, map pin or raw telemetry.

## Efficiency and updates

Each vehicle has its own local efficiency history of up to 400 readings. Readings can include time, odometer, energy level, estimated range, charging, plug and climate status. Clearing history removes the readings and your edits while keeping the capacity setting. Removing a vehicle clears its efficiency data and capacity. Signing out clears them for all registered vehicles.

By default, OpenGenesis checks GitHub for the latest public release each afternoon. Turn off **Automatic update checks** in Settings to contact GitHub for updates only when you check manually. Turning off **Update notifications** alone keeps the in-app indicator and automatic checks. The request includes the installed app version. It does not send your vehicle readings or Genesis credentials. Downloads open in your browser.

## Removing access

Signing out or removing a vehicle tells running background jobs for that vehicle to stop. A command already sent to Genesis can still take effect. Check the vehicle before repeating a command.

Verify charge targets and pending commands. Sign out to clear saved logins, garage and scheduling data. Remove widgets and clear app storage to discard remaining local preferences. This does not delete records held by Genesis or Maps. Manage those accounts separately.

Never share real account screens, VINs, coordinates, tokens, PINs or service responses in issues or AI chats. [Report security problems privately](../SECURITY.md).

# Test OpenGenesis with your vehicle

You can help us document which features work on each model year. No coding or computer build is needed. **A successful test, a failed sign-in, or just a few completed steps are all useful.**

## Get ready

Use an Android 8 or newer [compatible phone](compatibility.md#android-requirements) and an active US Genesis Connected Services account with your vehicle enrolled and remote services enabled. Other regions are currently unsupported.

1. Download the Android APK from [OpenGenesis Releases](https://github.com/MentallyQuill/OpenGenesis/releases). Follow the [installation guide](install.md) to verify and install it. Stop if verification fails.
2. Note the release version and your Android version (usually under **Settings → About phone → Android version**).
3. Park before testing. Only check a vehicle you are authorized to access. This walkthrough reads status. Leave lock, unlock, climate, charging commands and schedules alone.

## Try these checks

For each row, note **Pass**, **Fail**, **Missing**, **Skipped**, or **N/A** (doesn't apply). If you get stuck, report where you stopped. Skip anything you can't verify.

| Check | What to do | What to look for |
| --- | --- | --- |
| Sign-in | Open the app and [sign in](user-manual/02-first-sign-in.md) with your Genesis account in the app only. | You reach vehicle selection or Home. If sign-in fails, stop here. |
| Garage | Select your vehicle if prompted. Tap the vehicle name on Home to check My Garage. | Your enrolled vehicle appears and the correct one is active. Stop if the vehicle is wrong. |
| Refresh | Read the age and source under the vehicle name. Tap the circular **Live sync** arrows once and wait for a result. | Note the before and after labels, such as “14m · Cached” to “Now · Live”. If it stays cached or times out, record that and avoid repeated requests. |
| Home | Compare the lock and climate readings with the parked vehicle. | The readings match what you can confirm. Mark old or unknown readings separately. |
| Vehicle Status | Tap the car image and check door, window and tire readings where available. | Note missing or implausible fields. A dash means you don't have a reading to confirm. |
| Energy | Tap the range bar. Compare the displayed level and units with the dashboard. | EVs should show Charging and battery information. Gas vehicles should show Fuel & Efficiency. Note any mismatch. |
| Controls | Look at the Home buttons without pressing them. | List visible controls and any you expected but couldn't find. A visible button alone doesn't verify the command. |

## Share the result

[Open a vehicle test report on GitHub](https://github.com/MentallyQuill/OpenGenesis/issues/new?template=vehicle-test.md). Sign in to GitHub, fill in one report per vehicle and submit it. Use a title like **2024 GV60 US EV - live refresh stayed cached**. If everything passed, say so. For a problem, include the shortest steps that show it.

> **Reports are public.** Use text only. Omit names, email addresses, credentials, PINs, tokens, VINs, plates, vehicle nicknames, locations, screenshots, logs and raw responses. Describe errors in your own words. For a security or privacy concern, stop testing and [report privately](../SECURITY.md#reporting-a-concern).

Example with fictional results:

> 2024 GV60 US EV, Android 15, OpenGenesis 0.8.1. Sign-in and Garage passed. On Home I tapped Live sync once. I expected a new report, but after about a minute it still said Cached. I skipped the remaining checks. No commands sent.

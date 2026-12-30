# Security

## Reporting a concern

Use [GitHub private vulnerability reporting](https://github.com/MentallyQuill/OpenGenesis/security/advisories/new). Include the version, Android version, affected feature and synthetic reproduction steps privately. Never submit passwords, PINs, tokens, VINs, locations, real account responses or signing material. Do not test on a vehicle.

## Owner protection

Saved sign-in requires a secure device lock on Android 11 or newer. With a saved login, opening the app requires a strong biometric or the device credential. Older devices use manual login and cannot use unlock or location. Leaving the activity closes the foreground session. **Lock app** keeps saved logins. **Sign out** asks for confirmation, removes all saved logins, clears local garage and scheduling data, and cancels future work. It cannot recall a command already submitted. End Trip Boost and verify charge limits before signing out.

- Android Keystore protects saved credentials. Configured automation can run while the phone is locked, so the encryption key permits unattended access. Notification controls require an unlocked device. Each widget command and door unlock additionally requires a fresh strong biometric on Android 11 or newer. Device PIN, pattern and password cannot approve these commands. If biometric authentication is unavailable, the command stays blocked.
- When upgrading from a preview that paused background commands, sign in with device authentication to migrate saved credentials. Previously paused schedules and guards remain disabled until you enable them individually.
- Every door unlock and location request requires fresh authentication. The first location tap reveals the compass for up to one minute. A second authenticated tap shares the coordinates with your maps app. Screen capture protection does not extend to other apps.

### Device checks before distribution

Use a dedicated test device and a simulated vehicle service. Never use live credentials or execute real commands for these tests. Check biometric success, cancellation, lockout and a removed screen lock. Verify that a device PIN can sign in but cannot approve a widget command or door unlock. Tap twice and confirm that the second command needs its own approval. Background the app during sign-in and during a command prompt, then verify that a late callback cannot restore the session. Check Recents and screenshots, widget rebinding, locked notification actions, reboot scheduling and sign-out across multiple vehicles. Verify that only enabled schedules run while locked and that interactive commands are rejected until the device is unlocked.

## Building and reviewing updates

Use JDK 17, SDK 35, Python 3.14 with pip on PATH and the checked-in Gradle wrapper. For the private owner build, clone the adapter as shown in [.github/workflows/android.yml](.github/workflows/android.yml) and check out the exact commit there. Run the following from the repository root.

~~~sh
./gradlew -Powner :owner:verifyAdapter :owner:assembleDebug :owner:lintDebug :owner:testDebugUnitTest :core:test :app:assembleDebug :app:lintDebug
python tools/check_owner_manifest.py
python -m pip install --require-hashes --only-binary=:all: -r tools/community/requirements.txt
python -B -m unittest discover -s tools/community
~~~

Use an isolated virtual environment for the Python tests. The demo must have no INTERNET permission. The owner build downloads hash-checked wheels for both Android ABIs and installs only from the local wheel directory. Gradle offline mode alone does not prevent pip downloads.

Review Dependabot changes weekly. Independently check new wheel hashes against PyPI and Gradle artifact hashes against the publisher before accepting lock changes. Review changes to the adapter's login, network and command code before updating its commit in CI and owner/build.gradle and the SHA-256 list in tools/community/adapter.sha256. Keep LF line endings in the adapter. Never regenerate checksums merely to silence a failure.

## Signing and verifying an owner release

Keep owner APKs private. Use a dedicated Android release keystore outside the checkout. Back up the key and credentials separately in controlled storage. Supply these variables through a local secret manager in a trusted release environment only.

- `OPEN_GENESIS_STORE_FILE` is the absolute keystore path.
- `OPEN_GENESIS_STORE_PASSWORD` unlocks the keystore.
- `OPEN_GENESIS_KEY_ALIAS` selects the release key.
- `OPEN_GENESIS_KEY_PASSWORD` unlocks that key.

Run `./gradlew --no-daemon -Powner :owner:assembleRelease`. Never expose these variables to pull request jobs. Use SDK Build Tools to verify the artifact before installation.

~~~sh
apksigner verify --verbose --print-certs owner/build/outputs/apk/release/owner-release.apk
sha256sum owner/build/outputs/apk/release/owner-release.apk
~~~

Compare the signer SHA-256 fingerprint with the trusted release certificate obtained separately. Compare the file hash with the release record. Reject unexpected signers, failed verification and mismatched hashes. Retain the same signing key and increase versionCode for subsequent updates.

Android cannot install the release over a debug-signed build with a different certificate. Before switching, finish or cancel pending vehicle actions, check charge limits directly, record presets and schedules without secrets, and confirm you can sign in again. Sign out, uninstall the debug build (this erases local data), then install the verified release. Recreate schedules and widgets explicitly. Never copy the encrypted preferences or debug signing key into the release.

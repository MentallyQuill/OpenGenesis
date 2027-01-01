# Installing OpenGenesis

For the connected APK, check [vehicle support](compatibility.md) and use a 64-bit ARM or x86_64 device running Android 8 or later. GitHub source archives are not installers.

## Check the file

Use only the [project Releases page](https://github.com/MentallyQuill/OpenGenesis/releases). Read the compatibility and migration notes. Download the APK and compare its complete SHA-256 with the release record.

| Computer | Command from the download folder |
| --- | --- |
| Windows PowerShell | `Get-FileHash -Algorithm SHA256 .\OpenGenesis.apk` |
| macOS | `shasum -a 256 OpenGenesis.apk` |
| Linux | `sha256sum OpenGenesis.apk` |

Substitute your filename, for example `OpenGenesis-0.9.0.apk`. A local build can have a different hash and signing key. For published builds also [verify the signing certificate](../SECURITY.md#signing-and-verifying-an-owner-release) against an independently trusted fingerprint. Stop if verification fails or the signer changes unexpectedly.

## On your phone

1. Transfer your verified file by USB to Downloads. Open it with Files.
2. If prompted, allow this file manager to install unknown apps for this installation. Keep Android security scanning enabled. Respect device management restrictions.
3. Tap **Install**, then **Open**. Turn the file manager’s installation permission back off.
4. In the demo select **Normal**, simulate sign-in and approve the sample garage. In the connected app follow the [first sign-in guide](guide.md).

## Updating or removing

Version 0.8.0 introduces the permanent signing key. Earlier development builds signed with a debug key cannot update in place. The demo and owner app have separate IDs. To update the same app in place, use a compatible version signed with the same key. A self-built APK usually uses a different key from a published one.

Before changing keys or uninstalling, confirm the car’s state, end Trip Boost, verify charge targets, disable schedules and record any presets you need. Check you can sign in again. Sign out before removing the old build. Uninstalling erases local data. Recreate widgets and schedules after migration. Uninstalling cannot undo a command already sent.

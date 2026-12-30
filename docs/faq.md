# FAQ and troubleshooting

### Where is the download?

Check [Releases](https://github.com/MentallyQuill/OpenGenesis/releases) for the connected APK or [build the offline demo](build.md).

### Why does my screen differ from the gallery?

V097 is the design prototype. The [Android owner preview](owner-trial.md) checks enrollment and vehicle capabilities. The tested 2025 Electrified GV70 accepts cabin climate commands but rejects remote seat heating. Changing the silhouette or paint does not change those capabilities.

### Why do I only see Silver and Black?

You installed the offline demo. These are simulated vehicles. No real account is needed and signing in cannot connect it to a car. The connected module requires the separate [owner build](build.md#connected-owner-build).

### Android says “App not installed”

Check free space, Android version and the owner build’s 64-bit architecture requirements. If an older copy exists, check its signing certificate and version code. Read the [migration steps](install.md#updating-or-removing) before removing anything.

### Why does sign-in or a PIN fail?

Stop repeated attempts. Check account access and enrollment through the official service. If that works, record only the app version and affected step. A community adapter can stop working when the service changes.

### Why is a button missing or disabled?

Check the selected car, service eligibility, report age and [device requirements](compatibility.md). The tested Gen 2 EV cannot request heated seats. For unlock and widget commands, check strong biometric enrollment. Never force-enable a hidden control.

### Why does the car still show an old status?

A refresh can return cached information. Read the observation time. If a command is pending or the outcome is unknown, check the vehicle independently before sending another request.

### A timer or reminder did not fire

Check the selected days, local time zone, saved sign-in, connectivity, notification access and background restrictions. Check whether the feature was paused during migration. Review each schedule before re-enabling it.

### My build failed

| Symptom | First check |
| --- | --- |
| SDK location missing | Open the root in Android Studio and confirm the SDK location and installed platforms. |
| Wrong Java version | Compare the JVM in the wrapper version output with Android Studio’s Gradle JDK. Use 17. |
| Project owner missing | Include the `-Powner` flag. |
| Adapter mismatch | Check the pinned commit, local edits and LF line endings in the adapter checkout. |
| Python or pip missing | Verify that the command named python resolves to 3.14 in the build terminal. |
| Dependency verification failed | Stop and investigate the source and hash. Keep verification enabled. |

Still stuck? [Open an issue](https://github.com/MentallyQuill/OpenGenesis/issues/new/choose) using synthetic steps. Use [private reporting](../SECURITY.md) for vulnerabilities.

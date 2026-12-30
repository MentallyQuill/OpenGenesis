"""Check the merged owner manifest, including components added by dependencies."""
import sys
from pathlib import Path
from xml.etree import ElementTree

android = "{http://schemas.android.com/apk/res/android}"
variant = sys.argv[1] if len(sys.argv) > 1 else "debug"
manifest, = Path("owner/build/intermediates/packaged_manifests", variant).rglob("AndroidManifest.xml")
app = ElementTree.parse(manifest).getroot().find("application")
for flag in ("allowBackup", "usesCleartextTraffic", "fullBackupContent"):
    if app.get(android + flag) != "false":
        sys.exit(f"{flag} must be explicitly disabled")
if app.get(android + "debuggable", "false") != "false":
    sys.exit("Owner APK must not be debuggable")
public = set()
for component in app:
    if component.tag not in {"activity", "activity-alias", "receiver", "provider", "service"}:
        continue
    name = component.get(android + "name")
    exported = component.get(android + "exported")
    if exported == "false":
        continue
    if (component.tag == "receiver" and name == "androidx.profileinstaller.ProfileInstallReceiver"
            and component.get(android + "permission") == "android.permission.DUMP"):
        continue
    if exported != "true":
        sys.exit(f"Missing explicit export policy for {name}")
    public.add((component.tag, name))
if public != {("activity", "org.opengenesis.owner." + name) for name in ("MainActivity", "WidgetSetup")}:
    sys.exit(f"Unexpected public components: {public}")
print(f"Owner {variant} manifest checks passed")

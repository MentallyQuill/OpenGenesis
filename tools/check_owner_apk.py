"""Check the packaged owner APK against Gradle output and the repository notices."""
import io
import hashlib
from email.parser import BytesParser
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def check_python_notices(package):
    pins = {}
    for line in Path("tools/community/requirements.txt").read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        name, version = line.split()[0].split("==")
        pins[name] = (version, set(re.findall(r"--hash=sha256:([0-9a-f]{64})", line)))
    wheels = Path("owner/build/verified-wheels")
    checked = set()
    with ZipFile(io.BytesIO(package.read("assets/chaquopy/requirements-common.imy"))) as common:
        installed = {}
        for entry in common.namelist():
            if entry.endswith(".dist-info/METADATA"):
                meta = BytesParser().parsebytes(common.read(entry), headersonly=True)
                installed[meta["Name"].lower()] = meta["Version"]
        require(installed == {k: v for k, (v, _) in pins.items()}, "Python package inventory differs from pins")
        for wheel in wheels.glob("*.whl"):
            name = wheel.name.split("-")[0].lower()
            require(name in pins and hashlib.sha256(wheel.read_bytes()).hexdigest() in pins[name][1],
                    f"Unpinned wheel: {wheel.name}")
            with ZipFile(wheel) as archive:
                files = [n for n in archive.namelist() if re.search(
                    r"(?:^|/)(?:LICENSE|COPYING|NOTICE)(?:\.[^/]*)?$", n, re.I)]
                require(files, f"No license file found in {wheel.name}")
                if name == "certifi":
                    files.append("certifi/cacert.pem")
                for entry in files:
                    require(common.read(entry) == archive.read(entry), f"Bundled file differs: {entry}")
                checked.add(name)
        require(checked == set(pins), f"Missing verified wheels: {sorted(set(pins) - checked)}")


def check(apk):
    metadata = json.loads(apk.with_name("output-metadata.json").read_text(encoding="utf-8"))
    element, = metadata["elements"]
    aapt = Path(os.environ["ANDROID_HOME"], "build-tools", "35.0.0",
                "aapt.exe" if os.name == "nt" else "aapt")
    info = subprocess.check_output([aapt, "dump", "badging", apk], encoding="utf-8")
    identity = (f"package: name='org.opengenesis.owner' versionCode='{element['versionCode']}' "
                f"versionName='{element['versionName']}'")
    require(info.startswith(identity), "Wrong package or version in APK")
    require("sdkVersion:'26'" in info.splitlines(), "Unexpected minimum Android SDK")
    require("application-debuggable" not in info.splitlines(), "Debuggable owner APK")
    permissions = set(re.findall(r"^uses-permission[^:]*: name='([^']+)'", info, re.M))
    expected = {"android.permission." + name for name in (
        "INTERNET", "ACCESS_NETWORK_STATE", "USE_BIOMETRIC", "POST_NOTIFICATIONS",
        "RECEIVE_BOOT_COMPLETED", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION",
        "BLUETOOTH_CONNECT",
    )}
    expected.add("org.opengenesis.owner.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
    require(permissions == expected, f"Review permission changes: {sorted(permissions ^ expected)}")

    with ZipFile(apk) as package:
        names = set(package.namelist())
        abis = {name.split("/")[1] for name in names if name.startswith("lib/") and name.endswith(".so")}
        require(abis == {"arm64-v8a", "x86_64"}, f"Unexpected ABI set: {abis}")
        for abi in abis:
            for name in (f"lib/{abi}/libpython3.14.so", f"lib/{abi}/libchaquopy_java.so",
                         f"assets/chaquopy/requirements-{abi}.imy", f"assets/chaquopy/stdlib-{abi}.imy"):
                require(name in names and package.getinfo(name).file_size, f"Missing runtime: {name}")
        with ZipFile(io.BytesIO(package.read("assets/chaquopy/app.imy"))) as app:
            for module in ("owner_api", "kia_hyundai_api/us_genesis"):
                require(any(module + ext in app.namelist() for ext in (".py", ".pyc")),
                        f"Missing Python module: {module}")
        notices = Path("owner/src/main/assets/licenses")
        check_python_notices(package)
        upstream = Path(".tools/ha-usa/LICENSE").read_text(encoding="utf-8").strip()
        for entry in ("assets/community-license.txt", "assets/licenses/ha-usa.txt"):
            require(package.read(entry).decode("utf-8").strip().splitlines() == upstream.splitlines(),
                    f"Adapter license differs from source: {entry}")
        for name in ("OpenGenesis", "ha-usa", "Android-notices", "Apache-2.0", "Chaquopy", "Python"):
            source = Path("LICENSE") if name == "OpenGenesis" else notices / f"{name}.txt"
            bundled = package.read(f"assets/licenses/{name}.txt").decode("utf-8")
            require(bundled.strip() and bundled.splitlines() == source.read_text(encoding="utf-8").splitlines(),
                    f"Incorrect notice: {name}")
    print(f"{apk.name} passed package, version, SDK, permission, ABI, runtime and notice checks")


if __name__ == "__main__":
    check(Path(sys.argv[1]) if len(sys.argv) > 1 else Path("owner/build/outputs/apk/debug/owner-debug.apk"))

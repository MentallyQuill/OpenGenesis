"""Safe, single-shot US Genesis Surround View Monitor (SVM) API probe.

Default mode is READ-ONLY (GET /ac/v2/svm/getSVMDetails): zero vehicle wake,
zero camera trigger, zero automatic retries. Pass --capture --ack-safety to
trigger ONE remote camera capture (POST /ac/v2/svm/findMyCarSVM) and poll
getSVMDetails until a newer timestamp arrives.

Never prints passwords, PINs, tokens, VINs, email addresses, GPS coordinates,
or raw base64 image payloads.
"""
from __future__ import annotations

import argparse
import asyncio
import base64
import getpass
import json
import os
import re
import ssl
import sys
import time
from pathlib import Path
from typing import Any

import aiohttp
import certifi

ROOT = Path(__file__).resolve().parents[2]
HA_USA_PATH = ROOT / ".tools/ha-usa/custom_components/ha_kia_hyundai"
if str(HA_USA_PATH) not in sys.path:
    sys.path.insert(0, str(HA_USA_PATH))

from kia_hyundai_api.us_genesis import UsGenesis  # noqa: E402

HOST = "https://api.telematics.hyundaiusa.com"
SVM_DETAILS_URL = HOST + "/ac/v2/svm/getSVMDetails"
SVM_CAPTURE_URL = HOST + "/ac/v2/svm/findMyCarSVM"

REDACT_KEYS = {
    "svmImage", "coord", "lat", "lon", "alt", "head",
    "vin", "regid", "username", "email", "accessToken", "access_token",
    "refresh_token", "blueLinkServicePin", "pin", "phone", "address",
}
SVM_CAPABILITY_PATTERN = re.compile(r"(svm|surround|cam|360|photo|img|view|find)", re.IGNORECASE)


class ProbeHalt(Exception):
    """Raised on auth/PIN/rate-limit/safety refusal so no further calls are sent."""


def redact_payload(value: Any) -> Any:
    if isinstance(value, dict):
        out = {}
        for k, v in value.items():
            if k in REDACT_KEYS:
                if k == "svmImage" and isinstance(v, str):
                    out[k] = f"<redacted base64 len={len(v)}>"
                else:
                    out[k] = "<redacted>"
            else:
                out[k] = redact_payload(v)
        return out
    if isinstance(value, list):
        return [redact_payload(item) for item in value]
    return value


def extract_enrollment_svm_hints(vehicle_details: dict[str, Any]) -> dict[str, Any]:
    hints: dict[str, Any] = {}
    for k, v in vehicle_details.items():
        if SVM_CAPABILITY_PATTERN.search(str(k)):
            hints[k] = redact_payload(v)
    return hints


def parse_svm_payload(payload: dict[str, Any]) -> dict[str, Any]:
    """Parse getSVMDetails JSON into decoded bytes + safe redacted summary."""
    details_list = payload.get("svmDetails")
    first = details_list[0] if isinstance(details_list, list) and details_list else {}
    detail = first.get("svmDetail") if isinstance(first, dict) else {}
    if not isinstance(detail, dict):
        detail = {}

    image_b64 = detail.get("svmImage") or ""
    image_bytes = b""
    if isinstance(image_b64, str) and image_b64:
        try:
            image_bytes = base64.b64decode(image_b64, validate=False)
        except (ValueError, TypeError):
            image_bytes = b""

    gps = detail.get("gpsDetail") if isinstance(detail.get("gpsDetail"), dict) else {}
    captured_raw = gps.get("time")

    raw_sizes = detail.get("imageSize")
    image_sizes = None
    segments = None
    if isinstance(raw_sizes, list) and len(raw_sizes) >= 2:
        try:
            ints = [int(x) for x in raw_sizes]
            image_sizes = ints
            if len(ints) >= 5 and ints[1] > 0 and ints[2] > 0 and ints[4] > 0:
                cam_w, h, top_w = ints[2], ints[1], ints[4]
                segments = {
                    "front": [0, 0, cam_w, h],
                    "rear": [cam_w, 0, cam_w * 2, h],
                    "left": [cam_w * 2, 0, cam_w * 3, h],
                    "right": [cam_w * 3, 0, cam_w * 4, h],
                    "top": [cam_w * 4, 0, cam_w * 4 + top_w, h],
                }
        except (TypeError, ValueError):
            image_sizes = None

    raw_fov = detail.get("validAngleofView")
    camera_fovs = None
    if isinstance(raw_fov, list) and len(raw_fov) >= 28:
        try:
            floats = [float(x) for x in raw_fov]
            camera_fovs = {
                name: {"h_fov": floats[idx * 7 + 1], "v_fov": floats[idx * 7 + 2]}
                for idx, name in enumerate(("front", "rear", "left", "right"))
            }
        except (TypeError, ValueError):
            camera_fovs = None

    return {
        "captured_at_raw": str(captured_raw) if captured_raw is not None else None,
        "image_bytes": image_bytes,
        "is_jpeg": image_bytes[:2] == b"\xff\xd8",
        "image_byte_len": len(image_bytes),
        "image_sizes": image_sizes,
        "segments": segments,
        "camera_fovs": camera_fovs,
        "door_open": detail.get("doorOpen"),
        "trunk_open": detail.get("trunkOpen"),
        "redacted_payload": redact_payload(payload),
    }


def _check_fatal_status(status: int, body_text: str) -> None:
    if status == 429:
        raise ProbeHalt("HTTP 429 rate limited by Genesis. Stopped immediately.")
    if status in (401, 403):
        raise ProbeHalt(f"HTTP {status} access/PIN refused by Genesis. Stopped immediately (no retry).")
    if status == 502:
        try:
            parsed = json.loads(body_text) if body_text.strip().startswith("{") else {}
        except Exception:
            parsed = {}
        if isinstance(parsed, dict) and parsed.get("errorSubCode") == "HT_533":
            raise ProbeHalt("HTTP 502 (HT_533): A previous SVM capture request is still pending.")
    if "PIN" in body_text.upper() and ("LOCK" in body_text.upper() or "INVALID" in body_text.upper()):
        raise ProbeHalt("PIN rejection detected. Stopped immediately (no retry).")


class VerifiedClient(UsGenesis):
    async def get_ssl_context(self):
        if self._ssl_context is None:
            self._ssl_context = ssl.create_default_context(cafile=certifi.where())
        return self._ssl_context


def create_http_session(timeout: int = 30) -> aiohttp.ClientSession:
    return aiohttp.ClientSession(
        timeout=aiohttp.ClientTimeout(total=timeout),
        cookie_jar=aiohttp.DummyCookieJar(),
        connector=aiohttp.TCPConnector(force_close=True),
        trust_env=False,
    )


async def fetch_svm_details(http: aiohttp.ClientSession, client: VerifiedClient, vehicle: dict[str, Any]) -> tuple[int, dict[str, Any]]:
    ssl_ctx = await client.get_ssl_context()
    headers = client._get_vehicle_headers(vehicle)
    headers["accept-encoding"] = "gzip, deflate"
    async with http.get(SVM_DETAILS_URL, headers=headers, allow_redirects=False, ssl=ssl_ctx) as resp:
        text = await resp.text()
        _check_fatal_status(resp.status, text)
        parsed = json.loads(text) if text.strip().startswith("{") else {"raw_non_json": text[:180]}
        return resp.status, parsed


async def trigger_svm_capture(http: aiohttp.ClientSession, client: VerifiedClient, vehicle: dict[str, Any]) -> tuple[int, dict[str, Any]]:
    ssl_ctx = await client.get_ssl_context()
    headers = client._get_vehicle_headers(vehicle)
    headers["accept-encoding"] = "gzip, deflate"
    body = {
        "vin": vehicle["vin"],
        "username": client.username,
        "gen": str(vehicle["generation"]),
        "blueLinkServicePin": client.pin,
    }
    async with http.post(SVM_CAPTURE_URL, headers=headers, json=body, allow_redirects=False, ssl=ssl_ctx) as resp:
        text = await resp.text()
        _check_fatal_status(resp.status, text)
        parsed = json.loads(text) if text.strip().startswith("{") else {"raw_non_json": text[:180]}
        return resp.status, parsed


async def run_probe(
    email: str,
    password: str,
    pin: str,
    *,
    vin_last4: str | None = None,
    capture: bool = False,
    save_dir: Path | None = None,
    initial_wait: int = 15,
    poll_interval: int = 15,
    poll_timeout: int = 120,
) -> dict[str, Any]:
    async with create_http_session(timeout=35) as http:
        client = VerifiedClient(email, password, pin, client_session=http)
        try:
            await client.login()
        finally:
            client.password = None

        await client.get_vehicles()
        raw_enroll = client._enrollment_details_cache or {}
        client._enrollment_details_cache = None
        client.refresh_token = None

        enrolled = raw_enroll.get("enrolledVehicleDetails") or []
        details_list = [
            row["vehicleDetails"]
            for row in enrolled
            if isinstance(row, dict) and isinstance(row.get("vehicleDetails"), dict)
            and row["vehicleDetails"].get("enrollmentStatus") != "CANCELLED"
        ]
        if not details_list:
            raise ProbeHalt("No active vehicles returned from enrollment.")

        chosen_detail = None
        if vin_last4:
            matches = [d for d in details_list if str(d.get("vin", "")).endswith(vin_last4)]
            if len(matches) != 1:
                raise ProbeHalt(f"Expected 1 vehicle ending in {vin_last4}, found {len(matches)}.")
            chosen_detail = matches[0]
        elif len(details_list) == 1:
            chosen_detail = details_list[0]
        else:
            options = [f"{d.get('modelCode', 'Genesis')} (••••{str(d.get('vin', ''))[-4:]})" for d in details_list]
            raise ProbeHalt(f"Multiple vehicles enrolled; pass --vin-last4. Found: {', '.join(options)}")

        vehicle = {
            "regid": chosen_detail["regid"],
            "vin": chosen_detail["vin"],
            "generation": str(chosen_detail.get("vehicleGeneration", "2")),
            "modelCode": chosen_detail.get("modelCode", ""),
        }

        summary: dict[str, Any] = {
            "model_code": vehicle["modelCode"],
            "generation": vehicle["generation"],
            "enrollment_svm_hints": extract_enrollment_svm_hints(chosen_detail),
        }

        # Step 1: Read-only baseline GET /ac/v2/svm/getSVMDetails
        status_code, raw_svm = await fetch_svm_details(http, client, vehicle)
        baseline = parse_svm_payload(raw_svm)
        summary["baseline_http"] = status_code
        summary["baseline"] = {k: v for k, v in baseline.items() if k != "image_bytes"}

        final_bytes = baseline["image_bytes"]

        # Step 2: Optional explicit single-shot capture
        if capture:
            t0 = time.monotonic()
            cap_status, cap_body = await trigger_svm_capture(http, client, vehicle)
            summary["capture_http"] = cap_status
            summary["capture_response"] = redact_payload(cap_body)

            if cap_status != 200:
                summary["capture_result"] = f"rejected_http_{cap_status}"
            else:
                await asyncio.sleep(initial_wait)
                elapsed = initial_wait
                fresh_result = None
                polls = 0
                while elapsed <= poll_timeout:
                    polls += 1
                    p_status, p_raw = await fetch_svm_details(http, client, vehicle)
                    parsed = parse_svm_payload(p_raw)
                    if (
                        p_status == 200
                        and parsed["image_byte_len"] > 0
                        and parsed["captured_at_raw"] is not None
                        and parsed["captured_at_raw"] != baseline["captured_at_raw"]
                    ):
                        fresh_result = parsed
                        final_bytes = parsed["image_bytes"]
                        break
                    if elapsed + poll_interval > poll_timeout:
                        break
                    await asyncio.sleep(poll_interval)
                    elapsed += poll_interval

                summary["capture_elapsed_sec"] = round(time.monotonic() - t0, 1)
                summary["capture_polls"] = polls
                if fresh_result is not None:
                    summary["capture_result"] = "fresh_image_received"
                    summary["fresh"] = {k: v for k, v in fresh_result.items() if k != "image_bytes"}
                else:
                    summary["capture_result"] = "timeout_no_new_timestamp"

        if save_dir is not None and final_bytes:
            save_dir.mkdir(parents=True, exist_ok=True)
            out_file = save_dir / "svm_composite.jpg"
            out_file.write_bytes(final_bytes)
            summary["saved_composite"] = str(out_file)

        return summary


def main() -> int:
    parser = argparse.ArgumentParser(description="Safe US Genesis SVM API probe (read-only by default).")
    parser.add_argument("--email", default=os.environ.get("GENESIS_EMAIL", ""), help="Genesis email (or prompt)")
    parser.add_argument("--vin-last4", default=None, help="Last 4 characters of VIN when multiple vehicles exist")
    parser.add_argument("--capture", action="store_true", help="Trigger ONE fresh camera capture (POST findMyCarSVM)")
    parser.add_argument("--ack-safety", action="store_true", help="Required with --capture to confirm vehicle is parked safely")
    parser.add_argument("--save-dir", type=Path, default=None, help="Optional local folder outside git to save composite JPEG")
    args = parser.parse_args()

    if args.capture and not args.ack_safety:
        print("Refusing --capture without --ack-safety confirmation.", file=sys.stderr)
        return 2

    email = args.email.strip() or input("Genesis email: ").strip()
    password = os.environ.get("GENESIS_PASSWORD") or getpass.getpass("Genesis password: ")
    pin = os.environ.get("GENESIS_PIN") or getpass.getpass("Genesis 4-digit PIN: ")

    try:
        result = asyncio.run(
            run_probe(
                email,
                password,
                pin,
                vin_last4=args.vin_last4,
                capture=args.capture,
                save_dir=args.save_dir,
            )
        )
    except ProbeHalt as err:
        print(f"HALTED: {err}", file=sys.stderr)
        return 1
    except Exception as err:
        print(f"ERROR: {type(err).__name__}: {err}", file=sys.stderr)
        return 1

    print(json.dumps(result, indent=2, default=str))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

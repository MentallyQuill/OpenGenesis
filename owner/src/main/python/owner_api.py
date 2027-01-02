"""On-device US owner adapter. Called serially on the Android worker."""
import asyncio
from datetime import datetime, timezone
import json
import logging
import re
import ssl
import threading
import time

import aiohttp
import certifi

logging.disable(logging.CRITICAL)
from kia_hyundai_api.us_genesis import UsGenesis
from kia_hyundai_api.errors import AuthError, PINLockedError

HOST = "https://api.telematics.hyundaiusa.com"
STATUS = HOST + "/ac/v2/rcs/rvs/vehicleStatus"
PROGRESS = HOST + "/ac/v2/rmt/getRunningStatus"
LOCATE = HOST + "/ac/v2/rcs/rfc/findMyCar"
SVM_DETAILS_URL = HOST + "/ac/v2/svm/getSVMDetails"
SVM_CAPTURE_URL = HOST + "/ac/v2/svm/findMyCarSVM"

EV_START = HOST + "/ac/v2/evc/fatc/start"
EV_STOP = HOST + "/ac/v2/evc/fatc/stop"
ICE_START = HOST + "/ac/v2/rcs/rsc/start"
ICE_STOP = HOST + "/ac/v2/rcs/rsc/stop"
LOCK_URL = HOST + "/ac/v2/rcs/rdo/off"
UNLOCK_URL = HOST + "/ac/v2/rcs/rdo/on"
CHARGE_START_URL = HOST + "/ac/v2/evc/charge/start"
CHARGE_STOP_URL = HOST + "/ac/v2/evc/charge/stop"
CHARGE_LIMIT_URL = HOST + "/ac/v2/evc/charge/targetsoc/set"
LIGHTS_URL = HOST + "/ac/v2/rcs/rhl/light"
HORN_LIGHTS_URL = HOST + "/ac/v2/rcs/rhl/hnl"

COMMAND_URLS = {
    EV_START, EV_STOP, ICE_START, ICE_STOP,
    LOCK_URL, UNLOCK_URL,
    CHARGE_START_URL, CHARGE_STOP_URL, CHARGE_LIMIT_URL,
    LIGHTS_URL, HORN_LIGHTS_URL,
}
SEATS = ("drvSeatHeatState", "astSeatHeatState", "rlSeatHeatState", "rrSeatHeatState")
SUPPORTED_MODELS = ("GV70", "GV60", "GV80", "G70", "G80", "G90")
VALID_CHARGE_LIMITS = {50, 60, 70, 80, 90, 100}


class Stop(Exception):
    """Only fixed, non-sensitive messages belong here."""


class CommandRejected(Exception):
    """Non-fatal remote command rejection with sanitized server diagnostics."""
    def __init__(self, http_status, code="", sub_code="", message=""):
        super().__init__(message or code or str(http_status))
        self.http_status = http_status
        self.code = str(code or http_status)
        self.sub_code = str(sub_code or "")
        self.message = sanitize_error_text(message)


def sanitize_error_text(text):
    if not text:
        return ""
    cleaned = str(text).strip()
    cleaned = re.sub(r"[A-Za-z0-9_.+-]+@[A-Za-z0-9.-]+", "[redacted-email]", cleaned)
    cleaned = re.sub(r"\b[A-Za-z0-9]{17}\b", "[redacted-vin]", cleaned)
    cleaned = re.sub(r"Bearer\s+\S+", "Bearer [redacted]", cleaned, flags=re.IGNORECASE)
    return cleaned[:160]


def explain_error(http_status, code, message=""):
    code_s = str(code or "").upper()
    msg_l = str(message or "").lower()
    if http_status == 200 and code_s in ("200", "0", "SUCCESS", "CONFIRMED"):
        return "Vehicle confirmed the command."
    if http_status in (401, 403) or "pin" in code_s.lower() or "auth" in msg_l:
        return "Access or PIN was refused by Genesis. Session stopped immediately to protect your account."
    if http_status == 429:
        return "Genesis rate-limited requests temporarily. Wait a few minutes before trying again."
    if re.search(r"\b(?:feature|service|function|command|option|vehicle|model)\b.{0,50}\b(?:unsupported|not supported)\b|\bunsupported (?:feature|service|command|option|vehicle|model)\b", msg_l):
        return "Connected Services reports that one or more requested features are unsupported."
    if http_status == 400 or "invalid" in msg_l or "param" in msg_l or code_s in ("4000", "5031"):
        return "Genesis rejected one of the settings for this vehicle model or enrollment."
    if http_status == 404 or "not found" in msg_l:
        return "Connected Services couldn’t find what you requested."
    if http_status in (502, 504) or "timeout" in msg_l or "vehicle unreachable" in msg_l or code_s in ("5091", "5001", "5002"):
        return "The vehicle did not respond in time or rejected the request. Check its doors, ignition, and cellular signal."
    if http_status >= 500:
        return "Genesis telematics returned a temporary server error. Your session is still active."
    return "Connected Services declined the request without a specific reason."


def _is_supported_model(model_code):
    upper = str(model_code or "").upper()
    return any(tag in upper for tag in SUPPORTED_MODELS)


def _explicit_yes(value):
    return str(value).strip().upper() in ("YES", "Y", "TRUE", "1")


def cancelled_enrollment(details):
    return str(details.get("enrollmentStatus", "")).strip().upper() in ("CANCELED", "CANCELLED")


def enrollment_allows_commands(details):
    return not cancelled_enrollment(details) and str(details.get("enrollmentStatus", "")).strip().upper() not in (
        "EXPIRED", "INACTIVE", "SUSPENDED", "REVOKED", "DEACTIVATED", "PENDING")


def capabilities(details):
    """Derive safe remote capabilities from Genesis enrollment metadata."""
    model_code = str(details.get("modelCode", ""))
    supported = _is_supported_model(model_code) and enrollment_allows_commands(details)
    ev = supported and details.get("evStatus") == "E"
    generation = int(details["vehicleGeneration"])
    fatc_ok = str(details.get("fatcAvailable", "")).upper() not in ("N", "NO", "FALSE", "0")
    climate = supported and fatc_ok
    charging = ev
    enrolled_levels = [[], [], [], []]
    vent = [False, False, False, False]
    config = details.get("seatConfigurations")
    rows = config.get("seatConfigs") if isinstance(config, dict) else None
    for row in rows if isinstance(rows, list) else []:
        if not isinstance(row, dict) or str(row.get("seatLocationID")) not in ("1", "2", "3", "4"):
            continue
        index = int(row["seatLocationID"]) - 1
        advertised = {part.strip() for part in str(row.get("supportedLevels", "")).split(",")}
        if row.get("heatingCapable") == "YES" and "2" in advertised and climate:
            enrolled_levels[index] = [n for n in (6, 7, 8) if str(n) in advertised]
        if row.get("ventCapable") == "YES" and any(str(n) in advertised for n in (3, 4, 5)):
            vent[index] = True
    # Gen 2 EVs reject seatHeaterVentInfo in evc/fatc/start; expose seats only on Gen 3+ EV or advertised ICE.
    expose_seats = ((ev and generation >= 3) or (supported and not ev)) and any(enrolled_levels)
    levels = enrolled_levels if expose_seats else [[], [], [], []]
    def _explicit_no(value):
        return str(value).strip().upper() in ("NO", "N", "FALSE", "0")

    raw_wheel = details.get("steeringWheelHeatCapable")
    has_wheel = climate and not (raw_wheel is not None and _explicit_no(raw_wheel))

    raw_rear = details.get("rearWindowHeatCapable")
    raw_mirror = details.get("sideMirrorHeatCapable")
    if not climate:
        has_rear_mirror = False
    elif _explicit_yes(raw_rear) or _explicit_yes(raw_mirror):
        has_rear_mirror = True
    elif raw_rear is not None or raw_mirror is not None:
        has_rear_mirror = not (
            (raw_rear is None or _explicit_no(raw_rear))
            and (raw_mirror is None or _explicit_no(raw_mirror))
        )
    else:
        has_rear_mirror = True

    return {
        "supported": supported,
        "location": supported,
        "camera": supported,
        "lights": supported and not _explicit_no(details.get("lightsOnly")),
        "horn_lights": supported and not _explicit_no(details.get("hornAndLights")),
        "ev": ev,
        "climate": climate,
        "charging": charging,
        "heat": levels,
        "enrolled_heat": enrolled_levels,
        "vent": vent,
        "steering_wheel": has_wheel,
        "rear_mirror": has_rear_mirror,
        "generation": generation,
        "model_code": model_code,
        "powertrain": ({"H": "HEV", "HEV": "HEV", "P": "PHEV", "PHEV": "PHEV"}.get(
            str(details.get("evStatus")).upper(), "EV" if ev else "GAS" if supported else "UNKNOWN")),
    }


def heating1_code(rear_mirror, steering_wheel):
    """US Hyundai/Genesis BlueLink heating1 integer encoding."""
    if steering_wheel and rear_mirror:
        return 4
    if steering_wheel:
        return 3
    if rear_mirror:
        return 2
    return 0


def _parse_odometer(value):
    if isinstance(value, bool) or value is None:
        return None
    try:
        num = float(str(value).replace(",", "").strip())
    except (TypeError, ValueError):
        return None
    if not (0.0 < num <= 2_000_000.0):
        return None
    return round(num, 1)


def _location_fix(obj):
    coord = _extract_coord(obj)
    if not coord:
        return None
    fix = {"coord": coord}
    accuracy = obj.get("accuracy")
    if isinstance(accuracy, dict):
        # Dimensionless satellite geometry, never an accuracy radius in metres.
        for field in ("hdop", "pdop"):
            value = accuracy.get(field)
            if type(value) in (float, int) and 0 < value < 1000:
                fix[field] = value
    sync = obj.get("syncDate")
    utc = sync.get("utc") if isinstance(sync, dict) else None
    stamp = utc or obj.get("time")
    if isinstance(stamp, str):
        try:
            dt = (datetime.strptime(stamp, "%Y%m%d%H%M%S") if re.fullmatch(r"[0-9]{14}", stamp)
                  else datetime.fromisoformat(stamp.replace("Z", "+00:00")))
            if dt.tzinfo is None and utc:
                dt = dt.replace(tzinfo=timezone.utc)
            if dt.tzinfo:
                fix["observed"] = dt.astimezone(timezone.utc).isoformat()
        except (ValueError, OverflowError):
            pass
    return fix


def _extract_coord(obj):
    if not isinstance(obj, dict):
        return None
    coord = obj.get("coord") if isinstance(obj.get("coord"), dict) else obj
    lat = coord.get("lat")
    lon = coord.get("lon")
    if isinstance(lat, bool) or isinstance(lon, bool):
        return None
    try:
        lat_f = float(lat)
        lon_f = float(lon)
    except (TypeError, ValueError):
        return None
    if not (-90.0 <= lat_f <= 90.0 and -180.0 <= lon_f <= 180.0):
        return None
    if lat_f == 0.0 and lon_f == 0.0:
        return None
    return {"lat": lat_f, "lon": lon_f}


class Once:
    def __init__(self, session, email, cancelled):
        self.cancelled = cancelled
        self.session = session
        self.steps = [
            ("POST", HOST + "/v2/ac/oauth/token"),
            ("GET", HOST + "/ac/v2/enrollment/details/" + email),
        ]

    def allow(self, method, url):
        allowed = (
            [("GET", STATUS), ("GET", PROGRESS), ("GET", LOCATE),
             ("GET", SVM_DETAILS_URL), ("POST", SVM_CAPTURE_URL)]
            + [("POST", u) for u in COMMAND_URLS]
        )
        if self.steps or (method, url) not in allowed:
            raise Stop("Unexpected request blocked.")
        self.steps.append((method, url))

    async def post(self, **kwargs):
        return await self.send("POST", **kwargs)

    async def get(self, **kwargs):
        return await self.send("GET", **kwargs)

    async def send(self, method, *, url, headers, ssl, **kwargs):
        if self.cancelled.is_set():
            raise Stop("Session ended.")
        if not self.steps or self.steps.pop(0) != (method, url):
            raise Stop("Unexpected request or repeated read blocked.")
        headers = dict(headers)
        headers["accept-encoding"] = "gzip, deflate"
        attempted = False

        async def no_replay(request, handler):
            nonlocal attempted
            if self.cancelled.is_set():
                raise Stop("Session ended.")
            if attempted:
                raise Stop("Automatic replay blocked.")
            attempted = True
            return await handler(request)

        response = await self.session.request(
            method, url, headers=headers, allow_redirects=False, ssl=ssl,
            middlewares=(no_replay,), **kwargs
        )
        is_interactive = url in COMMAND_URLS or url in (LOCATE, SVM_DETAILS_URL, SVM_CAPTURE_URL)
        if response.status != 200:
            body_text = ""
            try:
                body_text = await response.text()
            except Exception:
                pass
            response.close()
            if response.status == 429:
                raise Stop("Rate limited. Stop testing.")
            if response.status in (401, 403):
                raise Stop("Access refused. Do not retry.")
            if url == STATUS and response.status in (502, 504):
                raise Temporary(f"Vehicle didn't wake in time (HTTP {response.status}). Tap sync to retry.")
            if url in (STATUS, PROGRESS) and response.status >= 500:
                raise Temporary(f"Vehicle service unavailable (HTTP {response.status}).")
            if url == PROGRESS:
                raise Temporary(f"Command status unavailable (HTTP {response.status}).")
            if is_interactive:
                code, sub_code, msg = str(response.status), "", ""
                try:
                    parsed = json.loads(body_text) if body_text.strip().startswith("{") else {}
                    if isinstance(parsed, dict):
                        code = str(parsed.get("errorCode") or parsed.get("code") or response.status)
                        sub_code = str(parsed.get("errorSubCode") or parsed.get("subCode") or "")
                        msg = str(parsed.get("errorMessage") or parsed.get("message") or parsed.get("error") or "")
                except Exception:
                    msg = body_text
                if "PIN" in code.upper() or "AUTH" in code.upper():
                    raise Stop("Access refused. Do not retry.")
                raise CommandRejected(response.status, code, sub_code, msg or f"HTTP {response.status}")
            raise Stop(f"Stopped at HTTP {response.status}. No retry.")
        if url in COMMAND_URLS and not (await response.text()).strip():
            return response
        if url == SVM_CAPTURE_URL and not (await response.text()).strip():
            return response
        data = await response.json()
        if not isinstance(data, dict):
            if url == PROGRESS:
                raise Temporary("Unexpected command status format.")
            raise Stop("Unexpected response format.")
        if url.endswith("/oauth/token") and not data.get("access_token"):
            raise Stop("Sign-in incomplete or additional verification required. No retry.")
        if "error" in data or str(data.get("errorCode", 0)) not in ("0", "200"):
            if url == PROGRESS:
                raise Temporary("Command status error.")
            if is_interactive:
                code = str(data.get("errorCode") or data.get("code") or "ERROR")
                sub_code = str(data.get("errorSubCode") or "")
                msg = str(data.get("errorMessage") or data.get("message") or data.get("error") or "Command rejected")
                if "PIN" in code.upper() or "AUTH" in code.upper():
                    raise Stop("Access refused. Do not retry.")
                raise CommandRejected(200, code, sub_code, msg)
            raise Stop("Service returned an error. No retry.")
        return response


class Temporary(Exception):
    pass


class PhoneClient(UsGenesis):
    async def get_ssl_context(self):
        # Use the normal verified TLS defaults, including hostname checks.
        if self._ssl_context is None:
            self._ssl_context = ssl.create_default_context(cafile=certifi.where())
        return self._ssl_context


def session(timeout=25):
    return aiohttp.ClientSession(
        timeout=aiohttp.ClientTimeout(total=timeout),
        cookie_jar=aiohttp.DummyCookieJar(),
        connector=aiohttp.TCPConnector(force_close=True),
        trust_env=False,
    )


def preflight():
    """Load TLS and exercise the event loop without resolving or contacting a host."""
    async def check():
        async with session() as http:
            client = PhoneClient("", "", "", client_session=http)
            context = await client.get_ssl_context()
            return context.check_hostname and context.cert_store_stats()["x509_ca"] > 0
    return asyncio.run(check())


class _JobCancellation(threading.Event):
    """Share Android's stop signal with the existing request and replay guards."""
    def __init__(self, stopped):
        super().__init__()
        self.stopped = stopped

    def is_set(self):
        return super().is_set() or (self.stopped is not None and self.stopped.get())


def make_garage(provider="GENESIS", device="", token="", otp=None, stopped=None):
    if provider == "GENESIS":
        return Garage(stopped)
    from provider_api import BrandGarage
    return BrandGarage(provider, device, token, otp, stopped)


class Garage:
    provider = "GENESIS"
    client_type = PhoneClient

    def connection(self):
        return "{}"

    def features(self, details):
        return capabilities(details)

    def __init__(self, stopped=None):
        self.client = None
        self.cancelled = _JobCancellation(stopped)
        self.expires = 0
        self.stage = "new"
        self.bound = None
        self.options = {}
        self.denied_features = set()
        self.used = set()
        self.ambiguous = set()
        self.tracking = {}
        self.odometers = {}
        self.last_status_datetime = {}
        self.locate_blocked = False

    def alive(self):
        return (not self.cancelled.is_set() and self.stage == "ready"
                and self.bound is not None and time.monotonic() < self.expires)

    def close(self):
        self.cancelled.set()
        self.options.clear()
        self.denied_features.clear()
        self.used.clear()
        self.ambiguous.clear()
        self.tracking.clear()
        self.odometers.clear()
        self.last_status_datetime.clear()
        self.bound = None
        self.client = None

    def sign_in(self, email, password, pin):
        if self.stage != "new" or self.cancelled.is_set():
            return "closed"
        self.stage = "login"
        try:
            return asyncio.run(self._connect(email, password, pin))
        except Stop as error:
            self.close()
            return str(error)
        except (asyncio.TimeoutError, aiohttp.ClientConnectionError, aiohttp.ClientPayloadError):
            self.close()
            return "Network unavailable. No automatic retry."
        except (AuthError, PINLockedError):
            self.close()
            return "Account verification stopped. Do not retry."
        except Exception:
            self.close()
            return "Unable to complete " + self.stage + ". No automatic retry."

    async def _connect(self, email, password, pin):
        if not re.fullmatch(r"[a-zA-Z0-9_.+-]+@[a-zA-Z0-9.-]+", email):
            raise Stop("Check the email format.")
        if not re.fullmatch("[0-9]{4}", pin) or not password:
            raise Stop("Incomplete credentials.")
        async with session() as http:
            transport = Once(http, email, self.cancelled)
            client = self.client_type(email, password, pin, client_session=transport)
            try:
                await client.login()
            finally:
                client.password = None
            self.stage = "enrollment"
            await client.get_vehicles()
            raw = client._enrollment_details_cache
            client._enrollment_details_cache = None
            client.refresh_token = None
            if self.cancelled.is_set():
                raise Stop("Session ended.")
            if not isinstance(raw.get("enrolledVehicleDetails"), list):
                raise Stop("Unexpected enrollment response.")
            fields = ("regid", "vin", "vehicleGeneration", "modelCode", "enrollmentStatus", "odometer")
            details = [entry["vehicleDetails"] for entry in raw["enrolledVehicleDetails"]]
            self.options = {d["regid"]: self.features(d) for d in details
                            if not cancelled_enrollment(d)}
            self.odometers = {
                d["regid"]: _parse_odometer(d.get("odometer"))
                for d in details
                if not cancelled_enrollment(d) and _parse_odometer(d.get("odometer")) is not None
            }
            self.expires = time.monotonic() + 180
            self.client = client
            self.stage = "selection"
            if self.cancelled.is_set():
                raise Stop("Session ended.")
            return json.dumps({"enrolledVehicleDetails": [
                {"vehicleDetails": {k: car.get(k) for k in fields}} for car in details
            ]})

    def status(self, registration, vin, generation, live=False):
        try:
            if (self.cancelled.is_set() or self.stage not in ("selection", "ready")
                    or time.monotonic() >= self.expires):
                return "Session expired."
            identity = (registration, vin, generation)
            if self.bound is not None and identity != self.bound:
                raise Stop("Vehicle identity mismatch.")
            self.stage = "status"
            value = asyncio.run(self._read(*identity, live))
            if self.cancelled.is_set():
                raise Stop("Session ended.")
            if self.bound is None:
                self.expires = time.monotonic() + 900
                self.bound = identity
            self.stage = "ready"
            return value
        except (Temporary, asyncio.TimeoutError, aiohttp.ClientConnectionError, aiohttp.ClientPayloadError) as error:
            if self.bound and not self.cancelled.is_set():
                self.stage = "ready"
            if isinstance(error, aiohttp.ClientPayloadError):
                return "Status transfer interrupted. Last report unchanged."
            return str(error) if isinstance(error, Temporary) else "Vehicle status timed out."
        except Stop as error:
            return str(error)
        except Exception:
            return "Cached status unavailable. No wake or retry."
        finally:
            if self.stage != "ready" or time.monotonic() >= self.expires:
                self.close()

    async def _read(self, registration, vin, generation, live):
        client = self.client
        matches = [c for c in client.vehicles if c["regid"] == registration
                   and c["vin"] == vin and c["generation"] == generation]
        if len(matches) != 1:
            raise Stop("Vehicle identity mismatch.")
        async with session(timeout=45 if live else 25) as http:
            client.api_session.session = http
            client.api_session.allow("GET", STATUS)
            headers = client._get_vehicle_headers(matches[0])
            headers = {k: v for k, v in headers.items() if k.lower() != "refresh"}
            headers["REFRESH" if live else "refresh"] = "true" if live else "false"
            response = await client._get_request_with_logging_and_errors_raised(
                url=STATUS, headers=headers)
            payload = await response.json()
            state = payload["vehicleStatus"]
            location = state.get("vehicleLocation")
            for part in (payload, state, location if isinstance(location, dict) else {}):
                for key, expected in (("vin", vin), ("VIN", vin), ("regid", registration)):
                    if key in part and part[key] != expected:
                        raise Stop("Vehicle identity mismatch.")

            kept = {k: state.get(k) for k in (
                "dateTime", "doorLock", "airCtrlOn", "defrost",
                "steerWheelHeat", "sideMirrorHeat", "sideBackWindowHeat",
                "ign3", "engine", "transCond",
                "fuelLevel", "trunkOpen", "hoodOpen",
                "washerFluidStatus", "breakOilStatus", "smartKeyBatteryWarning",
            )}

            # Odometer lives on enrollment/details (updated by Genesis cloud after trips).
            # Refresh it passively (cloud-only, 0 car wakes) only when live sync sees a newer dateTime.
            status_dt = state.get("dateTime")
            prev_dt = self.last_status_datetime.get(registration)
            if status_dt:
                self.last_status_datetime[registration] = status_dt
            if live and prev_dt is not None and status_dt and status_dt != prev_dt:
                try:
                    enroll_url = HOST + "/ac/v2/enrollment/details/" + client.username
                    async with session(timeout=12) as e_http:
                        client.api_session.session = e_http
                        client.api_session.steps.append(("GET", enroll_url))
                        e_resp = await client._get_request_with_logging_and_errors_raised(
                            url=enroll_url,
                            headers=client._get_authenticated_headers(),
                        )
                        e_raw = await e_resp.json()
                        for entry in e_raw.get("enrolledVehicleDetails") or []:
                            vd = entry.get("vehicleDetails") if isinstance(entry, dict) else None
                            if isinstance(vd, dict) and vd.get("regid") == registration:
                                refreshed_odo = _parse_odometer(vd.get("odometer"))
                                if refreshed_odo is not None:
                                    self.odometers[registration] = refreshed_odo
                                break
                except Exception:
                    # Best-effort only: never fail status() on weak signal or transient cloud error.
                    client.api_session.steps.clear()

            return self._filtered_status(state, kept, registration)

    def _filtered_status(self, state, kept, registration):
        odo_val = _parse_odometer(state.get("odometer")) or self.odometers.get(registration)
        if odo_val is not None:
            kept["odometer"] = odo_val

        temp_block = state.get("airTemp")
        if isinstance(temp_block, dict):
            kept["airTemp"] = {"value": temp_block.get("value"), "unit": temp_block.get("unit")}

        dte_block = state.get("dte")
        if isinstance(dte_block, dict):
            kept["dte"] = {"value": dte_block.get("value"), "unit": dte_block.get("unit")}

        bat_block = state.get("battery")
        if isinstance(bat_block, dict):
            kept["battery"] = {"batSoc": bat_block.get("batSoc")}

        door_open = state.get("doorOpen")
        if isinstance(door_open, dict):
            kept["doorOpen"] = {
                k: door_open.get(k) for k in ("frontLeft", "frontRight", "backLeft", "backRight")
            }

        window_open = state.get("windowOpen")
        if isinstance(window_open, dict):
            kept["windowOpen"] = {
                k: window_open.get(k) for k in (
                    "frontLeft", "frontRight", "backLeft", "backRight",
                    "flOpenLevel", "frOpenLevel", "blOpenLevel", "brOpenLevel",
                )
            }

        tp = state.get("tirePressure")
        if isinstance(tp, dict):
            tp_kept = {}
            for k in (
                "tirePressureFrontLeft", "tirePressureFrontRight",
                "tirePressureRearLeft", "tirePressureRearRight",
                "frontLeft", "frontRight", "rearLeft", "rearRight",
                "tirePressureFL", "tirePressureFR", "tirePressureRL", "tirePressureRR",
                "unit", "tirePressureUnit",
            ):
                val = tp.get(k)
                if isinstance(val, dict):
                    tp_kept[k] = {"value": val.get("value"), "unit": val.get("unit")}
                elif val is not None:
                    tp_kept[k] = val
            if tp_kept:
                kept["tirePressure"] = tp_kept

        tl = state.get("tirePressureLamp")
        if isinstance(tl, dict):
            tl_kept = {
                k: tl.get(k) for k in (
                    "tirePressureWarningLampAll",
                    "tirePressureWarningLampFrontLeft", "tirePressureWarningLampFrontRight",
                    "tirePressureWarningLampRearLeft", "tirePressureWarningLampRearRight",
                    "tirePressureLampAll",
                    "tirePressureLampFL", "tirePressureLampFR",
                    "tirePressureLampRL", "tirePressureLampRR",
                    "frontLeft", "frontRight", "rearLeft", "rearRight",
                )
                if tl.get(k) is not None
            }
            if tl_kept:
                kept["tirePressureLamp"] = tl_kept

        tpms_keys = sorted(
            k for k in state.keys()
            if isinstance(k, str) and ("tire" in k.lower() or "tpms" in k.lower())
        )
        if tpms_keys:
            kept["tpmsMeta"] = {"keys": tpms_keys[:8]}

        seats = state.get("seatHeaterVentInfo") or {}
        if isinstance(seats, dict):
            kept["seatHeaterVentInfo"] = {key: seats.get(key) for key in SEATS}

        # Passive numeric coordinates only (never street addresses or private metadata).
        fix = _location_fix(state.get("vehicleLocation"))
        if fix is not None and self.options[registration].get("location"):
            kept["vehicleLocation"] = fix

        ev = state.get("evStatus")
        if isinstance(ev, dict):
            distance = (ev.get("drvDistance") or [{}])[0] or {}
            ranges = distance.get("rangeByFuel") or {}
            kept_ranges = {
                key: {"unit": ranges[key].get("unit"), "value": ranges[key].get("value")}
                for key in ("evModeRange", "gasModeRange", "totalAvailableRange")
                if isinstance(ranges.get(key), dict)
            }
            ev_kept = {
                "batteryStatus": ev.get("batteryStatus"),
                "batteryCharge": ev.get("batteryCharge"),
                "batteryPlugin": ev.get("batteryPlugin"),
                "drvDistance": [{"rangeByFuel": kept_ranges}],
            }
            reserv = ev.get("reservChargeInfos")
            if isinstance(reserv, dict) and isinstance(reserv.get("targetSOClist"), list):
                ev_kept["reservChargeInfos"] = {
                    "targetSOClist": [
                        {
                            "plugType": row.get("plugType"),
                            "targetSOClevel": row.get("targetSOClevel"),
                        }
                        for row in reserv["targetSOClist"] if isinstance(row, dict)
                    ]
                }
            rt2 = ev.get("remainTime2")
            if isinstance(rt2, dict):
                rt_kept = {}
                for k in ("atc", "etc1", "etc2", "etc3"):
                    entry = rt2.get(k)
                    if isinstance(entry, dict):
                        rt_kept[k] = {"value": entry.get("value"), "unit": entry.get("unit")}
                if rt_kept:
                    ev_kept["remainTime2"] = rt_kept
            kept["evStatus"] = ev_kept

            if ev.get("batteryCharge") is False and "CHARGE_START" not in self.ambiguous:
                self.used.discard("CHARGE_START")
            elif ev.get("batteryCharge") is True and "CHARGE_STOP" not in self.ambiguous:
                self.used.discard("CHARGE_STOP")

        if kept.get("airCtrlOn") is False and "START" not in self.ambiguous:
            self.used.discard("START")
        elif kept.get("airCtrlOn") is True and "STOP" not in self.ambiguous:
            self.used.discard("STOP")
        if kept.get("doorLock") is True and "UNLOCK" not in self.ambiguous:
            self.used.discard("UNLOCK")
        elif kept.get("doorLock") is False and "LOCK" not in self.ambiguous:
            self.used.discard("LOCK")

        return json.dumps({"vehicleStatus": kept})

    def _remember_denial(self, error, feature):
        # Never infer equipment from timeouts, rate limits, or a generic refusal.
        if not feature or not self.bound:
            return
        codes = {error.code.upper(), error.sub_code.upper()}
        if not (codes & {"FEATURE_NOT_SUPPORTED", "FEATURE_NOT_SUBSCRIBED", "NOT_ENTITLED"} or
                error.message.strip().lower().rstrip(".") in {
                    "your vehicle does not support this feature", "feature status is off",
                    "your vehicle is not subscribed to this service"}):
            return
        self.denied_features.add(feature)
        if feature == "charging":
            self.denied_features.add("limits")
        self.options[self.bound[0]].update(dict.fromkeys(self.denied_features, False))

    def controls(self):
        if not self.bound or self.stage != "ready":
            return "{}"
        return json.dumps(self.options[self.bound[0]])

    def _route_for(self, action, is_ev):
        return {
            "START": EV_START if is_ev else ICE_START,
            "STOP": EV_STOP if is_ev else ICE_STOP,
            "LOCK": LOCK_URL,
            "UNLOCK": UNLOCK_URL,
            "CHARGE_START": CHARGE_START_URL,
            "CHARGE_STOP": CHARGE_STOP_URL,
            "LIGHTS": LIGHTS_URL,
            "HORN_LIGHTS": HORN_LIGHTS_URL,
        }.get(action)

    def command(self, action, temperature, defrost, heat, authenticated,
                rear_mirror=False, steering_wheel=False):
        if (self.cancelled.is_set() or self.stage != "ready" or not self.bound
                or time.monotonic() >= self.expires or not self.client._is_token_valid()):
            self.close()
            return "EXPIRED"
        caps = self.options[self.bound[0]]
        if not caps.get("supported") or action in self.used or action in self.ambiguous:
            return "BLOCKED"
        route = self._route_for(action, caps["ev"])
        if route is None:
            return "BLOCKED"
        if action in ("LOCK", "UNLOCK") and not caps.get("locks", True):
            return "BLOCKED"
        if action in ("LIGHTS", "HORN_LIGHTS") and not caps.get(action.lower()):
            return "BLOCKED"
        if action == "UNLOCK" and authenticated is not True:
            return "BLOCKED"
        if action in ("START", "STOP") and not caps["climate"]:
            return "BLOCKED"
        if action in ("CHARGE_START", "CHARGE_STOP") and not caps["charging"]:
            return "BLOCKED"

        body = {}
        if action in ("LIGHTS", "HORN_LIGHTS"):
            body = {
                "userName": self.client.username,
                "vin": self.bound[1],
            }
        elif action == "START":
            if (type(temperature) is not int or not 62 <= temperature <= 82
                    or type(defrost) is not bool or type(rear_mirror) is not bool
                    or type(steering_wheel) is not bool):
                return "BLOCKED"
            if not re.fullmatch("[2678]{4}", heat):
                return "BLOCKED"
            codes = [int(c) for c in heat]
            if any(code != 2 and code not in choices for code, choices in zip(codes, caps["heat"])):
                return "BLOCKED"
            safe_rear = rear_mirror and bool(caps.get("rear_mirror", True))
            safe_wheel = steering_wheel and bool(caps.get("steering_wheel", True))
            if caps["ev"]:
                body = {
                    "airCtrl": 1,
                    "airTemp": {"value": str(temperature), "unit": 1},
                    "defrost": defrost,
                    "heating1": heating1_code(safe_rear, safe_wheel),
                }
                if any(code != 2 for code in codes):
                    body["seatHeaterVentInfo"] = dict(zip(SEATS, codes))
            else:
                body = {
                    "Ims": 0,
                    "airCtrl": 1,
                    "airTemp": {"unit": 1, "value": str(temperature)},
                    "defrost": defrost,
                    "heating1": heating1_code(safe_rear, safe_wheel),
                    "igniOnDuration": 10,
                    "username": self.client.username,
                    "vin": self.bound[1],
                }
                if any(code != 2 for code in codes):
                    body["seatHeaterVentInfo"] = dict(zip(SEATS, codes))

        self.stage = "sending"
        opposite = {
            "START": "STOP",
            "STOP": "START",
            "LOCK": "UNLOCK",
            "UNLOCK": "LOCK",
            "CHARGE_START": "CHARGE_STOP",
            "CHARGE_STOP": "CHARGE_START",
        }.get(action)
        if action in ("UNLOCK", "START", "CHARGE_START") and opposite:
            self.used.discard(opposite)
        self.used.add(action)
        try:
            asyncio.run(self._send(action, route, body))
            if opposite and opposite not in self.ambiguous:
                self.used.discard(opposite)
            if action in ("LIGHTS", "HORN_LIGHTS") and action not in self.tracking:
                self.used.discard(action)
            return "SUBMITTED"
        except CommandRejected as err:
            self._remember_denial(err, {"LOCK": "locks", "UNLOCK": "locks", "START": "climate",
                "STOP": "climate", "CHARGE_START": "charging", "CHARGE_STOP": "charging",
                "LIGHTS": "lights", "HORN_LIGHTS": "horn_lights"}.get(action))
            self.used.discard(action)
            return "REJECTED:" + json.dumps({
                "http": err.http_status,
                "code": err.code,
                "subCode": err.sub_code,
                "message": err.message,
                "plain": explain_error(err.http_status, err.code, err.message),
            })
        except Stop:
            self.close()
            return "HALTED"
        except Exception:
            self.ambiguous.add(action)
            return "UNKNOWN"
        finally:
            if not self.cancelled.is_set():
                self.stage = "ready"

    def set_charge_limits(self, ac_limit, dc_limit):
        """Set EV AC (plugType 1) and DC (plugType 0) charge targets (50..100 in 10% steps)."""
        if (self.cancelled.is_set() or self.stage != "ready" or not self.bound
                or time.monotonic() >= self.expires or not self.client._is_token_valid()):
            self.close()
            return "EXPIRED"
        caps = self.options[self.bound[0]]
        if self.tracking or not caps.get("charging") or not caps.get("limits", True):
            return "BLOCKED"
        if (type(ac_limit) is not int or type(dc_limit) is not int
                or ac_limit not in VALID_CHARGE_LIMITS or dc_limit not in VALID_CHARGE_LIMITS):
            return "BLOCKED"
        body = {
            "targetSOClist": [
                {"plugType": 0, "targetSOClevel": dc_limit},
                {"plugType": 1, "targetSOClevel": ac_limit},
            ]
        }
        self.stage = "sending"
        try:
            asyncio.run(self._send("CHARGE_LIMIT", CHARGE_LIMIT_URL, body))
            return "SUBMITTED"
        except CommandRejected as err:
            self._remember_denial(err, "limits")
            return "REJECTED:" + json.dumps({
                "http": err.http_status,
                "code": err.code,
                "subCode": err.sub_code,
                "message": err.message,
                "plain": explain_error(err.http_status, err.code, err.message),
            })
        except Stop:
            self.close()
            return "HALTED"
        except Exception:
            return "UNKNOWN"
        finally:
            if not self.cancelled.is_set():
                self.stage = "ready"

    def locate(self, authenticated=False):
        """Explicit user-triggered vehicle locate. Never called in background polling."""
        if (self.cancelled.is_set() or self.stage != "ready" or not self.bound
                or time.monotonic() >= self.expires or not self.client._is_token_valid()):
            self.close()
            return json.dumps({"status": "EXPIRED"})
        if authenticated is not True or not self.options[self.bound[0]].get("location"):
            return json.dumps({"status": "BLOCKED", "message": "Location unavailable or not authorized."})
        if self.locate_blocked:
            return json.dumps({"status": "BLOCKED", "message": "Locate disabled after PIN/auth refusal."})
        self.stage = "sending"
        try:
            fix = asyncio.run(self._locate())
            if fix is None:
                return json.dumps({"status": "UNAVAILABLE", "message": "Vehicle did not report GPS coordinates."})
            result = {"status": "OK", **fix["coord"]}
            result.update({k: fix[k] for k in ("observed", "hdop", "pdop") if k in fix})
            return json.dumps(result)
        except CommandRejected as err:
            self._remember_denial(err, "location")
            return json.dumps({
                "status": "REJECTED",
                "http": err.http_status,
                "subCode": err.sub_code,
                "code": err.code,
                "message": err.message,
                "plain": explain_error(err.http_status, err.code, err.message),
            })
        except Stop as err:
            self.locate_blocked = True
            self.close()
            return json.dumps({"status": "HALTED", "message": str(err)})
        except Exception:
            return json.dumps({"status": "UNAVAILABLE", "message": "Could not retrieve vehicle location."})
        finally:
            if not self.cancelled.is_set():
                self.stage = "ready"

    async def _locate(self):
        client = self.client
        car = await client.find_vehicle(self.bound[0])
        if (car["regid"], car["vin"], car["generation"]) != self.bound:
            raise Stop("Vehicle identity mismatch.")
        async with session(timeout=30) as http:
            client.api_session.session = http
            client.api_session.allow("GET", LOCATE)
            response = await client._get_request_with_logging_and_errors_raised(
                url=LOCATE, headers=client._get_vehicle_headers(car))
            payload = await response.json()
            nested = (payload.get("vehicleStatus") or {}).get("vehicleLocation")
            for part in (payload, payload.get("vehicleLocation"), payload.get("vehicleStatus"), nested):
                if isinstance(part, dict) and any(part.get(k, v) != v for k, v in
                        (("vin", car["vin"]), ("VIN", car["vin"]), ("regid", car["regid"]))):
                    raise Stop("Vehicle identity mismatch.")
            return (_location_fix(payload)
                    or _location_fix(payload.get("vehicleLocation"))
                    or _location_fix(nested))

    def svm_details(self, authenticated=False):
        """Read latest cached Surround View Monitor composite image (no vehicle wake)."""
        if (self.cancelled.is_set() or self.stage != "ready" or not self.bound
                or time.monotonic() >= self.expires or not self.client._is_token_valid()):
            self.close()
            return json.dumps({"status": "EXPIRED"})
        if authenticated is not True or not self.options[self.bound[0]].get("camera"):
            return json.dumps({"status": "BLOCKED", "message": "Camera unavailable or not authorized."})
        self.stage = "sending"
        try:
            return json.dumps(asyncio.run(self._svm_details()))
        except MemoryError:
            return '{"status":"UNAVAILABLE","message":"Not enough memory to load the full-resolution capture."}'
        except CommandRejected as err:
            self._remember_denial(err, "camera")
            return json.dumps({
                "status": "REJECTED",
                "http": err.http_status,
                "code": err.code,
                "subCode": err.sub_code,
                "message": err.message,
                "plain": explain_error(err.http_status, err.code, err.message),
            })
        except Stop as err:
            self.close()
            return json.dumps({"status": "HALTED", "message": str(err)})
        except (asyncio.TimeoutError, aiohttp.ClientConnectionError, aiohttp.ClientPayloadError):
            return json.dumps({"status": "UNAVAILABLE", "message": "Surround View request timed out."})
        except Exception:
            return json.dumps({"status": "UNAVAILABLE", "message": "Could not read Surround View image."})
        finally:
            if not self.cancelled.is_set():
                self.stage = "ready"

    async def _svm_details(self):
        client = self.client
        car = await client.find_vehicle(self.bound[0])
        if (car["regid"], car["vin"], car["generation"]) != self.bound:
            raise Stop("Vehicle identity mismatch.")
        async with session(timeout=35) as http:
            client.api_session.session = http
            client.api_session.allow("GET", SVM_DETAILS_URL)
            response = await client._get_request_with_logging_and_errors_raised(
                url=SVM_DETAILS_URL, headers=client._get_vehicle_headers(car))
            payload = await response.json()
            rows = payload.get("svmDetails")
            first = rows[0] if isinstance(rows, list) and rows else {}
            detail = first.get("svmDetail") if isinstance(first, dict) else {}
            if not isinstance(detail, dict):
                detail = {}
            for part in (payload, first, detail):
                if isinstance(part, dict) and any(part.get(k, v) != v for k, v in
                        (("vin", car["vin"]), ("VIN", car["vin"]), ("regid", car["regid"]))):
                    raise Stop("Camera vehicle identity mismatch.")
            img_b64 = detail.get("svmImage")
            if not isinstance(img_b64, str) or not img_b64:
                return {"status": "EMPTY", "message": "No cached Surround View image available."}
            gps = detail.get("gpsDetail") if isinstance(detail.get("gpsDetail"), dict) else {}
            raw_time = gps.get("time")
            sizes = []
            if isinstance(detail.get("imageSize"), list):
                for item in detail["imageSize"]:
                    try:
                        sizes.append(int(item))
                    except (TypeError, ValueError):
                        sizes = []
                        break
            fovs = []
            if isinstance(detail.get("validAngleofView"), list):
                for item in detail["validAngleofView"]:
                    try:
                        fovs.append(float(item))
                    except (TypeError, ValueError):
                        fovs = []
                        break
            return {
                "status": "OK",
                "capturedAt": str(raw_time) if raw_time is not None else "",
                "imageBase64": img_b64,
                "imageSizes": sizes,
                "validAngleOfView": fovs,
                "trunkOpen": detail.get("trunkOpen"),
            }

    def svm_capture(self, authenticated=False):
        """Trigger ONE remote Surround View Monitor capture on the vehicle."""
        if (self.cancelled.is_set() or self.stage != "ready" or not self.bound
                or time.monotonic() >= self.expires or not self.client._is_token_valid()):
            self.close()
            return json.dumps({"status": "EXPIRED"})
        if authenticated is not True or not self.options[self.bound[0]].get("camera"):
            return json.dumps({"status": "BLOCKED", "message": "Camera unavailable or not authorized."})
        self.stage = "sending"
        try:
            tid = asyncio.run(self._svm_capture())
            return json.dumps({"status": "SUBMITTED", "tid": tid or ""})
        except CommandRejected as err:
            self._remember_denial(err, "camera")
            if err.sub_code == "HT_533":
                return json.dumps({
                    "status": "PENDING_PREVIOUS",
                    "http": err.http_status,
                    "code": err.code,
                    "subCode": err.sub_code,
                    "message": err.message or "A previous Surround View request is still pending.",
                    "plain": "Vehicle already has a Surround View capture in progress. Wait a moment and tap Read Cached.",
                })
            return json.dumps({
                "status": "REJECTED",
                "http": err.http_status,
                "code": err.code,
                "subCode": err.sub_code,
                "message": err.message,
                "plain": explain_error(err.http_status, err.code, err.message),
            })
        except Stop as err:
            self.close()
            return json.dumps({"status": "HALTED", "message": str(err)})
        except (asyncio.TimeoutError, aiohttp.ClientConnectionError, aiohttp.ClientPayloadError):
            return json.dumps({"status": "UNAVAILABLE", "message": "Surround View trigger timed out."})
        except Exception:
            return json.dumps({"status": "UNAVAILABLE", "message": "Could not trigger Surround View capture."})
        finally:
            if not self.cancelled.is_set():
                self.stage = "ready"

    async def _svm_capture(self):
        client = self.client
        car = await client.find_vehicle(self.bound[0])
        if (car["regid"], car["vin"], car["generation"]) != self.bound:
            raise Stop("Vehicle identity mismatch.")
        body = {
            "vin": car["vin"],
            "username": client.username,
            "gen": str(car["generation"]),
            "blueLinkServicePin": client.pin,
        }
        async with session(timeout=35) as http:
            client.api_session.session = http
            client.api_session.allow("POST", SVM_CAPTURE_URL)
            response = await client._post_request_with_logging_and_errors_raised(
                url=SVM_CAPTURE_URL, json_body=body, headers=client._get_vehicle_headers(car))
            tid = client._get_transaction_id(response)
            if not tid:
                try:
                    data = await response.json()
                    if isinstance(data, dict):
                        tid = str(data.get("tid") or "")
                except Exception:
                    tid = ""
            return tid

    async def _send(self, action, route, body):
        self.tracking.pop(action, None)
        client = self.client
        car = await client.find_vehicle(self.bound[0])
        if (car["regid"], car["vin"], car["generation"]) != self.bound:
            raise Stop("Identity mismatch.")
        async with session() as http:
            client.api_session.session = http
            client.api_session.allow("POST", route)
            headers = client._get_vehicle_headers(car)
            if action in ("LIGHTS", "HORN_LIGHTS"):
                headers["APPCLOUD-VIN"] = car["vin"]
            response = await client._post_request_with_logging_and_errors_raised(
                url=route, json_body=body, headers=headers)
            tid = client._get_transaction_id(response)
            if tid and not self.cancelled.is_set():
                self.tracking[action] = tid

    def progress(self, action, allow_recheck=False):
        if (not self.bound or self.stage != "ready" or self.cancelled.is_set()
                or time.monotonic() >= self.expires):
            return "HALTED"
        tid = self.tracking.get(action)
        if not tid:
            return "UNKNOWN"
        try:
            state = asyncio.run(self._progress(tid, action))
            if state in ("SUCCESS", "COMPLETE", "COMPLETED"):
                self.tracking.pop(action, None)
                if action in ("LIGHTS", "HORN_LIGHTS") and action not in self.ambiguous:
                    self.used.discard(action)
                return "SUCCESS"
            if state in ("ERROR", "FAILED", "FAIL"):
                self.tracking.pop(action, None)
                if action not in self.ambiguous:
                    self.used.discard(action)
                return "ERROR"
            return "PENDING" if state in ("PENDING", "IN_PROGRESS", "RUNNING") else "UNKNOWN"
        except Stop:
            self.close()
            return "HALTED"
        except (Temporary, asyncio.TimeoutError, aiohttp.ClientConnectionError, aiohttp.ClientPayloadError):
            # Keep the transaction ID for a bounded GET recheck. Never repeat a POST.
            return "INTERRUPTED" if allow_recheck else "UNKNOWN"
        except Exception:
            self.tracking.pop(action, None)
            return "UNKNOWN"

    async def _progress(self, tid, action=None):
        client = self.client
        car = await client.find_vehicle(self.bound[0])
        if (car["regid"], car["vin"], car["generation"]) != self.bound:
            raise Stop("Vehicle identity mismatch.")
        service_type = {
            "LIGHTS": "LIGHTS_ONLY",
            "HORN_LIGHTS": "HORN_AND_LIGHTS",
        }.get(action, "REMOTE_POLL")
        headers = client._get_vehicle_headers(car)
        headers.update(tid=tid, login_id=client.username, service_type=service_type)
        async with session(timeout=10) as http:
            client.api_session.session = http
            client.api_session.allow("GET", PROGRESS)
            response = await client._get_request_with_logging_and_errors_raised(
                url=PROGRESS, headers=headers)
            return str((await response.json()).get("status", "")).upper()


def _vehicle_key(email, vin, provider="GENESIS"):
    import hashlib
    if provider != "GENESIS":
        email = provider.lower() + ":us:" + email.strip()
    return hashlib.sha256((email.strip().lower() + ":" + vin.upper()).encode()).hexdigest()


def _background_failure(outcome, title):
    if outcome.startswith("REJECTED:"):
        rejection = json.loads(outcome.partition(":")[2])
        return rejection.get("plain") or f"{title} was declined by Connected Services."
    return f"{title} returned {outcome}."


def _connect_background(garage, email, password, pin, vehicle_key, live=False):
    enrolled_text = garage.sign_in(email, password, pin)
    if not enrolled_text.startswith("{"):
        return None, None, enrolled_text
    enrolled = json.loads(enrolled_text).get("enrolledVehicleDetails", [])
    active = [row["vehicleDetails"] for row in enrolled
              if not cancelled_enrollment(row.get("vehicleDetails", {}))]
    registrations = [c.get("regid") for c in active]
    vins = [str(c.get("vin", "")).upper() for c in active]
    if (any(not isinstance(reg, str) or not reg.strip() for reg in registrations)
            or any(not re.fullmatch("[A-Z0-9]{17}", vin) for vin in vins)
            or len(set(registrations)) != len(active) or len(set(vins)) != len(active)):
        return None, None, "Incomplete or ambiguous enrollment."
    matches = [c for c in active if _vehicle_key(email, c.get("vin", ""), getattr(garage, "provider", "GENESIS")) == vehicle_key]
    if len(matches) != 1:
        return None, None, "Could not match vehicle."
    car = matches[0]
    if not enrollment_allows_commands(car):
        return None, None, "Vehicle enrollment inactive."
    reg = car.get("regid", "")
    vin = car.get("vin", "")
    gen = int(car.get("vehicleGeneration", 0))
    status_text = garage.status(reg, vin, gen, live=live)
    if not status_text.startswith("{"):
        return None, None, status_text
    return car, json.loads(status_text), None


def _safe_seat_codes(heat, caps):
    raw_codes = [int(c) for c in heat] if re.fullmatch("[2678]{4}", str(heat)) else [2, 2, 2, 2]
    safe_codes = []
    for idx, code in enumerate(raw_codes):
        avail = caps.get("heat", [[], [], [], []])[idx]
        if code != 2 and code in avail:
            safe_codes.append(str(code))
        elif code != 2 and avail:
            safe_codes.append(str(avail[-1]))
        else:
            safe_codes.append("2")
    return "".join(safe_codes)


def _job_stopped_during_wait(stopped, seconds):
    if stopped is None:
        time.sleep(seconds)
        return False
    for _ in range(seconds * 4):
        if stopped.get():
            return True
        time.sleep(0.25)
    return stopped.get()


def run_scheduled_climate(email, password, pin, vehicle_key, temperature, defrost,
                          rear_mirror, steering_wheel, heat, stopped=None, provider="GENESIS", device="", token=""):
    """One-shot background climate execution for armed timers, weekly schedules, and widgets."""
    garage = make_garage(provider, device, token, stopped=stopped)
    try:
        car, status_obj, err = _connect_background(garage, email, password, pin, vehicle_key, live=False)
        if stopped is not None and stopped.get():
            return json.dumps({"status": "HALTED", "message": "Job stopped before submission."})
        if err:
            return json.dumps({"status": "FAILED", "message": err})
        caps = json.loads(garage.controls())
        if not caps.get("climate"):
            return json.dumps({"status": "FAILED", "message": "Remote climate unavailable."})
        vs = status_obj.get("vehicleStatus", {})
        bat = (vs.get("evStatus") or {}).get("batteryStatus")
        outcome = garage.command(
            "START", int(temperature), bool(defrost), _safe_seat_codes(heat, caps), False,
            bool(rear_mirror) and bool(caps.get("rear_mirror", True)),
            bool(steering_wheel) and bool(caps.get("steering_wheel", True)),
        )
        if outcome != "SUBMITTED":
            return json.dumps({"status": "FAILED", "message": _background_failure(outcome, "Climate request")})
        for wait_s in (8, 10, 10, 12, 12):
            if _job_stopped_during_wait(stopped, wait_s):
                break
            prog = garage.progress("START")
            if prog == "SUCCESS":
                return json.dumps({
                    "status": "CONFIRMED",
                    "message": "Climate confirmed on vehicle.",
                    "observed": vs.get("dateTime"),
                    "battery": bat,
                    "vehicleStatus": vs,
                })
            if prog == "ERROR":
                return json.dumps({"status": "ERROR", "message": "Climate request failed. Review the preset and try one option at a time."})
            if prog in ("UNKNOWN", "HALTED"):
                break
        return json.dumps({
            "status": "SUBMITTED",
            "message": "Climate request sent.",
            "observed": vs.get("dateTime"),
            "battery": bat,
            "vehicleStatus": vs,
        })
    except Exception:
        return json.dumps({"status": "FAILED", "message": "Scheduled climate could not complete."})
    finally:
        garage.close()


def run_extended_climate(email, password, pin, vehicle_key, temperature, defrost,
                         rear_mirror, steering_wheel, heat, stopped=None, provider="GENESIS", device="", token=""):
    """Background +10m climate continuation after the first 10-minute session ends."""
    garage = make_garage(provider, device, token, stopped=stopped)
    try:
        car, status_obj, err = _connect_background(garage, email, password, pin, vehicle_key, live=True)
        if stopped is not None and stopped.get():
            return json.dumps({"status": "HALTED", "message": "Job stopped before submission."})
        if err:
            return json.dumps({"status": "FAILED", "message": err})
        vs = status_obj.get("vehicleStatus", {})
        if vs.get("ign3") is True or vs.get("engine") is True:
            return json.dumps({"status": "ABORTED_DRIVING", "message": "Vehicle is already on; extension skipped."})
        ev = vs.get("evStatus") or {}
        bat = ev.get("batteryStatus")
        if isinstance(bat, (int, float)) and bat < 20:
            return json.dumps({"status": "ABORTED_LOW_BATTERY", "message": f"Battery at {int(bat)}%; extension skipped."})
        if vs.get("airCtrlOn") is True:
            return json.dumps({"status": "STILL_RUNNING", "message": "First climate run still active; will retry once."})
        caps = json.loads(garage.controls())
        if not caps.get("climate"):
            return json.dumps({"status": "FAILED", "message": "Remote climate unavailable."})
        outcome = garage.command(
            "START", int(temperature), bool(defrost), _safe_seat_codes(heat, caps), False,
            bool(rear_mirror) and bool(caps.get("rear_mirror", True)),
            bool(steering_wheel) and bool(caps.get("steering_wheel", True)),
        )
        if outcome != "SUBMITTED":
            return json.dumps({"status": "FAILED", "message": f"Extension returned {outcome}."})
        for wait_s in (8, 10, 10, 12, 12):
            if _job_stopped_during_wait(stopped, wait_s):
                break
            prog = garage.progress("START")
            if prog == "SUCCESS":
                return json.dumps({"status": "CONFIRMED", "message": "Climate extended for 10 more minutes."})
            if prog == "ERROR":
                return json.dumps({"status": "ERROR", "message": "Vehicle did not accept extension."})
            if prog in ("UNKNOWN", "HALTED"):
                break
        return json.dumps({"status": "SUBMITTED", "message": "Climate extension sent."})
    except Exception:
        return json.dumps({"status": "FAILED", "message": "Could not extend climate."})
    finally:
        garage.close()


def run_quick_action(email, password, pin, vehicle_key, action, ac_limit=80, dc_limit=90, live=False, stopped=None, provider="GENESIS", device="", token=""):
    """Background action runner for Widgets, Notification actions, Trip Boost revert, and Guards."""
    garage = make_garage(provider, device, token, stopped=stopped)
    try:
        car, status_obj, err = _connect_background(garage, email, password, pin, vehicle_key, live=bool(live))
        if stopped is not None and stopped.get():
            return json.dumps({"status": "HALTED", "message": "Job stopped before submission."})
        if err:
            return json.dumps({"status": "FAILED", "message": err})
        vs = status_obj.get("vehicleStatus", {})
        if action == "STATUS_CHECK":
            return json.dumps({
                "status": "OK",
                "vehicleName": f"{car.get('modelCode', 'Genesis')} · ••••{str(car.get('vin', ''))[-4:]}",
                "vehicleStatus": vs,
            })
        if action == "CHARGE_LIMIT":
            outcome = garage.set_charge_limits(int(ac_limit), int(dc_limit))
            prog_key = "CHARGE_LIMIT"
        elif action in ("LOCK", "STOP", "CHARGE_START", "CHARGE_STOP"):
            outcome = garage.command(action, 72, False, "2222", False)
            prog_key = action
        else:
            return json.dumps({"status": "BLOCKED", "message": "Unsupported background action."})

        if outcome != "SUBMITTED":
            return json.dumps({"status": "FAILED", "message": _background_failure(outcome, "Action")})
        for wait_s in (8, 10, 10, 12, 12):
            if _job_stopped_during_wait(stopped, wait_s):
                break
            prog = garage.progress(prog_key)
            if prog == "SUCCESS":
                return json.dumps({
                    "status": "CONFIRMED",
                    "message": "Command confirmed.",
                    "vehicleStatus": vs,
                })
            if prog == "ERROR":
                return json.dumps({"status": "ERROR", "message": "The command failed. Connected Services gave no specific reason."})
            if prog in ("UNKNOWN", "HALTED"):
                break
        return json.dumps({"status": "SUBMITTED", "message": "Command sent.", "vehicleStatus": vs})
    except Exception:
        return json.dumps({"status": "FAILED", "message": "Background action could not complete."})
    finally:
        garage.close()

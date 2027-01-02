"""US account adapters. Provider selection is explicit and independent of display make."""
import json
from datetime import datetime
import re
import time
from kia_hyundai_api.const import API_URL_BASE
from kia_hyundai_api.us_hyundai import UsHyundai
from kia_hyundai_api.us_kia import UsKia
from owner_api import (Garage, Once, PhoneClient, Stop, capabilities, session, _parse_odometer,
                       _explicit_yes, VALID_CHARGE_LIMITS, enrollment_allows_commands)


class HyundaiClient(UsHyundai):
    get_ssl_context = PhoneClient.get_ssl_context

    async def _get_request_with_logging_and_errors_raised(self, url, headers=None):
        response = await super()._get_request_with_logging_and_errors_raised(url=url, headers=headers)
        if "/enrollment/details/" in url and not hasattr(self, "_enrollment_details_cache"):
            self._enrollment_details_cache = await response.json()
        return response


class KiaClient(UsKia):
    get_ssl_context = PhoneClient.get_ssl_context

    def _is_token_valid(self):
        return bool(self.session_id)


class KiaTransport(Once):
    """Only the current explicit operation may use the network, including on session expiry."""
    def __init__(self, http, cancelled):
        super().__init__(http, "", cancelled)
        self.steps = []
        self.expect("POST", "prof/authUser")

    def expect(self, method, path):
        if self.steps:
            raise Stop("Previous request incomplete.")
        self.steps.append((method, API_URL_BASE + path))

    async def send(self, method, **kwargs):
        response = await super().send(method, **kwargs)
        data = await response.json()
        if data.get("status", {}).get("statusCode") != 0:
            raise Stop("Kia Connect declined the request. Check your account.")
        if kwargs["url"] == API_URL_BASE + "cmm/gts":
            payload = data.get("payload")
            if not isinstance(payload, dict) or not payload or any(type(v) is not int for v in payload.values()):
                raise Stop("Kia command status unavailable.")
        if kwargs["url"] == API_URL_BASE + "cmm/gvi":
            if len(data["payload"]["vehicleInfoList"]) != 1:
                raise Stop("Ambiguous Kia status.")
        return response


def drivetrain(value):
    return {"E": "EV", "EV": "EV", "BEV": "EV", "P": "PHEV", "PHEV": "PHEV",
            "H": "HEV", "HEV": "HEV", "HYBRID": "HEV", "N": "GAS",
            "GAS": "GAS", "ICE": "GAS", "GASOLINE": "GAS", "DIESEL": "DIESEL"
            }.get(str(value).upper(), "UNKNOWN")


def brand_features(row, provider):
    drive = drivetrain(row.get("evStatus"))
    # Use only enrollment evidence; an owner's equipment choices cannot grant commands.
    caps = capabilities(row)
    electric = drive == "EV"
    plug = electric or drive == "PHEV"
    supported = bool(row.get("regid") and row.get("vin")) and enrollment_allows_commands(row)
    lock = supported and str(row.get("remoteLock", "Y" if provider == "HYUNDAI" else "")).upper() in ("Y", "YES", "TRUE", "1")
    climate = supported and str(row.get("fatcAvailable", "")).upper() in ("Y", "YES", "TRUE", "1")
    # The pinned Hyundai client only implements EV charging, not PHEV charging.
    charging = supported and (electric or (provider == "KIA" and plug))
    def allowed(*keys):
        # A negative service flag wins over an otherwise available provider route.
        return all(str(row.get(k)).strip().upper() not in ("N", "NO", "0", "FALSE") for k in keys)

    camera = supported and allowed("surroundView", "svmCapable") and any(
        _explicit_yes(row.get(k)) for k in ("surroundView", "svmCapable"))
    charging = charging and allowed("remoteCharge")
    caps.update(location=supported and allowed("findMyCar", "vehicleLocator"), camera=camera,
                lights=supported and provider == "HYUNDAI" and allowed("lightsOnly"),
                horn_lights=supported and provider == "HYUNDAI" and allowed("hornAndLights"),
                supported=supported, locks=lock, ev=electric, powertrain=drive, climate=climate and drive != "UNKNOWN",
                charging=charging, limits=charging and electric and allowed("chargeLimit"), provider=provider,
                heat=caps["enrolled_heat"] if climate and provider == "HYUNDAI" and
                (not electric or caps["generation"] >= 3) else [[], [], [], []])
    extras = caps["climate"] and provider == "HYUNDAI"
    caps.update(steering_wheel=extras and _explicit_yes(row.get("steeringWheelHeatCapable")),
                rear_mirror=extras and any(_explicit_yes(row.get(key)) for key in
                                           ("rearWindowHeatCapable", "sideMirrorHeatCapable")))
    return caps


class BrandGarage(Garage):
    client_type = HyundaiClient

    def __init__(self, provider, device, token, otp, stopped):
        if provider not in ("KIA", "HYUNDAI"):
            raise ValueError("Unknown connected service")
        super().__init__(stopped)
        self.provider = provider
        self.device, self.token, self.otp = device, token, otp
        self.rows = {}
        self.code_requested = False

    def close(self):
        self.rows.clear()
        self.token = self.otp = None
        super().close()

    def features(self, details):
        return brand_features(details, self.provider)

    def connection(self):
        return json.dumps({"device": self.device or "", "token": self.token or ""})

    async def _connect(self, email, password, pin):
        if self.provider == "HYUNDAI":
            return await super()._connect(email, password, pin)
        if not re.fullmatch(r"[a-zA-Z0-9_.+-]+@[a-zA-Z0-9.-]+", email) or not password:
            raise Stop("Check the email address and password.")
        async with session() as http:
            transport = KiaTransport(http, self.cancelled)

            async def verify(ctx):
                if self.cancelled.is_set() or self.otp is None or self.code_requested:
                    raise Stop("Kia verification required. Reconnect this account.")
                if ctx["stage"] == "choose_destination":
                    choices = [key for key, flag in (("SMS", "hasPhone"), ("EMAIL", "hasEmail")) if ctx.get(flag)]
                    if not choices:
                        raise Stop("No Kia verification destination available.")
                    dest = self.otp.apply(",".join(choices))
                    if dest not in choices:
                        raise Stop("Verification cancelled.")
                    transport.expect("POST", "cmm/sendOTP")
                    return {"notify_type": dest}
                self.code_requested = True
                code = self.otp.apply("CODE")
                if not re.fullmatch("[0-9]{4,10}", code):
                    raise Stop("Verification cancelled.")
                transport.expect("POST", "cmm/verifyOTP")
                transport.steps.append(("POST", API_URL_BASE + "prof/authUser"))
                return {"otp_code": code}

            client = KiaClient(email, password, verify, device_id=self.device or None,
                               refresh_token=self.token or None, client_session=transport)
            try:
                await client.login()
            finally:
                client.password = self.otp = None
            self.device, self.token = client.device_id, client.refresh_token
            self.stage = "enrollment"
            transport.expect("GET", "ownr/gvl")
            await client.get_vehicles()
            entries = []
            keys = set()
            vins = set()
            for vehicle in client.vehicles:
                reg = vehicle["vehicleIdentifier"]
                vin = vehicle.get("vin") or vehicle.get("VIN")
                key = vehicle.get("vehicleKey")
                if (not isinstance(reg, str) or not reg.strip() or not isinstance(key, str) or not key.strip()
                        or not isinstance(vin, str) or not re.fullmatch("[a-zA-Z0-9]{17}", vin)
                        or vehicle.get("VIN", vin) != vin or reg in self.rows or key in keys or vin.upper() in vins):
                    raise Stop("Incomplete or ambiguous Kia enrollment.")
                keys.add(key)
                vins.add(vin.upper())
                row = dict(regid=reg, vin=vin, vehicleGeneration=1, modelCode=vehicle.get("modelName") or
                           vehicle.get("modelCode") or "Kia", modelYear=vehicle.get("modelYear"),
                           evStatus=vehicle.get("engineType") or vehicle.get("evStatus"),
                           enrollmentStatus=vehicle.get("enrollmentStatus"), fatcAvailable=vehicle.get("fatcAvailable"),
                           remoteLock=vehicle.get("remoteLock"))
                self.rows[reg] = row
                self.options[reg] = self.features(row)
                entries.append({"vehicleDetails": row})
            self.client = client
            self.stage = "selection"
            self.expires = time.monotonic() + 180
            return json.dumps({"enrolledVehicleDetails": entries})

    async def _read(self, registration, vin, generation, live):
        if self.provider == "HYUNDAI":
            return await super()._read(registration, vin, generation, live)
        # Status feature overrides apply only to the current report.
        row = dict(self.rows[registration])
        if (row["vin"], row["vehicleGeneration"]) != (vin, generation):
            raise Stop("Vehicle identity mismatch.")
        client = self.client
        async with session(timeout=45 if live else 25) as http:
            transport = client.api_session
            transport.session = http
            if live:
                transport.expect("POST", "rems/rvs")
                await client.request_vehicle_data_sync(registration)
            transport.expect("POST", "cmm/gvi")
            data = await client.get_cached_vehicle_status(registration)
            config = data.get("vehicleConfig") or {}
            last = data["lastVehicleInfo"]
            state = last["vehicleStatusRpt"]["vehicleStatus"]
            location = last.get("location") or {}
            if not isinstance(location, dict):
                location = {}
            detail = (config.get("vehicleDetail") or {}).get("vehicle") or {}
            expected_key = next(v["vehicleKey"] for v in client.vehicles if v["vehicleIdentifier"] == registration)
            for part in (data, config, detail, last, last["vehicleStatusRpt"], state, location):
                if (part.get("vin", vin) != vin or part.get("VIN", vin) != vin
                        or part.get("vehicleIdentifier", registration) != registration
                        or part.get("vehicleKey", expected_key) != expected_key):
                    raise Stop("Vehicle identity mismatch.")
            # Kia returns GPS beside the report, not within vehicleStatus.
            state = dict(state, vehicleLocation=location)
            if config.get("engineType"):
                row["evStatus"] = config["engineType"]
            features = config.get("vehicleFeature") or {}
            location_features = features.get("locationFeature") or {}
            for field in ("surroundView", "findMyCar", "vehicleLocator"):
                if field in location_features:
                    row[field] = location_features[field]
            remote = features.get("remoteFeature") or {}
            for field in ("remoteCharge", "chargeLimit"):
                if field in remote:
                    row[field] = remote[field]
            if "lock" in remote:
                row["remoteLock"] = remote["lock"]
            if "start" in remote:
                row["fatcAvailable"] = remote["start"]
            if config.get("fatcAvailable") is not None and "start" not in remote:
                row["fatcAvailable"] = config["fatcAvailable"]
            self.options[registration] = self.features(row)
            ev = state.get("evStatus")
            if isinstance(ev, dict) and isinstance(ev.get("targetSOC"), list):
                state["evStatus"] = dict(ev, reservChargeInfos={"targetSOClist": ev["targetSOC"]})
                # A readable target alone does not authorize writes. The Kia setter sends both.
                caps = self.options[registration]
                if caps["powertrain"] == "PHEV" and caps["charging"] and _explicit_yes(remote.get("chargeLimit")):
                    targets = ev["targetSOC"]
                    caps["limits"] = (len(targets) == 2 and all(
                        isinstance(t, dict) and type(t.get("plugType")) is int
                        and type(t.get("targetSOClevel")) is int and t["targetSOClevel"] in VALID_CHARGE_LIMITS
                        for t in targets) and {t["plugType"] for t in targets} == {0, 1})
            if "dte" not in state and isinstance(state.get("distanceToEmpty"), dict):
                state["dte"] = state["distanceToEmpty"]
            stamp = state.get("dateTime")
            if isinstance(stamp, dict):
                utc = str(stamp.get("utc", ""))
                state["dateTime"] = None
                if re.fullmatch(r"[0-9]{14}", utc):
                    try:
                        state["dateTime"] = datetime.strptime(utc, "%Y%m%d%H%M%S").isoformat() + "Z"
                    except ValueError:
                        pass
            self.options[registration].update(dict.fromkeys(self.denied_features, False))
            mileage = _parse_odometer(detail.get("mileage"))
            if mileage is not None:
                self.odometers[registration] = mileage
            odo = last.get("odometer", {})
            if isinstance(odo, dict) and odo.get("unit") == 3:
                self.odometers[registration] = _parse_odometer(odo.get("value"))
            kept = {k: state.get(k) for k in ("dateTime", "doorLock", "airCtrlOn", "defrost",
                    "steerWheelHeat", "sideMirrorHeat", "sideBackWindowHeat", "transCond", "fuelLevel",
                    "trunkOpen", "hoodOpen", "washerFluidStatus", "breakOilStatus", "smartKeyBatteryWarning")}
            return self._filtered_status(state, kept, registration)

    def _route_for(self, action, is_ev):
        if action in ("LOCK", "UNLOCK") and not self.options[self.bound[0]].get("locks"):
            return None
        if self.tracking:
            return None
        return super()._route_for(action, is_ev)

    async def _locate(self):
        if not self.options[self.bound[0]]["location"] or self.tracking:
            return None
        if self.provider == "HYUNDAI":
            return await super()._locate()
        # Sync requests a refresh but cannot guarantee a new GPS fix.
        report = json.loads(await self._read(*self.bound, live=True))
        return report["vehicleStatus"].get("vehicleLocation")

    def _camera_allowed(self):
        return self.bound and not self.tracking and self.options[self.bound[0]]["camera"]

    def svm_details(self, authenticated=False):
        if not self._camera_allowed():
            return '{"status":"UNAVAILABLE"}'
        return super().svm_details(authenticated)

    def svm_capture(self, authenticated=False):
        if not self._camera_allowed():
            return '{"status":"UNAVAILABLE"}'
        return super().svm_capture(authenticated)

    async def _kia_camera(self, operation, body):
        reg, vin, _ = self.bound
        if self.rows[reg]["vin"] != vin or operation not in ("req", "inquire", "info"):
            raise Stop("Invalid camera request.")
        key = await self.client.find_vehicle_key(vehicle_id=reg)
        path = "lbs/svm/" + operation
        async with session(timeout=35) as http:
            transport = self.client.api_session
            transport.session = http
            transport.expect("POST", path)
            response = await self.client._post_request_with_logging_and_errors_raised(
                vehicle_key=key, url=API_URL_BASE + path, json_body=body)
            data = await response.json()
            if data["status"].get("errorCode", 0) not in (0, "0"):
                raise Stop("Kia declined the camera request.")
            payload = data.get("payload") or {}
            entries = payload.get("svmInfos", [])
            for part in (payload, *entries):
                if (part.get("vin", vin) != vin or part.get("VIN", vin) != vin
                        or part.get("vehicleKey", key) != key or part.get("vehicleIdentifier", reg) != reg):
                    raise Stop("Camera vehicle identity mismatch.")
            return entries

    async def _svm_capture(self):
        if self.provider == "HYUNDAI":
            return await super()._svm_capture()
        await self._kia_camera("req", {})
        return None

    async def _svm_details(self):
        if self.provider == "HYUNDAI":
            return await super()._svm_details()
        entries = await self._kia_camera("inquire", {})
        if not entries:
            return {"status": "EMPTY", "message": "No saved Surround View images."}

        def stamp(entry):
            return str(((entry.get("location") or {}).get("syncDate") or {}).get("utc") or "")

        latest = max(entries, key=stamp)
        image_id = latest.get("svmId")
        if type(image_id) not in (str, int) or not str(image_id).strip():
            return {"status": "UNAVAILABLE"}
        details = await self._kia_camera("info", {"svmId": image_id})
        if len(details) != 1 or details[0].get("svmId", image_id) != image_id:
            return {"status": "UNAVAILABLE"}
        detail = details[0]
        image = detail.get("image")
        if not isinstance(image, str) or not image:
            return {"status": "UNAVAILABLE"}
        return {"status": "OK", "capturedAt": stamp(detail) or stamp(latest),
                "imageBase64": image, "imageSizes": detail.get("imageSize") or [],
                "validAngleOfView": detail.get("validAngleofView") or []}

    async def _send(self, action, route, body):
        if self.provider == "HYUNDAI":
            if action == "START" and not self.options[self.bound[0]]["ev"]:
                body["airTemp"]["value"] = int(body["airTemp"]["value"])
                body.pop("username", None)
                body.pop("vin", None)
            return await super()._send(action, route, body)
        client = self.client
        reg, vin, _ = self.bound
        if self.rows[reg]["vin"] != vin or client.last_action or self.tracking:
            raise Stop("Check the last request before sending another.")
        method, path, call = {
            "LOCK": ("GET", "rems/door/lock", client.lock),
            "UNLOCK": ("GET", "rems/door/unlock", client.unlock),
            "START": ("POST", "rems/start", client.start_climate),
            "STOP": ("GET", "rems/stop", client.stop_climate),
            "CHARGE_START": ("POST", "evc/charge", client.start_charge),
            "CHARGE_STOP": ("GET", "evc/cancel", client.stop_charge),
            "CHARGE_LIMIT": ("POST", "evc/sts", client.set_charge_limits),
        }[action]
        args = {}
        if action == "START":
            args = dict(set_temp=int(body["airTemp"]["value"]), defrost=body["defrost"], climate=True, heating=False)
        if action == "CHARGE_LIMIT":
            dc, ac = body["targetSOClist"]
            args = dict(ac_limit=ac["targetSOClevel"], dc_limit=dc["targetSOClevel"])
        async with session() as http:
            client.api_session.session = http
            client.api_session.expect(method, path)
            await call(vehicle_id=reg, **args)
            self.tracking[action] = client.last_action["xid"]

    async def _progress(self, tid, action=None):
        if self.provider == "HYUNDAI":
            return await super()._progress(tid, action)
        client = self.client
        async with session(timeout=10) as http:
            client.api_session.session = http
            if not client.last_action or client.last_action.get("xid") != tid:
                return "UNKNOWN"
            client.api_session.expect("POST", "cmm/gts")
            return "SUCCESS" if await client.check_last_action_finished(self.bound[0]) else "PENDING"

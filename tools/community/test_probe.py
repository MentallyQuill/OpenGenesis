import json
import ssl
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.append(str(ROOT / ".tools/ha-usa/custom_components/ha_kia_hyundai"))
sys.path.append(str(ROOT / "owner/src/main/python"))
import owner_api

VIN = "DEMO0000000001234"
CAR = {"regid": "fake-reg", "vin": VIN, "modelCode": "GV70 EV", "vehicleGeneration": "2"}
LOGIN = {"access_token": "fake-token", "expires_in": 3600}
GARAGE = {"enrolledVehicleDetails": [{"vehicleDetails": CAR}]}
STATUS = json.loads((ROOT / "core/src/test/resources/us-ev.json").read_text())


class Response:
    def __init__(self, value, headers=None):
        self.status = value if isinstance(value, int) else 200
        self.value = value
        self.headers = {"Content-Type": "application/json"}
        if headers:
            self.headers.update(headers)

    def close(self):
        pass

    async def text(self):
        return json.dumps(self.value)

    async def json(self):
        return self.value


class Transport:
    def __init__(self, *values, refresh="false"):
        self.refresh = refresh
        self.values = iter(values)
        self.calls = []

    async def __aenter__(self):
        return self

    async def __aexit__(self, *exc):
        pass

    async def request(self, method, url, **kwargs):
        assert kwargs["allow_redirects"] is False and kwargs["ssl"].check_hostname and kwargs["ssl"].verify_mode == ssl.CERT_REQUIRED
        assert kwargs["headers"]["brandIndicator"] == "G"
        if len(self.calls) == 2:
            assert kwargs["headers"]["vin"] == VIN
            assert kwargs["headers"]["REFRESH" if self.refresh == "true" else "refresh"] == self.refresh
        self.last = (url, kwargs)
        self.calls.append(method)
        item = next(self.values)
        if isinstance(item, Exception):
            raise item
        return item if isinstance(item, Response) else Response(item)


class PhoneTest(unittest.TestCase):
    def setUp(self):
        self.enterContext(patch("aiohttp.TCPConnector.connect", side_effect=AssertionError("Network forbidden")))
        self.garage = owner_api.Garage()

    def test_startup_needs_no_network(self):
        self.assertTrue(owner_api.preflight())

    def login(self, *responses):
        self.http = Transport(*responses)
        self.enterContext(patch("owner_api.session", return_value=self.http))
        return self.garage.sign_in("test@example.invalid", "fake-password", "0000")

    def read(self):
        return self.garage.status("fake-reg", VIN, 2)

    def test_background_exact_vehicle_even_with_duplicate_suffix(self):
        other = dict(CAR, vin="OTHER000000001234", regid="other")
        fleet = {"enrolledVehicleDetails": [{"vehicleDetails": other}, {"vehicleDetails": CAR}]}
        email = "test@example.invalid"
        for key in ("1234", "", owner_api._vehicle_key("other@example.invalid", VIN)):
            transport = Transport(LOGIN, fleet)
            with patch("owner_api.session", return_value=transport):
                result = json.loads(owner_api.run_quick_action(email, "fake", "0000", key, "LOCK"))
                self.assertEqual(result["status"], "FAILED")
                self.assertEqual(transport.calls, ["POST", "GET"])
        transport = Transport(LOGIN, fleet, STATUS)
        with patch("owner_api.session", return_value=transport):
            result = json.loads(owner_api.run_quick_action(email, "fake", "0000",
                owner_api._vehicle_key(email, VIN), "STATUS_CHECK"))
            self.assertEqual(result["status"], "OK")
            self.assertEqual(transport.last[1]["headers"]["vin"], VIN)

    def test_stopped_job_cannot_submit_after_status_read(self):
        email = "test@example.invalid"
        key = owner_api._vehicle_key(email, VIN)
        for runner, args in (
                (owner_api.run_quick_action, ("LOCK",)),
                (owner_api.run_quick_action, ("CHARGE_LIMIT",)),
                (owner_api.run_scheduled_climate, (72, False, False, False, "2222")),
                (owner_api.run_extended_climate, (72, False, False, False, "2222"))):
            transport = Transport(LOGIN, GARAGE, STATUS,
                                  refresh="true" if runner is owner_api.run_extended_climate else "false")
            class Stopped:
                def get(self):
                    return len(transport.calls) >= 3
            with self.subTest(runner=runner.__name__, args=args), patch("owner_api.session", return_value=transport):
                result = json.loads(runner(email, "fake", "0000", key, *args, stopped=Stopped()))
                self.assertEqual(result["status"], "HALTED")
                self.assertEqual(transport.calls, ["POST", "GET", "GET"])

    def test_job_stopped_while_waiting_keeps_submission_unconfirmed(self):
        class Stopped:
            value = False
            def get(self):
                return self.value
        flag = Stopped()
        with patch("owner_api.Garage") as garage, \
                patch("owner_api._connect_background", return_value=(CAR, STATUS, None)), \
                patch("owner_api.time.sleep", side_effect=lambda _: setattr(flag, "value", True)):
            client = garage.return_value
            client.command.return_value = "SUBMITTED"
            result = json.loads(owner_api.run_quick_action(
                "test@example.invalid", "fake", "0000", "fake-key", "LOCK", stopped=flag))
            self.assertEqual(result["status"], "SUBMITTED")
            client.command.assert_called_once()
            client.progress.assert_not_called()
            client.close.assert_called_once()

    def test_background_poll_interruption_is_not_rejection(self):
        email = "test@example.invalid"
        for progress, expected in (("HALTED", "SUBMITTED"), ("ERROR", "ERROR")):
            with self.subTest(progress=progress), patch("owner_api.Garage") as garage, \
                    patch("owner_api._connect_background", return_value=(CAR, STATUS, None)), \
                    patch("owner_api.time.sleep"):
                client = garage.return_value
                client.command.return_value = "SUBMITTED"
                client.progress.return_value = progress
                result = json.loads(owner_api.run_quick_action(
                    email, "fake", "0000", owner_api._vehicle_key(email, VIN), "LOCK"))
                self.assertEqual(result["status"], expected)
                client.command.assert_called_once()
                client.progress.assert_called_once_with("LOCK")

    def test_round_trip(self):
        enrollment = json.loads(self.login(LOGIN, GARAGE, STATUS))
        self.assertEqual(enrollment["enrolledVehicleDetails"][0]["vehicleDetails"]["vin"], VIN)
        self.assertIsNone(self.garage.client.password)
        self.assertIsNone(self.garage.client.refresh_token)
        result = self.read()
        self.assertEqual(self.http.calls, ["POST", "GET", "GET"])
        self.assertEqual(json.loads(result)["vehicleStatus"]["evStatus"]["batteryStatus"], 70)
        for term in ("private", "vehicleLocation", VIN, "fake-token", "fake-password"):
            self.assertNotIn(term, result)
        self.garage.close()
        self.assertIsNone(self.garage.client)
        self.assertEqual(self.read(), "Session expired.")
        self.assertEqual(len(self.http.calls), 3)

    def test_cancel(self):
        self.login(LOGIN, GARAGE)
        self.garage.close()
        self.assertEqual(self.read(), "Session expired.")
        self.assertEqual(len(self.http.calls), 2)

    def test_auth_errors(self):
        for status in (302, 401, 403, 429):
            self.garage = owner_api.Garage()
            self.assertFalse(self.login(status).startswith("{"))
            self.assertEqual(self.http.calls, ["POST"])
            self.assertIsNone(self.garage.client)

    def test_no_wake(self):
        self.login(LOGIN, GARAGE, 502)
        self.assertIn("502", self.read())
        self.assertEqual(len(self.http.calls), 3)

    def test_wrong_vehicle(self):
        self.login(LOGIN, GARAGE)
        self.assertIn("mismatch", self.garage.status("incorrect", VIN, 2))
        self.assertEqual(len(self.http.calls), 2)

    def test_no_cross_vehicle_response(self):
        self.login(LOGIN, GARAGE, {"vehicleStatus": {"vin": "wrong"}})
        self.assertIn("mismatch", self.read())

    def test_challenge(self):
        self.assertIn("verification", self.login({"verificationRequired": True}))
        self.assertEqual(self.http.calls, ["POST"])

    def test_expired_session(self):
        self.login(LOGIN, GARAGE)
        self.garage.expires = 0
        self.assertIn("expired", self.read())
        self.assertEqual(len(self.http.calls), 2)

    def test_embedded_errors(self):
        self.assertIn("error", self.login(LOGIN, {"errorCode": "IDM_PIN_607"}))
        self.assertEqual(self.http.calls, ["POST", "GET"])

    def test_no_replay(self):
        class Retry(Transport):
            async def request(self, method, url, **kwargs):
                once, = kwargs["middlewares"]
                async def send(request):
                    self.calls.append(method)
                await once(None, send)
                await once(None, send)
        transport = Retry()
        with patch("owner_api.session", return_value=transport):
            result = self.garage.sign_in("test@example.invalid", "fake-password", "0000")
        self.assertIn("replay", result)
        self.assertEqual(transport.calls, ["POST"])

    def connect_vehicle(self, *results, **overrides):
        details = dict(CAR, evStatus="E", fatcAvailable="Y", seatConfigurations={"seatConfigs": [
            {"seatLocationID": 1, "heatingCapable": "YES", "supportedLevels": "2,6,7,8,3,4,5"},
            {"seatLocationID": "2", "heatingCapable": "YES", "supportedLevels": "2,6,8"},
            {"seatLocationID": 3, "heatingCapable": "NO", "supportedLevels": "2,6,7,8"},
        ]})
        details.update(overrides)
        self.login(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": details}]}, STATUS, *results)
        self.assertIn("vehicleStatus", self.garage.status("fake-reg", VIN, int(details["vehicleGeneration"])))

    def test_ev_heat_levels_and_defrost(self):
        self.connect_vehicle({}, {}, vehicleGeneration="3")
        self.assertEqual(json.loads(self.garage.controls())["heat"], [[6, 7, 8], [6, 8], [], []])
        self.assertEqual(self.garage.command("START", 74, True, "8622", False), "SUBMITTED")
        url, args = self.http.last
        self.assertTrue(url.endswith("/evc/fatc/start"))
        self.assertEqual(args["headers"]["gen"], "3")
        self.assertEqual(args["headers"]["vin"], VIN)
        self.assertEqual(args["json"]["airTemp"], {"value": "74", "unit": 1})
        self.assertTrue(args["json"]["defrost"])
        self.assertEqual(args["json"]["seatHeaterVentInfo"],
            {"drvSeatHeatState": 8, "astSeatHeatState": 6, "rlSeatHeatState": 2, "rrSeatHeatState": 2})
        self.assertEqual(self.garage.command("START", 74, True, "8622", False), "BLOCKED")
        self.assertEqual(self.garage.command("STOP", 74, False, "2222", False), "SUBMITTED")
        self.assertTrue(self.http.last[0].endswith("/evc/fatc/stop"))
        self.assertEqual(self.http.last[1]["json"], {})
        self.assertEqual(len(self.http.calls), 5)

    def test_gen2_gates_normal_seat_heat_and_preserves_session_on_rejection(self):
        self.connect_vehicle(
            Response({"errorCode": "5031", "errorMessage": f"Invalid param for {VIN}"}),
            {},
            seatConfigurations=None,
        )
        caps = json.loads(self.garage.controls())
        self.assertEqual(caps["heat"], [[], [], [], []])
        self.assertEqual(self.garage.command("START", 72, False, "8222", False), "BLOCKED")
        out = self.garage.command("START", 72, False, "2222", False)
        self.assertTrue(out.startswith("REJECTED:"))
        detail = json.loads(out.removeprefix("REJECTED:"))
        self.assertEqual(detail["code"], "5031")
        self.assertNotIn(VIN, detail["message"])
        self.assertTrue(self.garage.alive())
        self.assertEqual(self.garage.command("START", 72, False, "2222", False), "SUBMITTED")

    def test_gv60_and_gv70_gas_multi_vehicle_support(self):
        # GV60 EV
        self.connect_vehicle({}, {}, modelCode="GV60", evStatus="E", vehicleGeneration="3")
        caps = json.loads(self.garage.controls())
        self.assertTrue(caps["supported"] and caps["ev"] and caps["charging"])
        self.assertEqual(self.garage.command("CHARGE_START", 72, False, "2222", False), "SUBMITTED")
        self.assertTrue(self.http.last[0].endswith("/evc/charge/start"))
        self.assertEqual(self.garage.set_charge_limits(80, 90), "SUBMITTED")
        self.assertTrue(self.http.last[0].endswith("/evc/charge/targetsoc/set"))
        self.assertEqual(self.http.last[1]["json"]["targetSOClist"],
                         [{"plugType": 0, "targetSOClevel": 90}, {"plugType": 1, "targetSOClevel": 80}])

        # GV70 Gas (ICE) routes to rcs/rsc/start & stop, blocks EV charging
        self.garage = owner_api.Garage()
        self.connect_vehicle({}, {}, modelCode="GV70", evStatus="N", vehicleGeneration="2")
        ice_caps = json.loads(self.garage.controls())
        self.assertTrue(ice_caps["supported"] and not ice_caps["ev"] and not ice_caps["charging"])
        self.assertEqual(self.garage.command("CHARGE_START", 72, False, "2222", False), "BLOCKED")
        self.assertEqual(self.garage.set_charge_limits(80, 90), "BLOCKED")
        self.assertEqual(self.garage.command("START", 76, True, "8222", False), "SUBMITTED")
        self.assertTrue(self.http.last[0].endswith("/rcs/rsc/start"))
        self.assertEqual(self.http.last[1]["json"]["Ims"], 0)
        self.assertEqual(self.http.last[1]["json"]["igniOnDuration"], 10)
        self.assertEqual(self.garage.command("STOP", 76, False, "2222", False), "SUBMITTED")
        self.assertTrue(self.http.last[0].endswith("/rcs/rsc/stop"))

    def test_all_genesis_lineup_models_supported(self):
        for code, ev_flag in (
            ("GV70 EV", "E"),
            ("GV60", "E"),
            ("G80 EV", "E"),
            ("GV70", "N"),
            ("GV80", "N"),
            ("GV80 COUPE", "N"),
            ("G70", "N"),
            ("G80", "N"),
            ("G90", "N"),
        ):
            self.garage = owner_api.Garage()
            self.connect_vehicle({}, modelCode=code, evStatus=ev_flag, vehicleGeneration="2")
            caps = json.loads(self.garage.controls())
            self.assertTrue(caps["supported"], f"{code} should be supported")
            self.assertEqual(caps["ev"], ev_flag == "E")
            self.assertEqual(self.garage.command("LOCK", 72, False, "2222", False), "SUBMITTED")

    def test_lights_and_horn_lights_commands_and_poll_service_type(self):
        self.connect_vehicle(
            Response({}, headers={"tmsTid": "tid-light"}),
            {"status": "SUCCESS"},
            Response({}, headers={"tmsTid": "tid-horn"}),
            {"status": "SUCCESS"},
        )
        self.assertEqual(self.garage.command("LIGHTS", 72, False, "2222", False), "SUBMITTED")
        url, args = self.http.last
        self.assertTrue(url.endswith("/rcs/rhl/light"))
        self.assertEqual(args["json"], {"userName": "test@example.invalid", "vin": VIN})
        self.assertEqual(self.garage.progress("LIGHTS"), "SUCCESS")
        self.assertEqual(self.http.last[1]["headers"]["service_type"], "LIGHTS_ONLY")

        self.assertEqual(self.garage.command("HORN_LIGHTS", 72, False, "2222", False), "SUBMITTED")
        url, args = self.http.last
        self.assertTrue(url.endswith("/rcs/rhl/hnl"))
        self.assertEqual(args["json"], {"userName": "test@example.invalid", "vin": VIN})
        self.assertEqual(self.garage.progress("HORN_LIGHTS"), "SUCCESS")
        self.assertEqual(self.http.last[1]["headers"]["service_type"], "HORN_AND_LIGHTS")

    def test_unsupported_model_is_read_only(self):
        self.connect_vehicle(modelCode="UNKNOWN_NON_GENESIS", evStatus="N")
        for name in ("START", "STOP", "LOCK", "UNLOCK", "CHARGE_START", "CHARGE_STOP", "LIGHTS", "HORN_LIGHTS"):
            self.assertEqual(self.garage.command(name, 72, False, "2222", True), "BLOCKED")
        self.assertEqual(len(self.http.calls), 3)

    def test_charge_limit_timeout_cannot_confirm_with_previous_transaction(self):
        self.connect_vehicle(Response({}, headers={"tmsTid": "old"}), 502, {"status": "SUCCESS"}, TimeoutError())
        self.assertEqual(self.garage.set_charge_limits(80, 90), "SUBMITTED")
        self.assertEqual(self.garage.progress("CHARGE_LIMIT", True), "INTERRUPTED")
        self.assertEqual(self.garage.set_charge_limits(90, 90), "BLOCKED")
        self.assertEqual(self.http.calls[3:], ["POST", "GET"])
        self.assertEqual(self.garage.progress("CHARGE_LIMIT", True), "SUCCESS")
        self.assertEqual(self.garage.set_charge_limits(90, 90), "UNKNOWN")
        self.assertEqual(self.garage.progress("CHARGE_LIMIT", True), "UNKNOWN")
        self.assertEqual(self.http.calls[3:], ["POST", "GET", "GET", "POST"])

    def test_charging_controls_and_validation(self):
        self.connect_vehicle({}, {}, {})
        self.assertEqual(self.garage.set_charge_limits(75, 90), "BLOCKED")
        self.assertEqual(self.garage.set_charge_limits(100, 90), "SUBMITTED")
        self.assertEqual(self.garage.command("CHARGE_START", 72, False, "2222", False), "SUBMITTED")
        self.assertEqual(self.garage.command("CHARGE_START", 72, False, "2222", False), "BLOCKED")
        self.assertEqual(self.garage.command("CHARGE_STOP", 72, False, "2222", False), "SUBMITTED")
        self.assertTrue(self.http.last[0].endswith("/evc/charge/stop"))

    def test_explicit_locate_and_pin_safety(self):
        self.connect_vehicle({"coord": {"lat": 37.7749, "lon": -122.4194}})
        # _read never invoked findMyCar
        self.assertEqual(len(self.http.calls), 3)
        self.assertEqual(json.loads(self.garage.locate())["status"], "BLOCKED")
        self.assertEqual(len(self.http.calls), 3)
        res = json.loads(self.garage.locate(True))
        self.assertEqual(res["status"], "OK")
        self.assertAlmostEqual(res["lat"], 37.7749)
        self.assertAlmostEqual(res["lon"], -122.4194)
        self.assertTrue(self.http.last[0].endswith("/rcs/rfc/findMyCar"))

        # PIN refusal halts immediately
        self.garage = owner_api.Garage()
        self.connect_vehicle(Response({"errorCode": "IDM_PIN_607", "errorMessage": "Invalid PIN"}))
        halted = json.loads(self.garage.locate(True))
        self.assertEqual(halted["status"], "HALTED")
        self.assertFalse(self.garage.alive())

    def test_full_health_and_passive_location_passthrough(self):
        rich = {
            "vehicleStatus": {
                "dateTime": "2026-01-01T12:00:00Z",
                "doorLock": True,
                "airCtrlOn": False,
                "ign3": False,
                "engine": False,
                "transCond": True,
                "trunkOpen": True,
                "battery": {"batSoc": 82},
                "tirePressure": {"tirePressureFrontLeft": 36, "tirePressureFrontRight": 36, "tirePressureRearLeft": 31, "tirePressureRearRight": 255},
                "tirePressureLamp": {"tirePressureWarningLampRearLeft": 1},
                "windowOpen": {"frontLeft": 1, "flOpenLevel": 2},
                "vehicleLocation": {"coord": {"lat": 39.7392, "lon": -104.9903}, "private": "drop-me"},
                "evStatus": {
                    "batteryStatus": 74, "batteryCharge": True, "batteryPlugin": 2,
                    "drvDistance": [{"rangeByFuel": {"evModeRange": {"unit": 3, "value": 178}}}],
                    "reservChargeInfos": {"targetSOClist": [{"plugType": 0, "targetSOClevel": 90}, {"plugType": 1, "targetSOClevel": 80}]},
                    "remainTime2": {"atc": {"value": 24, "unit": 4}, "etc1": {"value": 18, "unit": 4}, "etc3": {"value": 45, "unit": 4}},
                },
            }
        }
        self.login(LOGIN, GARAGE, rich)
        raw = self.read()
        self.assertNotIn("drop-me", raw)
        parsed = json.loads(raw)["vehicleStatus"]
        self.assertEqual(parsed["tirePressure"]["tirePressureRearLeft"], 31)
        self.assertEqual(parsed["battery"]["batSoc"], 82)
        self.assertEqual(parsed["vehicleLocation"]["coord"]["lat"], 39.7392)
        self.assertEqual(parsed["evStatus"]["remainTime2"]["atc"]["value"], 24)

    def test_reject_unsupported_settings(self):
        self.connect_vehicle()
        for setting in ("2722", "2282", "622", "62222", "5222"):
            self.assertEqual(self.garage.command("START", 70, False, setting, False), "BLOCKED")
        self.assertEqual(self.garage.command("START", 95, False, "2222", False), "BLOCKED")
        self.assertEqual(len(self.http.calls), 3)

    def test_lock_and_unlock(self):
        self.connect_vehicle({}, {})
        self.assertEqual(self.garage.command("UNLOCK", 72, False, "2222", False), "BLOCKED")
        self.assertEqual(self.garage.command("UNLOCK", 72, False, "2222", True), "SUBMITTED")
        self.assertTrue(self.http.last[0].endswith("/rcs/rdo/on"))
        self.assertEqual(self.garage.command("LOCK", 72, False, "2222", False), "SUBMITTED")
        self.assertTrue(self.http.last[0].endswith("/rcs/rdo/off"))
        self.assertEqual(len(self.http.calls), 5)

    def test_climate_explicitly_unavailable(self):
        self.connect_vehicle(fatcAvailable="N")
        self.assertEqual(self.garage.command("START", 72, False, "2222", False), "BLOCKED")

    def test_unknown_delivery_never_replays(self):
        self.connect_vehicle()
        self.assertEqual(self.garage.command("START", 72, False, "2222", False), "UNKNOWN")
        self.assertEqual(self.garage.command("START", 72, False, "2222", False), "BLOCKED")
        self.assertEqual(len(self.http.calls), 4)

    def test_rejection_closes_session(self):
        self.connect_vehicle(403)
        self.assertEqual(self.garage.command("START", 72, False, "2222", False), "HALTED")
        self.assertIsNone(self.garage.client)
        self.assertEqual(self.garage.command("LOCK", 72, False, "2222", False), "EXPIRED")
        self.assertEqual(len(self.http.calls), 4)

    def test_refresh_same_binding_only(self):
        self.connect_vehicle({"vehicleStatus": {"seatHeaterVentInfo": {"drvSeatHeatState": 8}}})
        self.assertEqual(json.loads(self.read())["vehicleStatus"]["seatHeaterVentInfo"]["drvSeatHeatState"], 8)
        self.assertIn("mismatch", self.garage.status("other", VIN, 2))
        self.assertEqual(self.http.calls, ["POST", "GET", "GET", "GET"])

    def test_relock_after_unlock(self):
        self.connect_vehicle({}, {}, {}, {})
        for action in ("LOCK", "UNLOCK", "LOCK", "UNLOCK"):
            self.assertEqual(self.garage.command(action, 70, False, "2222", True), "SUBMITTED")
        self.assertEqual(self.garage.command("UNLOCK", 70, False, "2222", True), "BLOCKED")

    def test_stop_then_start_and_no_duplicate_repeat(self):
        self.connect_vehicle({}, {})
        self.assertEqual(self.garage.command("STOP", 70, False, "2222", False), "SUBMITTED")
        self.assertEqual(self.garage.command("STOP", 70, False, "2222", False), "BLOCKED")
        self.assertEqual(self.garage.command("START", 70, False, "2222", False), "SUBMITTED")
        self.assertEqual(self.garage.command("START", 70, False, "2222", False), "BLOCKED")

    def test_live_refresh_header_and_transient_error_keeps_session(self):
        self.connect_vehicle(502, {"vehicleStatus": {"airCtrlOn": True, "doorLock": True}})
        self.assertIn("502", self.garage.status("fake-reg", VIN, 2, live=True))
        self.assertTrue(self.garage.alive())
        result = self.garage.status("fake-reg", VIN, 2, live=True)
        self.assertTrue(json.loads(result)["vehicleStatus"]["airCtrlOn"])
        headers = self.http.last[1]["headers"]
        self.assertEqual(headers.get("REFRESH"), "true")
        self.assertNotIn("refresh", headers)

    def test_command_progress_polling(self):
        self.connect_vehicle(
            Response({}, headers={"tmsTid": "tid-123"}),
            {"status": "PENDING"},
            {"status": "SUCCESS"},
        )
        self.assertEqual(self.garage.command("START", 72, False, "2222", False), "SUBMITTED")
        self.assertEqual(self.garage.progress("START"), "PENDING")
        self.assertTrue(self.http.last[0].endswith("/rmt/getRunningStatus"))
        self.assertEqual(self.http.last[1]["headers"]["tid"], "tid-123")
        self.assertEqual(self.garage.progress("START"), "SUCCESS")
        self.assertEqual(self.garage.progress("START"), "UNKNOWN")

    def test_command_progress_error_re_enables_action(self):
        self.connect_vehicle(
            Response({}, headers={"tmsTid": "tid-err"}),
            {"status": "FAILED"},
            Response({}, headers={"tmsTid": "tid-ok"}),
        )
        self.assertEqual(self.garage.command("START", 72, False, "2222", False), "SUBMITTED")
        self.assertEqual(self.garage.progress("START"), "ERROR")
        self.assertEqual(self.garage.command("START", 72, False, "2222", False), "SUBMITTED")

    def test_progress_transient_error_does_not_kill_session(self):
        self.connect_vehicle(Response({}, headers={"tmsTid": "tid-502"}), 502)
        self.assertEqual(self.garage.command("START", 72, False, "2222", False), "SUBMITTED")
        self.assertEqual(self.garage.progress("START"), "UNKNOWN")
        self.assertTrue(self.garage.alive())

    def test_interrupted_poll_keeps_transaction_without_replaying_command(self):
        self.connect_vehicle(Response({}, headers={"tmsTid": "original"}), TimeoutError(), {"status": "SUCCESS"})
        self.assertEqual(self.garage.command("START", 72, False, "2222", False), "SUBMITTED")
        self.assertEqual(self.garage.progress("START"), "UNKNOWN")
        self.assertEqual(self.garage.progress("START"), "SUCCESS")
        self.assertEqual(self.http.last[1]["headers"]["tid"], "original")
        self.assertEqual(self.http.calls[3:], ["POST", "GET", "GET"])

    def test_truncated_status_preserves_existing_session(self):
        self.connect_vehicle(owner_api.aiohttp.ClientPayloadError("incomplete"), STATUS)
        self.assertIn("interrupted", self.read())
        self.assertTrue(self.garage.alive())
        self.assertIn("vehicleStatus", json.loads(self.read()))

    def test_heating1_and_62_to_82_range(self):
        self.connect_vehicle({}, {}, {}, {}, {}, {}, {}, {})
        self.assertEqual(self.garage.command("START", 61, False, "2222", False), "BLOCKED")
        self.assertEqual(self.garage.command("START", 83, False, "2222", False), "BLOCKED")
        self.assertEqual(self.garage.command("START", 62, False, "2222", False, True, False), "SUBMITTED")
        self.assertEqual(self.http.last[1]["json"]["heating1"], 2)
        self.assertEqual(self.garage.command("STOP", 62, False, "2222", False), "SUBMITTED")
        self.assertEqual(self.garage.command("START", 72, False, "2222", False, False, True), "SUBMITTED")
        self.assertEqual(self.http.last[1]["json"]["heating1"], 3)
        self.assertEqual(self.garage.command("STOP", 72, False, "2222", False), "SUBMITTED")
        self.assertEqual(self.garage.command("START", 82, True, "2222", False, True, True), "SUBMITTED")
        self.assertEqual(self.http.last[1]["json"]["heating1"], 4)

    def test_run_scheduled_and_extended_climate(self):
        details = dict(CAR, evStatus="E", fatcAvailable="Y")
        # Scheduled start
        t1 = Transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": details}]}, STATUS,
                       Response({}, headers={"tmsTid": "tid-sched"}), {"status": "SUCCESS"})
        with patch("owner_api.session", return_value=t1), patch("owner_api.time.sleep"):
            r1 = json.loads(owner_api.run_scheduled_climate("test@example.invalid", "fake-password", "0000", owner_api._vehicle_key("test@example.invalid", VIN), 82, False, True, True, "2222"))
        self.assertEqual(r1["status"], "CONFIRMED")

        # Extended: still running -> STILL_RUNNING (receiver will retry once 45s later)
        class LiveTransport(Transport):
            async def request(self, method, url, **kwargs):
                self.last = (url, kwargs)
                self.calls.append(method)
                item = next(self.values)
                return item if isinstance(item, Response) else Response(item)

        t2 = LiveTransport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": details}]},
                           {"vehicleStatus": {"airCtrlOn": True, "evStatus": {"batteryStatus": 70}}})
        with patch("owner_api.session", return_value=t2), patch("owner_api.time.sleep"):
            r2 = json.loads(owner_api.run_extended_climate("test@example.invalid", "fake-password", "0000", owner_api._vehicle_key("test@example.invalid", VIN), 78, False, False, False, "2222"))
        self.assertEqual(r2["status"], "STILL_RUNNING")

        # Extended: low battery guard aborts cleanly
        t3 = LiveTransport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": details}]},
                           {"vehicleStatus": {"airCtrlOn": False, "evStatus": {"batteryStatus": 15}}})
        with patch("owner_api.session", return_value=t3), patch("owner_api.time.sleep"):
            r3 = json.loads(owner_api.run_extended_climate("test@example.invalid", "fake-password", "0000", owner_api._vehicle_key("test@example.invalid", VIN), 78, False, False, False, "2222"))
        self.assertEqual(r3["status"], "ABORTED_LOW_BATTERY")

        # Extended: climate off & healthy battery -> restarts & confirms!
        t4 = LiveTransport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": details}]},
                           {"vehicleStatus": {"airCtrlOn": False, "ign3": False, "evStatus": {"batteryStatus": 70}}},
                           Response({}, headers={"tmsTid": "tid-ext"}), {"status": "SUCCESS"})
        with patch("owner_api.session", return_value=t4), patch("owner_api.time.sleep"):
            r4 = json.loads(owner_api.run_extended_climate("test@example.invalid", "fake-password", "0000", owner_api._vehicle_key("test@example.invalid", VIN), 78, False, False, False, "2222"))
        self.assertEqual(r4["status"], "CONFIRMED")

    def test_expired_command(self):
        self.connect_vehicle()
        self.garage.expires = 0
        self.assertEqual(self.garage.command("START", 70, False, "2222", False), "EXPIRED")
        self.assertFalse(self.garage.alive())
        self.assertEqual(len(self.http.calls), 3)

    def test_odometer_passthrough_and_weak_signal_passive_refresh(self):
        # Enrollment provides initial odometer -> forwarded into cached status with 0 extra HTTP calls
        details = dict(CAR, evStatus="E", odometer="14288.5")
        enroll_initial = {"enrolledVehicleDetails": [{"vehicleDetails": details}]}
        enroll_updated = {"enrolledVehicleDetails": [{"vehicleDetails": dict(details, odometer="14310.2")}]}
        st1 = {"vehicleStatus": {"dateTime": "2026-01-01T12:00:00Z", "evStatus": {"batteryStatus": 78}}}
        st2 = {"vehicleStatus": {"dateTime": "2026-01-01T14:00:00Z", "evStatus": {"batteryStatus": 72}}}
        st3 = {"vehicleStatus": {"dateTime": "2026-01-01T16:00:00Z", "evStatus": {"batteryStatus": 66}}}

        # 1. Cached status attaches enrollment odometer without calling enrollment again
        self.login(LOGIN, enroll_initial, st1, st2, enroll_updated, st3, TimeoutError())
        r1 = json.loads(self.garage.status("fake-reg", VIN, 2, live=False))
        self.assertAlmostEqual(r1["vehicleStatus"]["odometer"], 14288.5)
        self.assertEqual(len(self.http.calls), 3)

        # 2. Live status with newer dateTime refreshes cloud enrollment odometer passively
        r2 = json.loads(self.garage.status("fake-reg", VIN, 2, live=True))
        self.assertAlmostEqual(r2["vehicleStatus"]["odometer"], 14310.2)
        self.assertEqual(len(self.http.calls), 5)

        # 3. Weak signal on passive enrollment refresh must NEVER fail status()
        r3 = json.loads(self.garage.status("fake-reg", VIN, 2, live=True))
        self.assertEqual(r3["vehicleStatus"]["evStatus"]["batteryStatus"], 66)
        self.assertAlmostEqual(r3["vehicleStatus"]["odometer"], 14310.2)
        self.assertTrue(self.garage.alive())

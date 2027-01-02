"""Offline provider contracts. Requests use the pinned provider clients against in-memory responses."""
import base64
import json
import struct
import zlib
import unittest
from unittest.mock import patch
from test_probe import Response, Transport, VIN, LOGIN, CAR, owner_api
import provider_api

EMAIL = "test@example.invalid"
HY = dict(CAR, modelCode="SONATA", evStatus="N", fatcAvailable="Y")
KIA = dict(vehicleIdentifier="kia-id", vehicleKey="kia-key", vin=VIN, modelName="Niro", engineType="PHEV")
STATE = {"doorLock": False, "fuelLevel": 72, "airCtrlOn": False, "dte": {"unit": 3, "value": 210}}
KIA_STATE = {"vehicleInfoList": [{"vin": VIN, "vehicleConfig": {"vehicleFeature": {
    "remoteFeature": {"lock": True, "start": False}}}, "lastVehicleInfo": {"vehicleStatusRpt": {"vehicleStatus": STATE}}}]}


def kia(payload=None, **headers):
    return Response({"status": {"statusCode": 0}, "payload": payload or {}}, headers)


class Offline(Transport):
    async def request(self, method, url, **kwargs):
        assert not kwargs["allow_redirects"] and kwargs["ssl"].check_hostname
        self.calls.append((method, url, kwargs["headers"]))
        item = next(self.values)
        return item if isinstance(item, Response) else Response(item)


class ProviderTest(unittest.TestCase):
    def setUp(self):
        self.enterContext(patch("aiohttp.TCPConnector.connect", side_effect=AssertionError("Network forbidden")))

    def transport(self, *values):
        http = Offline(*values)
        for module in (owner_api, provider_api):
            self.enterContext(patch.object(module, "session", return_value=http))
        return http

    def test_hyundai_location_and_signals(self):
        coord = {"lat": 39.739234567, "lon": -104.990312345}
        http = self.transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": HY}]},
                              {"vehicleStatus": STATE}, {"coord": coord}, Response({}, {"transactionId": "light-id"}), {"status": "SUCCESS"})
        garage = owner_api.make_garage("HYUNDAI")
        garage.sign_in(EMAIL, "fake", "0000")
        garage.status("fake-reg", VIN, 2)
        self.assertTrue(json.loads(garage.controls())["lights"])
        self.assertEqual(json.loads(garage.locate(True)), dict(status="OK", **coord))
        self.assertTrue(http.calls[-1][1].endswith("/rcs/rfc/findMyCar"))
        self.assertEqual(garage.command("LIGHTS", 72, False, "2222", True), "SUBMITTED")
        self.assertEqual(http.calls[-1][2]["APPCLOUD-VIN"], VIN)
        self.assertEqual(http.calls[-1][2]["brandIndicator"], "H")
        self.assertEqual(garage.progress("LIGHTS"), "SUCCESS")
        self.assertEqual(http.calls[-1][2]["service_type"], "LIGHTS_ONLY")
        self.assertEqual(http.calls[-1][2]["tid"], "light-id")

    def test_kia_location_and_sync(self):
        coord = {"lat": 39.739234567, "lon": -104.990312345}
        data = json.loads(json.dumps(KIA_STATE))
        data["vehicleInfoList"][0]["lastVehicleInfo"]["location"] = {"coord": coord, "address": "private"}
        http = self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA]}), kia(data), kia(), kia(data))
        garage = owner_api.make_garage("KIA")
        garage.sign_in(EMAIL, "fake", "")
        report = json.loads(garage.status("kia-id", VIN, 1))["vehicleStatus"]
        self.assertEqual(report["vehicleLocation"], {"coord": coord})
        self.assertEqual(garage.command("LIGHTS", 72, False, "2222", True), "BLOCKED")
        self.assertEqual(json.loads(garage.locate(True)), dict(status="OK", **coord))
        self.assertTrue(http.calls[-2][1].endswith("rems/rvs"))
        self.assertTrue(http.calls[-1][1].endswith("cmm/gvi"))
        self.assertEqual(len(http.calls), 5)

    def test_native_camera_file_above_old_limit_round_trips(self):
        # A complete 2048 x 1024 RGB PNG using stored DEFLATE blocks.
        def chunk(tag, data):
            return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))

        header = struct.pack(">IIBBBBB", 2048, 1024, 8, 2, 0, 0, 0)
        pixels = (bytes(1) + bytes(range(256)) * 24) * 1024
        original = (bytes.fromhex("89504e470d0a1a0a") + chunk(b"IHDR", header) +
                    chunk(b"IDAT", zlib.compress(pixels, level=0)) + chunk(b"IEND", b""))
        self.assertGreater(len(original), 6_000_000)
        encoded = base64.b64encode(original).decode("ascii")
        for brand in ("GENESIS", "HYUNDAI", "KIA"):
            with self.subTest(brand=brand):
                garage = owner_api.make_garage(brand)
                if brand == "KIA":
                    data = json.loads(json.dumps(KIA_STATE))
                    data["vehicleInfoList"][0]["vehicleConfig"]["vehicleFeature"]["locationFeature"] = {"surroundView": True}
                    self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA]}), kia(data),
                                   kia({"svmInfos": [{"svmId": 1}]}),
                                   kia({"svmInfos": [{"svmId": 1, "image": encoded}]}))
                    garage.sign_in(EMAIL, "fake", "")
                    garage.status("kia-id", VIN, 1)
                else:
                    row = dict(HY if brand == "HYUNDAI" else CAR, svmCapable=True)
                    self.transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": row}]},
                                   {"vehicleStatus": STATE}, {"svmDetails": [{"svmDetail": {"svmImage": encoded}}]})
                    garage.sign_in(EMAIL, "fake", "0000")
                    garage.status("fake-reg", VIN, 2)
                result = json.loads(garage.svm_details(True))
                self.assertEqual(result["status"], "OK")
                self.assertTrue(base64.b64decode(result["imageBase64"], validate=True) == original)

    def test_kia_camera_bound_authenticated_and_newest(self):
        data = json.loads(json.dumps(KIA_STATE))
        data["vehicleInfoList"][0]["vehicleConfig"]["vehicleFeature"]["locationFeature"] = {"surroundView": True}
        entries = [{"svmId": n, "location": {"syncDate": {"utc": stamp}}}
                   for n, stamp in [(1, "20260101000000"), (2, "20260102120000")]]
        http = self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA]}), kia(data),
                              kia({"svmInfos": entries}), kia({"svmInfos": [{"svmId": 2, "image": "AAAA"}]}), kia())
        garage = owner_api.make_garage("KIA")
        garage.sign_in(EMAIL, "fake", "")
        garage.status("kia-id", VIN, 1)
        self.assertEqual(json.loads(garage.svm_capture(False))["status"], "BLOCKED")
        result = json.loads(garage.svm_details(True))
        self.assertEqual(result["capturedAt"], "20260102120000")
        self.assertEqual(result["imageBase64"], "AAAA")
        self.assertEqual(json.loads(garage.svm_capture(True))["status"], "SUBMITTED")
        self.assertEqual([c[1].split("/")[-1] for c in http.calls[3:]], ["inquire", "info", "req"])
        self.assertTrue(all(c[2]["vinkey"] == "kia-key" for c in http.calls[3:]))

    def test_hyundai_camera_requires_positive_evidence(self):
        for equipped in (False, True):
            with self.subTest(equipped=equipped):
                row = dict(HY, svmCapable=equipped)
                http = self.transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": row}]},
                                      {"vehicleStatus": STATE}, {"svmDetails": []}, Response({}, {"tid": "sample"}))
                garage = owner_api.make_garage("HYUNDAI")
                garage.sign_in(EMAIL, "fake", "0000")
                garage.status("fake-reg", VIN, 2)
                self.assertEqual(json.loads(garage.svm_details(True))["status"], "EMPTY" if equipped else "UNAVAILABLE")
                self.assertEqual(json.loads(garage.svm_capture(True))["status"], "SUBMITTED" if equipped else "UNAVAILABLE")
                self.assertEqual(len(http.calls), 5 if equipped else 3)

    def test_location_metadata_and_invalid_fixes(self):
        coord = {"lat": 12, "lon": -78}
        self.assertEqual(owner_api._location_fix({"coord": coord, "syncDate": {"utc": "20260102030405"}}),
                         {"coord": coord, "observed": "2026-01-02T03:04:05+00:00"})
        self.assertEqual(owner_api._location_fix({"coord": coord, "accuracy": {"hdop": 6, "pdop": 12}}),
                         {"coord": coord, "hdop": 6, "pdop": 12})
        for lat, lon in [(0, 0), (1, 181), (-91, 1), (True, 1), ("nan", 1), (1, "inf")]:
            self.assertIsNone(owner_api._location_fix({"lat": lat, "lon": lon}))

    def test_kia_refresh_revocation_drops_returned_position(self):
        denied = json.loads(json.dumps(KIA_STATE))
        row = denied["vehicleInfoList"][0]
        row["vehicleConfig"]["vehicleFeature"]["locationFeature"] = {"findMyCar": False}
        row["lastVehicleInfo"]["location"] = {"coord": {"lat": 10, "lon": 20}}
        http = self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA]}), kia(KIA_STATE), kia(), kia(denied))
        garage = owner_api.make_garage("KIA")
        garage.sign_in(EMAIL, "fake", "")
        garage.status("kia-id", VIN, 1)
        self.assertEqual(json.loads(garage.locate(True))["status"], "UNAVAILABLE")
        self.assertFalse(json.loads(garage.controls())["location"])
        self.assertEqual(json.loads(garage.locate(True))["status"], "BLOCKED")
        self.assertEqual(len(http.calls), 5)

    def test_enrollment_denials_win(self):
        denied = dict(HY, findMyCar=False, hornAndLights="N", svmCapable=False, surroundView=True,
                      evStatus="EV", remoteCharge=False)
        caps = provider_api.brand_features(denied, "HYUNDAI")
        self.assertTrue(caps["lights"])
        for flag in ("location", "horn_lights", "camera", "charging", "limits"):
            self.assertFalse(caps[flag], flag)

    def test_location_rejects_cross_vehicle_response(self):
        self.transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": HY}]},
                       {"vehicleStatus": STATE}, {"vehicleStatus": {"vehicleLocation": {
                           "vin": "OTHER", "coord": {"lat": 10, "lon": 20}}}})
        garage = owner_api.make_garage("HYUNDAI")
        garage.sign_in(EMAIL, "fake", "0000")
        garage.status("fake-reg", VIN, 2)
        self.assertEqual(json.loads(garage.locate(True))["status"], "HALTED")

    def test_hyundai_horn_only_and_progress(self):
        row = dict(HY, lightsOnly="N", hornAndLights="Y")
        http = self.transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": row}]},
                              {"vehicleStatus": STATE}, Response({}, {"tmsTid": "sample"}), {"status": "SUCCESS"})
        garage = owner_api.make_garage("HYUNDAI")
        garage.sign_in(EMAIL, "fake", "0000")
        garage.status("fake-reg", VIN, 2)
        self.assertEqual(garage.command("LIGHTS", 72, False, "2222", False), "BLOCKED")
        self.assertEqual(garage.command("HORN_LIGHTS", 72, False, "2222", False), "SUBMITTED")
        self.assertTrue(http.calls[-1][1].endswith("/rcs/rhl/hnl"))
        self.assertEqual(garage.progress("HORN_LIGHTS"), "SUCCESS")
        self.assertEqual(http.calls[-1][2]["service_type"], "HORN_AND_LIGHTS")
        self.assertEqual(http.calls[-1][2]["tid"], "sample")
        self.assertEqual(len(http.calls), 5)

    def test_limits_wait_for_existing_transaction(self):
        row = dict(HY, evStatus="E")
        http = self.transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": row}]},
                              {"vehicleStatus": STATE}, Response({}, {"tmsTid": "pending"}),
                              {"status": "SUCCESS"}, Response({}, {"tmsTid": "limits"}))
        garage = owner_api.make_garage("HYUNDAI")
        garage.sign_in(EMAIL, "fake", "0000")
        garage.status("fake-reg", VIN, 2)
        self.assertEqual(garage.command("LIGHTS", 72, False, "2222", False), "SUBMITTED")
        self.assertEqual(garage.set_charge_limits(80, 90), "BLOCKED")
        self.assertEqual(len(http.calls), 4)
        self.assertEqual(garage.progress("LIGHTS"), "SUCCESS")
        self.assertEqual(garage.set_charge_limits(80, 90), "SUBMITTED")

    def test_only_definitive_feature_denial_hides_control(self):
        http = self.transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": HY}]},
                              {"vehicleStatus": STATE}, {"errorCode": "TIMEOUT"},
                              {"errorCode": "FEATURE_NOT_SUPPORTED"})
        garage = owner_api.make_garage("HYUNDAI")
        garage.sign_in(EMAIL, "fake", "0000")
        garage.status("fake-reg", VIN, 2)
        for expected in (True, False):
            self.assertTrue(garage.command("LIGHTS", 72, False, "2222", False).startswith("REJECTED:"))
            caps = json.loads(garage.controls())
            self.assertEqual(caps["lights"], expected)
            self.assertTrue(caps["horn_lights"])
        self.assertEqual(garage.command("LIGHTS", 72, False, "2222", False), "BLOCKED")
        self.assertEqual(len(http.calls), 5)

    def test_hyundai_sonata(self):
        http = self.transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": HY}]},
                              {"vehicleStatus": STATE}, Response({}, {"tid": "sample"}))
        garage = owner_api.make_garage("HYUNDAI")
        self.assertIn("SONATA", garage.sign_in(EMAIL, "fake", "0000"))
        self.assertEqual(json.loads(garage.status("fake-reg", VIN, 2))["vehicleStatus"]["fuelLevel"], 72)
        self.assertTrue(json.loads(garage.controls())["climate"])
        self.assertEqual(garage.command("START", 72, False, "2222", False), "SUBMITTED")
        self.assertTrue(http.calls[-1][1].endswith("/rcs/rsc/start"))
        self.assertEqual(http.calls[-1][2]["vin"], VIN)
        self.assertTrue(all(headers["brandIndicator"] == "H" for _, _, headers in http.calls))
        self.assertEqual(garage.command("START", 72, False, "2222", False), "BLOCKED")
        self.assertEqual(len(http.calls), 4)

    def test_kia_otp_status_and_lock(self):
        class Prompt:
            def apply(self, choices):
                return "EMAIL" if "EMAIL" in choices else "123456"
        http = self.transport(kia({"otpKey": "temp", "hasEmail": True}, xid="1"), kia(),
                              kia(sid="a", rmtoken="test-token"), kia(sid="b"),
                              kia({"vehicleSummary": [KIA]}), kia(KIA_STATE), kia(Xid="action"), kia({"lock": 0}))
        garage = owner_api.make_garage("KIA", otp=Prompt())
        self.assertIn("Niro", garage.sign_in(EMAIL, "fake", ""))
        self.assertEqual(json.loads(garage.connection())["token"], "test-token")
        result = garage.status("kia-id", VIN, 1)
        self.assertIn("fuelLevel", result)
        caps = json.loads(garage.controls())
        self.assertTrue(caps["charging"])
        self.assertFalse(caps["limits"])
        self.assertFalse(caps["climate"])
        self.assertEqual(garage.set_charge_limits(90, 90), "BLOCKED")
        self.assertEqual(garage.command("UNLOCK", 72, False, "2222", False), "BLOCKED")
        self.assertEqual(garage.command("LOCK", 72, False, "2222", False), "SUBMITTED")
        self.assertEqual(http.calls[-1][2]["vinkey"], "kia-key")
        self.assertEqual(garage.progress("LOCK"), "SUCCESS")
        self.assertEqual(len(http.calls), 8)

    def test_kia_hybrid_ranges_and_limit_authority(self):
        pair = [{"plugType": 1, "targetSOClevel": 80}, {"plugType": 0, "targetSOClevel": 90}]
        for permission, targets, allowed in [(False, pair, False), (True, pair[:1], False), (True, pair, True)]:
            with self.subTest(permission=permission, targets=targets):
                ranges = {k: {"unit": 3, "value": v} for k, v in
                          (("gasModeRange", 310), ("evModeRange", 18), ("totalAvailableRange", 320))}
                state = dict(STATE, evStatus={"batteryStatus": 74, "targetSOC": targets,
                                             "drvDistance": [{"rangeByFuel": ranges}]})
                data = {"vehicleInfoList": [{"vin": VIN, "vehicleConfig": {"vehicleFeature": {
                    "remoteFeature": {"chargeLimit": permission}}},
                    "lastVehicleInfo": {"vehicleStatusRpt": {"vehicleStatus": state}}}]}
                http = self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA]}), kia(data), kia(Xid="action"))
                garage = owner_api.make_garage("KIA")
                garage.sign_in(EMAIL, "fake", "")
                report = json.loads(garage.status("kia-id", VIN, 1))["vehicleStatus"]
                self.assertEqual(report["evStatus"]["drvDistance"][0]["rangeByFuel"], ranges)
                self.assertEqual(json.loads(garage.controls())["limits"], allowed)
                self.assertEqual(garage.set_charge_limits(70, 90), "SUBMITTED" if allowed else "BLOCKED")
                self.assertEqual(len(http.calls), 4 if allowed else 3)

    def test_kia_empty_result_never_confirms_lock(self):
        http = self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA]}), kia(KIA_STATE),
                              kia(Xid="action"), kia())
        garage = owner_api.make_garage("KIA")
        garage.sign_in(EMAIL, "fake", "")
        garage.status("kia-id", VIN, 1)
        self.assertEqual(garage.command("LOCK", 72, False, "2222", False), "SUBMITTED")
        self.assertNotEqual(garage.progress("LOCK"), "SUCCESS")
        self.assertEqual(len(http.calls), 5)

    def test_kia_background_does_not_send_otp(self):
        http = self.transport(kia({"otpKey": "temp", "hasEmail": True}, xid="1"))
        garage = owner_api.make_garage("KIA")
        self.assertIn("verification required", garage.sign_in(EMAIL, "fake", ""))
        self.assertEqual(len(http.calls), 1)

    def test_cross_service_background_rejected_before_status(self):
        http = self.transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": HY}]})
        result = owner_api.run_quick_action(EMAIL, "fake", "0000", owner_api._vehicle_key(EMAIL, VIN),
                                            "LOCK", provider="HYUNDAI")
        self.assertEqual(json.loads(result)["status"], "FAILED")
        self.assertEqual(len(http.calls), 2)

    def test_second_kia_uses_its_own_key_for_status_and_command(self):
        second = dict(KIA, vehicleIdentifier="other", vehicleKey="other-key", vin="TEST0000000000123")
        row = dict(KIA_STATE["vehicleInfoList"][0], vin=second["vin"], vehicleIdentifier="other")
        http = self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA, second]}),
                              kia({"vehicleInfoList": [row]}), kia(Xid="action"))
        garage = owner_api.make_garage("KIA")
        garage.sign_in(EMAIL, "fake", "")
        garage.status("other", second["vin"], 1)
        self.assertEqual(garage.command("LOCK", 72, False, "2222", False), "SUBMITTED")
        self.assertEqual([headers["vinkey"] for _, _, headers in http.calls[-2:]], ["other-key", "other-key"])
        self.assertIn("mismatch", garage.status("kia-id", VIN, 1))
        self.assertEqual(len(http.calls), 4)

    def test_duplicate_kia_vehicle_keys_never_bind(self):
        second = dict(KIA, vehicleIdentifier="other", vin="TEST0000000000123")
        http = self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA, second]}))
        garage = owner_api.make_garage("KIA")
        self.assertIn("ambiguous", garage.sign_in(EMAIL, "fake", ""))
        self.assertFalse(garage.alive())
        self.assertEqual(len(http.calls), 2)

    def test_kia_rejects_conflicting_identity_inside_vehicle_detail(self):
        row = dict(KIA_STATE["vehicleInfoList"][0],
                   vehicleConfig={"vehicleDetail": {"vehicle": {"vin": "TEST0000000000123"}}})
        self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA]}), kia({"vehicleInfoList": [row]}))
        garage = owner_api.make_garage("KIA")
        garage.sign_in(EMAIL, "fake", "")
        self.assertIn("mismatch", garage.status("kia-id", VIN, 1))
        self.assertFalse(garage.alive())

    def test_remote_features_are_scoped_to_one_report(self):
        updated = dict(KIA_STATE["vehicleInfoList"][0], vehicleConfig={})
        self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA]}), kia(KIA_STATE),
                       kia({"vehicleInfoList": [updated]}))
        garage = owner_api.make_garage("KIA")
        garage.sign_in(EMAIL, "fake", "")
        garage.status("kia-id", VIN, 1)
        self.assertTrue(json.loads(garage.controls())["locks"])
        garage.status("kia-id", VIN, 1)
        self.assertFalse(json.loads(garage.controls())["locks"])
        self.assertEqual(garage.command("LOCK", 72, False, "2222", False), "BLOCKED")

    def test_background_fails_before_status_for_inactive_or_ambiguous_enrollment(self):
        for cars in ([dict(HY, enrollmentStatus=" suspended ")], [HY, dict(HY, vin="TEST0000000000123")]):
            http = self.transport(LOGIN, {"enrolledVehicleDetails": [{"vehicleDetails": car} for car in cars]})
            result = owner_api.run_quick_action(EMAIL, "fake", "0000", owner_api._vehicle_key(EMAIL, VIN, "HYUNDAI"),
                                                "LOCK", provider="HYUNDAI")
            self.assertEqual(json.loads(result)["status"], "FAILED")
            self.assertEqual(len(http.calls), 2)

    def test_kia_wrong_vin_cannot_bind(self):
        self.transport(kia(sid="b"), kia({"vehicleSummary": [KIA]}), kia(KIA_STATE))
        garage = owner_api.make_garage("KIA")
        self.assertIn("Niro", garage.sign_in(EMAIL, "fake", ""))
        self.assertIn("mismatch", garage.status("kia-id", "FAKE0000000000000", 1))
        self.assertFalse(garage.alive())

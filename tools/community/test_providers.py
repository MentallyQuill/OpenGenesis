"""Offline provider contracts. Requests use the pinned provider clients against in-memory responses."""
import json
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

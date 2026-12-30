import base64
import json
import ssl
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools/community"))
sys.path.append(str(ROOT / ".tools/ha-usa/custom_components/ha_kia_hyundai"))
sys.path.append(str(ROOT / "owner/src/main/python"))
import owner_api
import probe_svm


class _Resp:
    def __init__(self, value, status=200, headers=None):
        self.status = status
        self.value = value
        self.headers = {"Content-Type": "application/json"}
        if headers:
            self.headers.update(headers)

    def close(self):
        pass

    async def text(self):
        return json.dumps(self.value) if not isinstance(self.value, str) else self.value

    async def json(self):
        return self.value


class _Transport:
    def __init__(self, *items):
        self.items = iter(items)
        self.calls = []

    async def __aenter__(self):
        return self

    async def __aexit__(self, *exc):
        pass

    async def request(self, method, url, **kwargs):
        assert kwargs["allow_redirects"] is False
        assert kwargs["ssl"].check_hostname and kwargs["ssl"].verify_mode == ssl.CERT_REQUIRED
        assert kwargs["headers"]["brandIndicator"] == "G"
        self.calls.append((method, url, kwargs))
        item = next(self.items)
        return item if isinstance(item, _Resp) else _Resp(item)


class SvmProbeTest(unittest.TestCase):
    def test_owner_api_svm_requires_auth_and_redacts_gps(self):
        vin = "DEMO0000000001234"
        car = {"regid": "fake-reg", "vin": vin, "modelCode": "GV70 EV", "vehicleGeneration": "2"}
        login = {"access_token": "fake-token", "expires_in": 3600}
        garage_resp = {"enrolledVehicleDetails": [{"vehicleDetails": car}]}
        status_resp = json.loads((ROOT / "core/src/test/resources/us-ev.json").read_text())
        fake_b64 = base64.b64encode(b"\xff\xd8\xff\xe0TEST\xff\xd9").decode("ascii")
        svm_resp = {
            "svmDetails": [
                {
                    "svmDetail": {
                        "svmImage": fake_b64,
                        "imageSize": [3560, 720, 720, 720, 680, 720],
                        "validAngleofView": [0, 76, 58, 0, 0, 0, 0] * 4,
                        "gpsDetail": {"time": "20261229193000", "coord": {"lat": 37.3349, "lon": -122.0090}},
                        "trunkOpen": False,
                    }
                }
            ]
        }
        ht533 = _Resp({"errorCode": "502", "errorSubCode": "HT_533", "errorMessage": "Pending SVM"}, status=502)

        transport = _Transport(login, garage_resp, status_resp, svm_resp, {"tid": "svm-tid-1"}, ht533)
        garage = owner_api.Garage()
        with patch("aiohttp.TCPConnector.connect", side_effect=AssertionError("Network forbidden")), \
                patch("owner_api.session", return_value=transport):
            garage.sign_in("test@example.invalid", "fake-pass", "1234")
            garage.status("fake-reg", vin, 2)

            # Unauthenticated calls must be blocked
            self.assertEqual(json.loads(garage.svm_details(False))["status"], "BLOCKED")
            self.assertEqual(json.loads(garage.svm_capture(False))["status"], "BLOCKED")

            # Authenticated read cached succeeds and strips GPS/VIN
            details_raw = garage.svm_details(True)
            details = json.loads(details_raw)
            self.assertEqual(details["status"], "OK")
            self.assertEqual(details["capturedAt"], "20261229193000")
            self.assertEqual(details["imageSizes"][0], 3560)
            self.assertNotIn("37.3349", details_raw)
            self.assertNotIn(vin, details_raw)

            # Authenticated capture submits cleanly
            cap = json.loads(garage.svm_capture(True))
            self.assertEqual(cap["status"], "SUBMITTED")
            self.assertEqual(cap["tid"], "svm-tid-1")

            # HT_533 surfaces cleanly without killing session
            dup = json.loads(garage.svm_capture(True))
            self.assertEqual(dup["status"], "PENDING_PREVIOUS")
            self.assertTrue(garage.alive())
            garage.close()

    def test_parse_composite_and_redact_sensitive_fields(self):
        fake_jpeg = b"\xff\xd8\xff\xe0FAKEJPEGDATA\xff\xd9"
        fovs = [
            0, 76.0, 58.0, 0, 0, 0, 0,
            1, 78.0, 59.0, 0, 0, 0, 0,
            2, 87.0, 64.0, 0, 0, 0, 0,
            3, 81.0, 60.0, 0, 0, 0, 0,
        ]
        payload = {
            "svmDetails": [
                {
                    "svmDetail": {
                        "svmImage": base64.b64encode(fake_jpeg).decode("ascii"),
                        "imageSize": [3560, 720, 720, 720, 680, 720],
                        "validAngleofView": fovs,
                        "doorOpen": {"frontLeft": False, "frontRight": False, "backLeft": False, "backRight": False},
                        "trunkOpen": False,
                        "gpsDetail": {
                            "time": "20261229190000",
                            "coord": {"lat": 37.3349, "lon": -122.0090},
                            "head": 145,
                        },
                    }
                }
            ]
        }

        parsed = probe_svm.parse_svm_payload(payload)
        self.assertTrue(parsed["is_jpeg"])
        self.assertEqual(parsed["image_byte_len"], len(fake_jpeg))
        self.assertEqual(parsed["captured_at_raw"], "20261229190000")
        self.assertEqual(parsed["segments"]["front"], [0, 0, 720, 720])
        self.assertEqual(parsed["segments"]["right"], [2160, 0, 2880, 720])
        self.assertEqual(parsed["segments"]["top"], [2880, 0, 3560, 720])
        self.assertEqual(parsed["camera_fovs"]["left"]["h_fov"], 87.0)

        redacted_text = str(parsed["redacted_payload"])
        self.assertNotIn("37.3349", redacted_text)
        self.assertNotIn("-122.009", redacted_text)
        self.assertNotIn("FAKEJPEGDATA", redacted_text)

    def test_fatal_status_halts_without_retry(self):
        with self.assertRaises(probe_svm.ProbeHalt):
            probe_svm._check_fatal_status(401, "{}")
        with self.assertRaises(probe_svm.ProbeHalt):
            probe_svm._check_fatal_status(429, "{}")
        with self.assertRaises(probe_svm.ProbeHalt):
            probe_svm._check_fatal_status(502, '{"errorSubCode":"HT_533"}')


if __name__ == "__main__":
    unittest.main()

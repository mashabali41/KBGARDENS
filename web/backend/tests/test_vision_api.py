"""Unit and endpoint tests for KB Gardens FastAPI YOLO11 complaint vision services."""

from __future__ import annotations

import asyncio
import base64
import io
import json
import unittest
from pathlib import Path

from fastapi import HTTPException
from PIL import Image
from starlette.requests import Request

from app.main import app, health_check
from app.redis_cache import VisionRedisCache
from app.routes_vision import analyze_complaint_photo, list_vision_classes
from app.yolo_service import ComplaintVisionService, RawDetection


def _make_jpeg_bytes(width: int = 400, height: int = 300) -> bytes:
    img = Image.new("RGB", (width, height), color=(120, 140, 160))
    buf = io.BytesIO()
    img.save(buf, format="JPEG")
    return buf.getvalue()


def _make_request(body_bytes: bytes, content_type: str = "application/json") -> Request:
    scope = {
        "type": "http",
        "method": "POST",
        "path": "/api/v1/complaints/analyze-photo",
        "headers": [(b"content-type", content_type.encode("latin-1"))],
    }

    sent = False

    async def receive():
        nonlocal sent
        if sent:
            return {"type": "http.request", "body": b"", "more_body": False}
        sent = True
        return {"type": "http.request", "body": body_bytes, "more_body": False}

    return Request(scope, receive)


class VisionApiTests(unittest.TestCase):
    def test_app_registers_expected_vision_routes(self) -> None:
        route_paths = set(app.openapi()["paths"].keys())
        self.assertIn("/health", route_paths)
        self.assertIn("/api/v1/complaints/vision-classes", route_paths)
        self.assertIn("/api/v1/complaints/analyze-photo", route_paths)

    def test_health_endpoint_reports_untrained_model_cleanly(self) -> None:
        body = health_check()
        self.assertEqual(body["status"], "ok")
        self.assertIn("vision", body)
        self.assertIn("classes", body["vision"])
        self.assertIn("redis", body)

    def test_vision_classes_lists_expected_complaint_classes(self) -> None:
        service = ComplaintVisionService(model_path=Path("non_existent_best.pt"))
        body = list_vision_classes(service=service, cache=VisionRedisCache())
        names = {item["className"] for item in body["classes"]}
        self.assertIn("pothole", names)
        self.assertIn("water_leak", names)
        self.assertIn("electrical_hazard", names)

    def test_analyze_photo_returns_503_when_weights_missing(self) -> None:
        untrained = ComplaintVisionService(model_path=Path("non_existent_best.pt"))
        b64 = base64.b64encode(_make_jpeg_bytes()).decode("ascii")
        req = _make_request(
            json.dumps({"imageBase64": f"data:image/jpeg;base64,{b64}"}).encode("utf-8")
        )
        with self.assertRaises(HTTPException) as ctx:
            asyncio.run(analyze_complaint_photo(req, conf=None, iou=None, caller=None, service=untrained, cache=VisionRedisCache()))
        self.assertEqual(ctx.exception.status_code, 503)
        self.assertIn("not found", str(ctx.exception.detail).lower())

    def test_analyze_photo_maps_detections_and_normalized_bboxes(self) -> None:
        def fake_predictor(_img: Image.Image, _conf: float, _iou: float, _imgsz: int):
            return [
                RawDetection(
                    class_id=0,
                    class_name="pothole",
                    confidence=0.84,
                    bbox_xyxy=[40.0, 60.0, 240.0, 210.0],
                ),
                RawDetection(
                    class_id=6,
                    class_name="electrical_hazard",
                    confidence=0.91,
                    bbox_xyxy=[10.0, 20.0, 110.0, 120.0],
                ),
            ]

        service = ComplaintVisionService(predictor=fake_predictor)
        b64 = base64.b64encode(_make_jpeg_bytes(400, 300)).decode("ascii")
        req = _make_request(
            json.dumps({"imageBase64": f"data:image/jpeg;base64,{b64}"}).encode("utf-8")
        )
        body = asyncio.run(analyze_complaint_photo(req, conf=None, iou=None, caller=None, service=service, cache=VisionRedisCache()))

        self.assertEqual(body["imageWidth"], 400)
        self.assertEqual(body["imageHeight"], 300)
        self.assertEqual(len(body["detections"]), 2)
        top = body["detections"][0]
        self.assertEqual(top["className"], "electrical_hazard")
        self.assertEqual(top["category"], "ELECTRICITY")
        self.assertEqual(top["normalizedBbox"], [0.025, 0.0667, 0.275, 0.4])
        self.assertEqual(body["suggestedCategory"], "ELECTRICITY")
        self.assertEqual(body["suggestedUrgency"], "URGENT")
        self.assertIn("Electrical Hazard", body["summary"])

    def test_analyze_photo_supports_raw_jpeg_body(self) -> None:
        def fake_predictor(_img: Image.Image, _conf: float, _iou: float, _imgsz: int):
            return [
                RawDetection(
                    class_id=3,
                    class_name="water_leak",
                    confidence=0.78,
                    bbox_xyxy=[50.0, 50.0, 150.0, 150.0],
                )
            ]

        service = ComplaintVisionService(predictor=fake_predictor)
        req = _make_request(_make_jpeg_bytes(200, 200), content_type="image/jpeg")
        body = asyncio.run(analyze_complaint_photo(req, conf=None, iou=None, caller=None, service=service, cache=VisionRedisCache()))
        self.assertEqual(body["suggestedCategory"], "WATER")
        self.assertEqual(body["suggestedUrgency"], "HIGH")

    def test_analyze_photo_rejects_invalid_image(self) -> None:
        service = ComplaintVisionService(predictor=lambda *_args: [])
        req = _make_request(
            json.dumps({"imageBase64": base64.b64encode(b"not-an-image").decode("ascii")}).encode("utf-8")
        )
        with self.assertRaises(HTTPException) as ctx:
            asyncio.run(analyze_complaint_photo(req, conf=None, iou=None, caller=None, service=service, cache=VisionRedisCache()))
        self.assertEqual(ctx.exception.status_code, 400)

    def test_analyze_photo_returns_instant_redis_cache_hit_on_repeat_scan(self) -> None:
        calls = 0

        def fake_predictor(_img: Image.Image, _conf: float, _iou: float, _imgsz: int):
            nonlocal calls
            calls += 1
            return [
                RawDetection(
                    class_id=0,
                    class_name="pothole",
                    confidence=0.88,
                    bbox_xyxy=[20.0, 30.0, 120.0, 130.0],
                )
            ]

        service = ComplaintVisionService(predictor=fake_predictor)
        cache = VisionRedisCache()
        jpeg_bytes = _make_jpeg_bytes(300, 200)
        first = asyncio.run(
            analyze_complaint_photo(
                _make_request(jpeg_bytes, content_type="image/jpeg"),
                conf=None,
                iou=None,
                caller=None,
                service=service,
                cache=cache,
            )
        )
        second = asyncio.run(
            analyze_complaint_photo(
                _make_request(jpeg_bytes, content_type="image/jpeg"),
                conf=None,
                iou=None,
                caller=None,
                service=service,
                cache=cache,
            )
        )
        self.assertEqual(calls, 1)
        self.assertFalse(first["cacheHit"])
        self.assertTrue(second["cacheHit"])
        self.assertEqual(second["suggestedCategory"], "ROAD")
        self.assertEqual(cache.status()["hits"], 1)


if __name__ == "__main__":
    unittest.main()

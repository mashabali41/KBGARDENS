"""YOLO11 complaint photo inference service and KB Gardens category mapping."""

from __future__ import annotations

import io
import json
import threading
import time
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional, Sequence

from PIL import Image, UnidentifiedImageError

from .config import (
    MODELS_DIR,
    YOLO_CLASS_MAPPING_PATH,
    YOLO_CONF_THRESHOLD,
    YOLO_IMGSZ,
    YOLO_IOU_THRESHOLD,
    YOLO_MODEL_PATH,
)

URGENCY_PRIORITY = {
    "LOW": 1,
    "MEDIUM": 2,
    "HIGH": 3,
    "URGENT": 4,
}

DEFAULT_CLASS_MAPPING: Dict[str, Dict[str, str]] = {
    "pothole": {
        "category": "ROAD",
        "urgency": "MEDIUM",
        "guidanceTip": "Capture a wider street view showing nearby plot markers so the road crew can locate and patch the pothole.",
    },
    "road_damage": {
        "category": "ROAD",
        "urgency": "HIGH",
        "guidanceTip": "Avoid driving over broken edges and include the nearest street sign in your photo for priority repair.",
    },
    "garbage_overflow": {
        "category": "OTHER",
        "urgency": "MEDIUM",
        "guidanceTip": "Sanitation staff will be notified. Mention if bins are blocking a driveway or street corner.",
    },
    "water_leak": {
        "category": "WATER",
        "urgency": "HIGH",
        "guidanceTip": "If safe, shut off your plot valve and capture a clear photo of the leaking pipe, joint, or meter.",
    },
    "sewerage_overflow": {
        "category": "SEWERAGE",
        "urgency": "URGENT",
        "guidanceTip": "Keep clear of standing sewage water and mention the nearest manhole or street junction.",
    },
    "streetlight_damage": {
        "category": "ELECTRICITY",
        "urgency": "MEDIUM",
        "guidanceTip": "Note the pole number or nearest plot so the society electrician can inspect the streetlight fixture.",
    },
    "electrical_hazard": {
        "category": "ELECTRICITY",
        "urgency": "URGENT",
        "guidanceTip": "Stay clear of exposed wires or sparking equipment and alert 24/7 Main Gate security immediately.",
    },
    "gas_meter_leak_damage": {
        "category": "GAS",
        "urgency": "URGENT",
        "guidanceTip": "Shut off the main gas valve, avoid sparks or switches, and alert 24/7 Main Gate security immediately.",
    },
}


class ModelNotReadyError(RuntimeError):
    """Raised when trained YOLO weights or ultralytics runtime are unavailable."""


class InvalidImageError(ValueError):
    """Raised when uploaded payload cannot be decoded as a valid image."""


@dataclass
class RawDetection:
    class_id: int
    class_name: str
    confidence: float
    bbox_xyxy: List[float]


def format_class_label(class_name: str) -> str:
    return class_name.replace("_", " ").strip().title()


def load_class_mapping(mapping_path: Path) -> Dict[str, Dict[str, str]]:
    candidates = [
        MODELS_DIR / "class_complaint_mapping.json",
        mapping_path,
    ]
    for path in candidates:
        if path.exists():
            try:
                loaded = json.loads(path.read_text(encoding="utf-8"))
                if isinstance(loaded, dict) and loaded:
                    return loaded
            except Exception:
                pass
    return dict(DEFAULT_CLASS_MAPPING)


def load_model_metadata(models_dir: Path = MODELS_DIR) -> Optional[Dict[str, Any]]:
    meta_path = models_dir / "model_metadata.json"
    if not meta_path.exists():
        return None
    try:
        return json.loads(meta_path.read_text(encoding="utf-8"))
    except Exception:
        return None


class ComplaintVisionService:
    """Thread-safe YOLO11 complaint image analyzer with graceful fallback status."""

    def __init__(
        self,
        model_path: Path = YOLO_MODEL_PATH,
        mapping_path: Path = YOLO_CLASS_MAPPING_PATH,
        default_conf: float = YOLO_CONF_THRESHOLD,
        default_iou: float = YOLO_IOU_THRESHOLD,
        imgsz: int = YOLO_IMGSZ,
        predictor: Optional[Callable[[Image.Image, float, float, int], Sequence[RawDetection]]] = None,
    ) -> None:
        self.model_path = Path(model_path)
        self.mapping_path = Path(mapping_path)
        self.default_conf = default_conf
        self.default_iou = default_iou
        self.imgsz = imgsz
        self._custom_predictor = predictor
        self._model: Any = None
        self._load_error: Optional[str] = None
        self._lock = threading.Lock()
        self.class_mapping = load_class_mapping(self.mapping_path)

    def _ensure_model(self) -> Any:
        if self._custom_predictor is not None:
            return None
        with self._lock:
            if self._model is not None:
                return self._model
            if not self.model_path.exists():
                self._load_error = (
                    f"Trained YOLO weights not found at '{self.model_path}'. "
                    "Train the model using ml/yolo_complaints and place best.pt there."
                )
                raise ModelNotReadyError(self._load_error)
            try:
                from ultralytics import YOLO
            except ImportError as exc:
                self._load_error = (
                    f"Ultralytics runtime is not installed ({exc}). "
                    "Install web/backend/requirements-ml.txt in a Python 3.10-3.12 environment."
                )
                raise ModelNotReadyError(self._load_error) from exc

            try:
                self._model = YOLO(str(self.model_path))
                self._load_error = None
                return self._model
            except Exception as exc:
                self._load_error = f"Failed to load YOLO weights from '{self.model_path}': {exc}"
                raise ModelNotReadyError(self._load_error) from exc

    def status(self) -> Dict[str, Any]:
        ultralytics_available = True
        try:
            import ultralytics  # noqa: F401
        except ImportError:
            ultralytics_available = False

        weights_present = self.model_path.exists()
        model_ready = self._custom_predictor is not None or (
            ultralytics_available and weights_present and self._load_error is None
        )
        metadata = load_model_metadata(self.model_path.parent)
        return {
            "modelLoaded": model_ready,
            "weightsPresent": weights_present,
            "ultralyticsAvailable": ultralytics_available,
            "modelPath": str(self.model_path),
            "modelName": (metadata or {}).get("baseModel", "yolo11n.pt"),
            "classes": list(self.class_mapping.keys()),
            "metadata": metadata,
            "loadError": self._load_error,
        }

    def analyze_image_bytes(
        self,
        image_bytes: bytes,
        conf: Optional[float] = None,
        iou: Optional[float] = None,
    ) -> Dict[str, Any]:
        if not image_bytes:
            raise InvalidImageError("Image payload is empty.")

        try:
            with Image.open(io.BytesIO(image_bytes)) as img:
                pil_image = img.convert("RGB")
        except (UnidentifiedImageError, OSError, ValueError) as exc:
            raise InvalidImageError("Uploaded file is not a valid image.") from exc

        width, height = pil_image.size
        if width <= 0 or height <= 0:
            raise InvalidImageError("Image has invalid dimensions.")

        conf_val = self.default_conf if conf is None else max(0.05, min(0.95, float(conf)))
        iou_val = self.default_iou if iou is None else max(0.10, min(0.95, float(iou)))

        started = time.perf_counter()
        raw_detections = self._run_inference(pil_image, conf_val, iou_val)
        elapsed_ms = round((time.perf_counter() - started) * 1000.0, 2)

        detections: List[Dict[str, Any]] = []
        for item in sorted(raw_detections, key=lambda d: d.confidence, reverse=True):
            x1, y1, x2, y2 = item.bbox_xyxy
            nx1 = round(max(0.0, min(1.0, x1 / width)), 4)
            ny1 = round(max(0.0, min(1.0, y1 / height)), 4)
            nx2 = round(max(0.0, min(1.0, x2 / width)), 4)
            ny2 = round(max(0.0, min(1.0, y2 / height)), 4)
            mapping = self.class_mapping.get(
                item.class_name,
                {"category": "OTHER", "urgency": "MEDIUM", "guidanceTip": ""},
            )
            detections.append(
                {
                    "classId": int(item.class_id),
                    "className": item.class_name,
                    "displayLabel": format_class_label(item.class_name),
                    "confidence": round(float(item.confidence), 4),
                    "category": mapping.get("category", "OTHER"),
                    "urgency": mapping.get("urgency", "MEDIUM"),
                    "guidanceTip": mapping.get("guidanceTip", ""),
                    "bbox": [round(float(x1), 1), round(float(y1), 1), round(float(x2), 1), round(float(y2), 1)],
                    "normalizedBbox": [nx1, ny1, nx2, ny2],
                }
            )

        if detections:
            primary = detections[0]
            highest_urgency_det = max(
                detections,
                key=lambda d: (URGENCY_PRIORITY.get(d["urgency"], 2), d["confidence"]),
            )
            suggested_category = primary["category"]
            suggested_urgency = highest_urgency_det["urgency"]
            guidance_tip = highest_urgency_det.get("guidanceTip") or primary.get("guidanceTip", "")
            top_parts = [
                f"{d['displayLabel']} ({round(d['confidence'] * 100)}%)"
                for d in detections[:3]
            ]
            summary = f"YOLO detected {', '.join(top_parts)}."
        else:
            suggested_category = None
            suggested_urgency = None
            guidance_tip = "No clear infrastructure defect was detected. Describe the issue clearly so administration can review."
            summary = "No specific infrastructure defect detected in the attached photo."

        metadata = load_model_metadata(self.model_path.parent)
        return {
            "modelName": (metadata or {}).get("baseModel", "yolo11n.pt"),
            "imageWidth": width,
            "imageHeight": height,
            "inferenceMs": elapsed_ms,
            "detections": detections,
            "suggestedCategory": suggested_category,
            "suggestedUrgency": suggested_urgency,
            "summary": summary,
            "guidanceTip": guidance_tip,
        }

    def _run_inference(
        self,
        pil_image: Image.Image,
        conf: float,
        iou: float,
    ) -> List[RawDetection]:
        if self._custom_predictor is not None:
            return list(self._custom_predictor(pil_image, conf, iou, self.imgsz))

        model = self._ensure_model()
        results = model.predict(
            source=pil_image,
            conf=conf,
            iou=iou,
            imgsz=self.imgsz,
            verbose=False,
        )
        if not results:
            return []

        result = results[0]
        names: Dict[int, str] = getattr(result, "names", None) or getattr(model, "names", {})
        boxes = getattr(result, "boxes", None)
        if boxes is None or len(boxes) == 0:
            return []

        parsed: List[RawDetection] = []
        xyxy_list = boxes.xyxy.tolist()
        conf_list = boxes.conf.tolist()
        cls_list = boxes.cls.tolist()
        for coords, score, cls_idx in zip(xyxy_list, conf_list, cls_list):
            cid = int(cls_idx)
            cname = str(names.get(cid, f"class_{cid}"))
            parsed.append(
                RawDetection(
                    class_id=cid,
                    class_name=cname,
                    confidence=float(score),
                    bbox_xyxy=[float(v) for v in coords],
                )
            )
        return parsed


vision_service = ComplaintVisionService()

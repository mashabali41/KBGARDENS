"""FastAPI endpoints for YOLO11 complaint photo analysis."""

from __future__ import annotations

import base64
import binascii
from typing import Any, Dict, Optional

from fastapi import APIRouter, Depends, HTTPException, Query, Request, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from google.auth.transport import requests as google_requests
from google.oauth2 import id_token as google_id_token

from .config import FIREBASE_PROJECT_ID, YOLO_REQUIRE_FIREBASE_AUTH
from .yolo_service import (
    ComplaintVisionService,
    InvalidImageError,
    ModelNotReadyError,
    format_class_label,
    vision_service as default_vision_service,
)

MAX_IMAGE_BYTES = 10 * 1024 * 1024
_bearer = HTTPBearer(auto_error=False)
_google_request = google_requests.Request()

router = APIRouter(prefix="/api/v1/complaints", tags=["complaint-vision"])


def get_vision_service() -> ComplaintVisionService:
    return default_vision_service


def verify_optional_firebase_caller(
    credentials: Optional[HTTPAuthorizationCredentials] = Depends(_bearer),
) -> Optional[Dict[str, Any]]:
    if not YOLO_REQUIRE_FIREBASE_AUTH:
        return None
    if not credentials or not credentials.credentials:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Firebase Bearer token is required.",
        )
    try:
        audience = FIREBASE_PROJECT_ID or None
        return google_id_token.verify_firebase_token(
            credentials.credentials,
            _google_request,
            audience=audience,
        )
    except Exception as exc:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail=f"Invalid Firebase ID token: {exc}",
        ) from exc


def _decode_base64_image(raw_value: str) -> bytes:
    cleaned = raw_value.strip()
    if "," in cleaned and cleaned.lower().startswith("data:image/"):
        cleaned = cleaned.split(",", 1)[1]
    if not cleaned:
        raise InvalidImageError("imageBase64 must not be empty.")
    try:
        return base64.b64decode(cleaned, validate=True)
    except (binascii.Error, ValueError) as exc:
        raise InvalidImageError("Invalid Base64 image payload.") from exc


@router.get("/vision-classes")
def list_vision_classes(
    service: ComplaintVisionService = Depends(get_vision_service),
) -> Dict[str, Any]:
    classes = [
        {
            "classId": idx,
            "className": name,
            "displayLabel": format_class_label(name),
            **meta,
        }
        for idx, (name, meta) in enumerate(service.class_mapping.items())
    ]
    return {
        "modelStatus": service.status(),
        "classes": classes,
    }


@router.post("/analyze-photo")
async def analyze_complaint_photo(
    request: Request,
    conf: Optional[float] = Query(default=None, ge=0.05, le=0.95),
    iou: Optional[float] = Query(default=None, ge=0.10, le=0.95),
    _caller: Optional[Dict[str, Any]] = Depends(verify_optional_firebase_caller),
    service: ComplaintVisionService = Depends(get_vision_service),
) -> Dict[str, Any]:
    content_type = (request.headers.get("content-type") or "").lower()
    effective_conf = conf
    effective_iou = iou

    if "application/json" in content_type:
        try:
            body = await request.json()
        except Exception as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid JSON request body.") from exc
        if not isinstance(body, dict) or not isinstance(body.get("imageBase64"), str):
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="JSON payload must include string field 'imageBase64'.",
            )
        if effective_conf is None and body.get("conf") is not None:
            effective_conf = float(body["conf"])
        if effective_iou is None and body.get("iou") is not None:
            effective_iou = float(body["iou"])
        try:
            image_bytes = _decode_base64_image(body["imageBase64"])
        except InvalidImageError as exc:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc)) from exc
    else:
        image_bytes = await request.body()

    if len(image_bytes) > MAX_IMAGE_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail="Image exceeds 10 MB limit.",
        )

    try:
        return service.analyze_image_bytes(image_bytes, conf=effective_conf, iou=effective_iou)
    except InvalidImageError as exc:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc)) from exc
    except ModelNotReadyError as exc:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=str(exc),
        ) from exc

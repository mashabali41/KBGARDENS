"""FastAPI endpoints for YOLO11 complaint photo analysis."""

from __future__ import annotations

import base64
import binascii
import time
from typing import Any, Dict, Optional

from fastapi import APIRouter, Depends, HTTPException, Query, Request, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from google.auth.transport import requests as google_requests
from google.oauth2 import id_token as google_id_token

from .config import (
    FIREBASE_PROJECT_ID,
    VISION_CACHE_TTL_SECONDS,
    VISION_RATE_LIMIT_PER_MIN,
    YOLO_REQUIRE_FIREBASE_AUTH,
)
from .redis_cache import (
    VisionRedisCache,
    build_vision_cache_key,
    vision_cache as default_vision_cache,
)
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


def get_vision_cache() -> VisionRedisCache:
    return default_vision_cache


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
    cache: VisionRedisCache = Depends(get_vision_cache),
) -> Dict[str, Any]:
    cache_key = f"kb:vision:classes:{len(service.class_mapping)}:{service.model_path}"
    cached = cache.get_json(cache_key)
    if cached is not None:
        return cached
    classes = [
        {
            "classId": idx,
            "className": name,
            "displayLabel": format_class_label(name),
            **meta,
        }
        for idx, (name, meta) in enumerate(service.class_mapping.items())
    ]
    payload = {
        "modelStatus": service.status(),
        "classes": classes,
    }
    cache.set_json(cache_key, payload, ttl_seconds=300)
    return payload


@router.post("/analyze-photo")
async def analyze_complaint_photo(
    request: Request,
    conf: Optional[float] = Query(default=None, ge=0.05, le=0.95),
    iou: Optional[float] = Query(default=None, ge=0.10, le=0.95),
    caller: Optional[Dict[str, Any]] = Depends(verify_optional_firebase_caller),
    service: ComplaintVisionService = Depends(get_vision_service),
    cache: VisionRedisCache = Depends(get_vision_cache),
) -> Dict[str, Any]:
    client_host = request.client.host if request.client else "anonymous"
    caller_key = str((caller or {}).get("uid") or client_host)
    if VISION_RATE_LIMIT_PER_MIN > 0:
        recent_requests = cache.increment_with_ttl(f"kb:vision:rl:{caller_key}", ttl_seconds=60)
        if recent_requests > VISION_RATE_LIMIT_PER_MIN:
            raise HTTPException(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                detail="Too many photo scans in a short time. Please wait a moment and retry.",
                headers={"Retry-After": "15"},
            )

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

    cache_key = build_vision_cache_key(image_bytes, effective_conf, effective_iou)
    lookup_started = time.perf_counter()
    cached_result = cache.get_json(cache_key)
    if cached_result is not None:
        return {
            **cached_result,
            "cacheHit": True,
            "inferenceMs": round((time.perf_counter() - lookup_started) * 1000.0, 2),
        }

    try:
        analysis = service.analyze_image_bytes(image_bytes, conf=effective_conf, iou=effective_iou)
    except InvalidImageError as exc:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc)) from exc
    except ModelNotReadyError as exc:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=str(exc),
        ) from exc

    cache.set_json(cache_key, analysis, ttl_seconds=VISION_CACHE_TTL_SECONDS)
    return {
        **analysis,
        "cacheHit": False,
    }

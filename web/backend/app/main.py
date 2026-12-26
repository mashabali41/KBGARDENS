"""FastAPI entry point for KB Gardens backend services (including YOLO11 complaint vision)."""

from __future__ import annotations

from typing import Any, Dict

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from .redis_cache import vision_cache
from .routes_vision import router as vision_router
from .yolo_service import vision_service

app = FastAPI(
    title="KB Gardens Backend & YOLO11 Vision API",
    version="1.0.0",
    description="Complaint infrastructure photo detection and society backend API for KB Gardens.",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(vision_router)


@app.get("/health")
def health_check() -> Dict[str, Any]:
    vision_status = vision_service.status()
    return {
        "status": "ok",
        "service": "kb-gardens-vision-api",
        "vision": vision_status,
        "redis": vision_cache.status(),
    }

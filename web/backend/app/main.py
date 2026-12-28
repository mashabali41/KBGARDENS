"""FastAPI entry point for KB Gardens backend services (society REST API + YOLO11 complaint vision)."""

from __future__ import annotations

import logging
from contextlib import asynccontextmanager
from typing import Any, Dict

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from .config import AUTO_SEED_ON_STARTUP
from .db import ensure_indexes, get_db, seed_database
from .redis_cache import vision_cache
from .routes_auth import router as auth_router
from .routes_billing import router as billing_router
from .routes_complaints import router as complaints_router
from .routes_society import router as society_router
from .routes_vision import router as vision_router
from .yolo_service import vision_service

logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(_app: FastAPI):
    if AUTO_SEED_ON_STARTUP:
        try:
            db = get_db()
            ensure_indexes(db)
            seed_database(db)
        except Exception as exc:
            logger.warning("MongoDB startup init/seed skipped: %s", exc)
    yield


app = FastAPI(
    title="KB Gardens Backend & YOLO11 Vision API",
    version="1.0.0",
    description="Complaint infrastructure photo detection and society backend API for KB Gardens.",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(vision_router)
app.include_router(auth_router)
app.include_router(society_router)
app.include_router(billing_router)
app.include_router(complaints_router)


@app.get("/health")
def health_check() -> Dict[str, Any]:
    vision_status = vision_service.status()
    return {
        "status": "ok",
        "service": "kb-gardens-backend-api",
        "vision": vision_status,
        "redis": vision_cache.status(),
    }

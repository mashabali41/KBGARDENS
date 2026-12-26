import os
from pathlib import Path
from dotenv import load_dotenv

BASE_DIR = Path(__file__).resolve().parent.parent
PROJECT_ROOT = BASE_DIR.parent.parent
ASSETS_DIR = PROJECT_ROOT / "app" / "src" / "main" / "assets"
UPLOADS_DIR = BASE_DIR / "uploads"

load_dotenv(BASE_DIR / ".env")

MODELS_DIR: Path = BASE_DIR / "models"
DEFAULT_YOLO_MODEL_PATH = MODELS_DIR / "best.pt"
DEFAULT_YOLO_MAPPING_PATH = PROJECT_ROOT / "ml" / "yolo_complaints" / "class_complaint_mapping.json"

MONGO_URI: str = os.getenv("MONGO_URI", "mongodb://127.0.0.1:27017")
MONGO_DB_NAME: str = os.getenv("MONGO_DB_NAME", "kb_gardens")
JWT_SECRET: str = os.getenv("JWT_SECRET", "kb-gardens-dev-jwt-secret-key-2026")
JWT_EXPIRE_HOURS: int = int(os.getenv("JWT_EXPIRE_HOURS", "72"))
GEMINI_API_KEY: str = os.getenv("GEMINI_API_KEY", "").strip()
PAYMENT_GATEWAY_WEBHOOK_SECRET: str = os.getenv(
    "PAYMENT_GATEWAY_WEBHOOK_SECRET", "kb_gardens_dev_webhook_secret"
)
AUTO_SEED_ON_STARTUP: bool = os.getenv("AUTO_SEED_ON_STARTUP", "true").lower() == "true"

YOLO_MODEL_PATH: Path = Path(os.getenv("YOLO_MODEL_PATH", str(DEFAULT_YOLO_MODEL_PATH)))
YOLO_CLASS_MAPPING_PATH: Path = Path(
    os.getenv("YOLO_CLASS_MAPPING_PATH", str(DEFAULT_YOLO_MAPPING_PATH))
)
YOLO_CONF_THRESHOLD: float = float(os.getenv("YOLO_CONF_THRESHOLD", "0.28"))
YOLO_IOU_THRESHOLD: float = float(os.getenv("YOLO_IOU_THRESHOLD", "0.45"))
YOLO_IMGSZ: int = int(os.getenv("YOLO_IMGSZ", "640"))
YOLO_REQUIRE_FIREBASE_AUTH: bool = os.getenv("YOLO_REQUIRE_FIREBASE_AUTH", "false").lower() == "true"
FIREBASE_PROJECT_ID: str = os.getenv("FIREBASE_PROJECT_ID", "").strip()

REDIS_URL: str = os.getenv("REDIS_URL", "").strip()
UPSTASH_REDIS_REST_URL: str = os.getenv("UPSTASH_REDIS_REST_URL", "").strip()
UPSTASH_REDIS_REST_TOKEN: str = os.getenv("UPSTASH_REDIS_REST_TOKEN", "").strip()
VISION_CACHE_TTL_SECONDS: int = int(os.getenv("VISION_CACHE_TTL_SECONDS", "3600"))
VISION_RATE_LIMIT_PER_MIN: int = int(os.getenv("VISION_RATE_LIMIT_PER_MIN", "30"))

MODELS_DIR.mkdir(parents=True, exist_ok=True)
UPLOADS_DIR.mkdir(parents=True, exist_ok=True)
(UPLOADS_DIR / "receipts").mkdir(parents=True, exist_ok=True)
(UPLOADS_DIR / "complaints").mkdir(parents=True, exist_ok=True)

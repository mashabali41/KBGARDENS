import os
from pathlib import Path
from dotenv import load_dotenv

BASE_DIR = Path(__file__).resolve().parent.parent
PROJECT_ROOT = BASE_DIR.parent.parent
ASSETS_DIR = PROJECT_ROOT / "app" / "src" / "main" / "assets"
UPLOADS_DIR = BASE_DIR / "uploads"

load_dotenv(BASE_DIR / ".env")

MONGO_URI: str = os.getenv("MONGO_URI", "mongodb://127.0.0.1:27017")
MONGO_DB_NAME: str = os.getenv("MONGO_DB_NAME", "kb_gardens")
JWT_SECRET: str = os.getenv("JWT_SECRET", "kb-gardens-dev-jwt-secret-key-2026")
JWT_EXPIRE_HOURS: int = int(os.getenv("JWT_EXPIRE_HOURS", "72"))
GEMINI_API_KEY: str = os.getenv("GEMINI_API_KEY", "").strip()
PAYMENT_GATEWAY_WEBHOOK_SECRET: str = os.getenv(
    "PAYMENT_GATEWAY_WEBHOOK_SECRET", "kb_gardens_dev_webhook_secret"
)
AUTO_SEED_ON_STARTUP: bool = os.getenv("AUTO_SEED_ON_STARTUP", "true").lower() == "true"

UPLOADS_DIR.mkdir(parents=True, exist_ok=True)
(UPLOADS_DIR / "receipts").mkdir(parents=True, exist_ok=True)
(UPLOADS_DIR / "complaints").mkdir(parents=True, exist_ok=True)

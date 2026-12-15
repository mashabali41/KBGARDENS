"""Standalone idempotent MongoDB seed script for KB Gardens."""
from app.db import ensure_indexes, get_db, seed_database

if __name__ == "__main__":
    db = get_db()
    ensure_indexes(db)
    result = seed_database(db)
    print("MongoDB seed complete:", result or "Collections already populated.")

import hashlib
import json
import secrets
import time
from typing import Any, Dict, Optional

from pymongo import ASCENDING, DESCENDING, MongoClient

from .config import ASSETS_DIR, MONGO_DB_NAME, MONGO_URI

_client: Optional[MongoClient] = None
_db_override: Any = None


def set_db_override(db: Any) -> None:
    """Allows tests to inject an in-memory Mongo-compatible DB."""
    global _db_override
    _db_override = db


def get_db() -> Any:
    global _client
    if _db_override is not None:
        return _db_override
    if _client is None:
        _client = MongoClient(MONGO_URI, serverSelectionTimeoutMS=5000)
    return _client[MONGO_DB_NAME]


def ensure_indexes(db: Any) -> None:
    db.users.create_index([("uid", ASCENDING)], unique=True)
    db.users.create_index([("email", ASCENDING)], unique=True)
    db.plots.create_index([("id", ASCENDING)], unique=True)
    db.plots.create_index([("street", ASCENDING)])
    db.bills.create_index([("id", ASCENDING)], unique=True)
    db.bills.create_index([("plotId", ASCENDING), ("billingMonth", DESCENDING)])
    db.payments.create_index([("id", ASCENDING)], unique=True)
    db.payments.create_index([("billId", ASCENDING)])
    db.payments.create_index([("status", ASCENDING), ("submittedAt", DESCENDING)])
    db.complaints.create_index([("id", ASCENDING)], unique=True)
    db.complaints.create_index([("plotId", ASCENDING), ("createdAt", DESCENDING)])
    db.announcements.create_index([("id", ASCENDING)], unique=True)
    db.listings.create_index([("id", ASCENDING)], unique=True)
    db.listingInquiries.create_index([("id", ASCENDING)], unique=True)
    db.appConfig.create_index([("key", ASCENDING)], unique=True)


def _hash_seed_password(password: str) -> str:
    salt = secrets.token_hex(16)
    dk = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt.encode("utf-8"), 120_000)
    return f"pbkdf2_sha256${salt}${dk.hex()}"


def seed_database(db: Any) -> Dict[str, Any]:
    """
    Idempotently seeds MongoDB with KB Gardens plots (St#1-St#11),
    map config, society FAQ, payment settings, demo Admin & Resident accounts,
    and realistic sample bills, payments, complaints, announcements, and listings.
    """
    now_ms = int(time.time() * 1000)
    day_ms = 24 * 60 * 60 * 1000
    summary: Dict[str, int] = {}

    # 1. Seed 44 Plots from app/src/main/assets/seed_plots.json
    plots_path = ASSETS_DIR / "seed_plots.json"
    if db.plots.count_documents({}) == 0 and plots_path.exists():
        raw_plots = json.loads(plots_path.read_text(encoding="utf-8-sig"))
        for p in raw_plots:
            doc = {
                "id": p["id"],
                "plotNumber": p["plotNumber"],
                "street": p["street"],
                "dimensions": p.get("dimensions", "25x50 ft"),
                "areaMarla": float(p.get("areaMarla", 5.0)),
                "status": p.get("status", "VACANT"),
                "residentUid": None,
                "residentName": None,
                "salePricePkr": 8_500_000.0 if p.get("status") == "FOR_SALE" else 0.0,
                "saleNotes": "Corner / main street 5 Marla residential plot near DHA Phase 6"
                if p.get("status") == "FOR_SALE"
                else "",
            }
            db.plots.insert_one(doc)
        summary["plots"] = len(raw_plots)

    # 2. Seed appConfig: mapMarkers, societyFaq, paymentSettings, bootstrap
    markers_path = ASSETS_DIR / "society_map_markers.json"
    if not db.appConfig.find_one({"key": "mapMarkers"}) and markers_path.exists():
        markers_data = json.loads(markers_path.read_text(encoding="utf-8-sig"))
        db.appConfig.insert_one({"key": "mapMarkers", **markers_data})

    faq_path = ASSETS_DIR / "society_faq.json"
    if not db.appConfig.find_one({"key": "societyFaq"}) and faq_path.exists():
        faq_data = json.loads(faq_path.read_text(encoding="utf-8-sig"))
        db.appConfig.insert_one({"key": "societyFaq", **faq_data})

    if not db.appConfig.find_one({"key": "paymentSettings"}):
        db.appConfig.insert_one(
            {
                "key": "paymentSettings",
                "bankName": "Meezan Bank Limited",
                "bankAccountTitle": "KB Gardens Housing Society",
                "bankAccountNumber": "0214-0105882190",
                "bankIban": "PK42MEZN0002140105882190",
                "raastId": "03005551234",
                "raastTitle": "KB Gardens Society",
                "walletProvider": "Easypaisa / JazzCash",
                "walletAccountTitle": "KB Gardens Society Office",
                "walletNumber": "0300-5551234",
                "paymentInstructions": "Mention your Plot ID (e.g. st1_p1) in transfer remarks and upload a clear receipt screenshot.",
                "updatedAt": now_ms,
                "updatedBy": "admin_1",
            }
        )

    # 3. Seed Demo Admin & Resident accounts if no users exist
    if db.users.count_documents({}) == 0:
        admin_uid = "admin_1"
        resident_uid = "resident_1"
        resident2_uid = "resident_2"

        db.users.insert_many(
            [
                {
                    "uid": admin_uid,
                    "name": "Society Admin",
                    "email": "admin@kbgardens.pk",
                    "phone": "0300-5550001",
                    "cnic": "61101-1234567-1",
                    "role": "admin",
                    "plotId": None,
                    "active": True,
                    "passwordHash": _hash_seed_password("Admin@123"),
                    "createdAt": now_ms - 60 * day_ms,
                },
                {
                    "uid": resident_uid,
                    "name": "Ahmed Khan",
                    "email": "resident@kbgardens.pk",
                    "phone": "0300-5551122",
                    "cnic": "61101-7654321-3",
                    "role": "resident",
                    "plotId": "st1_p1",
                    "active": True,
                    "passwordHash": _hash_seed_password("Resident@123"),
                    "createdAt": now_ms - 45 * day_ms,
                },
                {
                    "uid": resident2_uid,
                    "name": "Sara Malik",
                    "email": "sara@kbgardens.pk",
                    "phone": "0321-5559988",
                    "cnic": "61101-2233445-2",
                    "role": "resident",
                    "plotId": "st2_p2",
                    "active": True,
                    "passwordHash": _hash_seed_password("Resident@123"),
                    "createdAt": now_ms - 30 * day_ms,
                },
            ]
        )
        db.appConfig.update_one(
            {"key": "bootstrap"},
            {"$set": {"key": "bootstrap", "adminInitialized": True, "adminUid": admin_uid, "initializedAt": now_ms}},
            upsert=True,
        )
        db.plots.update_one(
            {"id": "st1_p1"},
            {"$set": {"status": "OCCUPIED", "residentUid": resident_uid, "residentName": "Ahmed Khan"}},
        )
        db.plots.update_one(
            {"id": "st2_p2"},
            {"$set": {"status": "OCCUPIED", "residentUid": resident2_uid, "residentName": "Sara Malik"}},
        )
        summary["users"] = 3

    # 4. Seed Sample Bills (including 3 prior months so >40% anomaly triggers naturally!)
    if db.bills.count_documents({}) == 0:
        sample_bills = [
            {
                "id": "bill_st1_p1_elec_2026_09",
                "plotId": "st1_p1",
                "plotNumber": "1",
                "street": "St#1",
                "residentUid": "resident_1",
                "utilityType": "ELECTRICITY",
                "billingMonth": "2026-09",
                "amountPkr": 9200.0,
                "dueDate": now_ms - 65 * day_ms,
                "status": "PAID",
                "createdAt": now_ms - 80 * day_ms,
                "paidAt": now_ms - 70 * day_ms,
                "notes": "September meter reading",
            },
            {
                "id": "bill_st1_p1_elec_2026_10",
                "plotId": "st1_p1",
                "plotNumber": "1",
                "street": "St#1",
                "residentUid": "resident_1",
                "utilityType": "ELECTRICITY",
                "billingMonth": "2026-10",
                "amountPkr": 9800.0,
                "dueDate": now_ms - 35 * day_ms,
                "status": "PAID",
                "createdAt": now_ms - 50 * day_ms,
                "paidAt": now_ms - 40 * day_ms,
                "notes": "October meter reading",
            },
            {
                "id": "bill_st1_p1_elec_2026_11",
                "plotId": "st1_p1",
                "plotNumber": "1",
                "street": "St#1",
                "residentUid": "resident_1",
                "utilityType": "ELECTRICITY",
                "billingMonth": "2026-11",
                "amountPkr": 9500.0,
                "dueDate": now_ms - 5 * day_ms,
                "status": "PAID",
                "createdAt": now_ms - 20 * day_ms,
                "paidAt": now_ms - 10 * day_ms,
                "notes": "November meter reading",
            },
            {
                "id": "bill_st1_p1_elec_2026_12",
                "plotId": "st1_p1",
                "plotNumber": "1",
                "street": "St#1",
                "residentUid": "resident_1",
                "utilityType": "ELECTRICITY",
                "billingMonth": "2026-12",
                "amountPkr": 16800.0,  # >40% higher than ~9500 avg -> triggers Anomaly Banner!
                "dueDate": now_ms + 7 * day_ms,
                "status": "UNPAID",
                "createdAt": now_ms - 2 * day_ms,
                "paidAt": 0,
                "notes": "December high consumption reading",
            },
            {
                "id": "bill_st1_p1_water_2026_12",
                "plotId": "st1_p1",
                "plotNumber": "1",
                "street": "St#1",
                "residentUid": "resident_1",
                "utilityType": "WATER",
                "billingMonth": "2026-12",
                "amountPkr": 1800.0,
                "dueDate": now_ms - 2 * day_ms,  # Overdue bill
                "status": "UNPAID",
                "createdAt": now_ms - 18 * day_ms,
                "paidAt": 0,
                "notes": "Monthly water supply charges",
            },
            {
                "id": "bill_st1_p1_maint_2026_12",
                "plotId": "st1_p1",
                "plotNumber": "1",
                "street": "St#1",
                "residentUid": "resident_1",
                "utilityType": "MAINTENANCE",
                "billingMonth": "2026-12",
                "amountPkr": 3500.0,
                "dueDate": now_ms + 10 * day_ms,
                "status": "PENDING",
                "createdAt": now_ms - 4 * day_ms,
                "paidAt": 0,
                "notes": "Security, street lights & waste collection",
            },
            {
                "id": "bill_st2_p2_maint_2026_12",
                "plotId": "st2_p2",
                "plotNumber": "2",
                "street": "St#2",
                "residentUid": "resident_2",
                "utilityType": "MAINTENANCE",
                "billingMonth": "2026-12",
                "amountPkr": 3500.0,
                "dueDate": now_ms + 10 * day_ms,
                "status": "UNPAID",
                "createdAt": now_ms - 4 * day_ms,
                "paidAt": 0,
                "notes": "Monthly society maintenance",
            },
        ]
        db.bills.insert_many(sample_bills)
        summary["bills"] = len(sample_bills)

    # 5. Seed Sample Payments
    if db.payments.count_documents({}) == 0:
        sample_payments = [
            {
                "id": "pay_demo_paid_1",
                "billId": "bill_st1_p1_elec_2026_11",
                "plotId": "st1_p1",
                "plotNumber": "1",
                "street": "St#1",
                "residentUid": "resident_1",
                "residentName": "Ahmed Khan",
                "utilityType": "ELECTRICITY",
                "billingMonth": "2026-11",
                "amountPkr": 9500.0,
                "method": "RAAST",
                "gatewayProvider": None,
                "gatewaySessionId": None,
                "gatewayTransactionId": None,
                "checkoutUrl": None,
                "referenceNumber": "RAAST-88492011",
                "receiptUrl": None,
                "status": "PAID",
                "submittedAt": now_ms - 11 * day_ms,
                "reviewedAt": now_ms - 10 * day_ms,
                "reviewedBy": "admin_1",
                "reviewedByName": "Society Admin",
                "rejectionReason": None,
                "receiptNumber": "KBG-2026-1001",
                "receiptGeneratedAt": now_ms - 10 * day_ms,
            },
            {
                "id": "pay_demo_pending_1",
                "billId": "bill_st1_p1_maint_2026_12",
                "plotId": "st1_p1",
                "plotNumber": "1",
                "street": "St#1",
                "residentUid": "resident_1",
                "residentName": "Ahmed Khan",
                "utilityType": "MAINTENANCE",
                "billingMonth": "2026-12",
                "amountPkr": 3500.0,
                "method": "MOBILE_WALLET",
                "gatewayProvider": None,
                "gatewaySessionId": None,
                "gatewayTransactionId": None,
                "checkoutUrl": None,
                "referenceNumber": "EP-7731904421",
                "receiptUrl": None,
                "status": "PENDING",
                "submittedAt": now_ms - 1 * day_ms,
                "reviewedAt": 0,
                "reviewedBy": None,
                "reviewedByName": None,
                "rejectionReason": None,
                "receiptNumber": None,
                "receiptGeneratedAt": 0,
            },
        ]
        db.payments.insert_many(sample_payments)
        summary["payments"] = len(sample_payments)

    # 6. Seed Sample Complaints
    if db.complaints.count_documents({}) == 0:
        sample_complaints = [
            {
                "id": "cmp_demo_1",
                "plotId": "st1_p1",
                "street": "St#1",
                "plotNumber": "1",
                "residentUid": "resident_1",
                "residentName": "Ahmed Khan",
                "category": "WATER",
                "title": "Low water pressure during morning hours",
                "description": "Water supply pressure has been noticeably low between 6 AM and 9 AM on St#1.",
                "photoUrl": None,
                "status": "IN_PROGRESS",
                "adminRemarks": "Plumbing crew scheduled to inspect Street #1 main valve tomorrow at 10 AM.",
                "urgency": "MEDIUM",
                "aiSuggestedCategory": "WATER",
                "aiSuggestedUrgency": "MEDIUM",
                "aiTriageReason": "Matched standard water maintenance keywords.",
                "statusHistory": [
                    {
                        "status": "OPEN",
                        "note": "Complaint submitted by resident.",
                        "updatedByUid": "resident_1",
                        "updatedByName": "Ahmed Khan",
                        "timestamp": now_ms - 3 * day_ms,
                    },
                    {
                        "status": "IN_PROGRESS",
                        "note": "Plumbing crew scheduled to inspect Street #1 main valve tomorrow at 10 AM.",
                        "updatedByUid": "admin_1",
                        "updatedByName": "Society Admin",
                        "timestamp": now_ms - 2 * day_ms,
                    },
                ],
                "createdAt": now_ms - 3 * day_ms,
                "updatedAt": now_ms - 2 * day_ms,
            }
        ]
        db.complaints.insert_many(sample_complaints)
        summary["complaints"] = len(sample_complaints)

    # 7. Seed Announcements
    if db.announcements.count_documents({}) == 0:
        sample_announcements = [
            {
                "id": "ann_demo_1",
                "title": "Scheduled Transformer Maintenance on St#1 - St#4",
                "body": "Electricity feeder inspection will take place this Sunday from 9:00 AM to 12:00 PM. Please keep backup arrangements ready.",
                "category": "MAINTENANCE",
                "priority": "URGENT",
                "pinned": True,
                "authorUid": "admin_1",
                "authorName": "Society Admin",
                "createdAt": now_ms - 2 * day_ms,
            },
            {
                "id": "ann_demo_2",
                "title": "Raast & Online Bill Payment Portal Active",
                "body": "Residents can now pay monthly utility and maintenance bills via Raast, Easypaisa/JazzCash, Bank Transfer, or Online Checkout directly from the Bills tab.",
                "category": "NOTICE",
                "priority": "IMPORTANT",
                "pinned": True,
                "authorUid": "admin_1",
                "authorName": "Society Admin",
                "createdAt": now_ms - 6 * day_ms,
            },
            {
                "id": "ann_demo_3",
                "title": "Jamia Masjid Jummah Khutbah Timing Update",
                "body": "Jummah prayers at Jamia Masjid KB Gardens will begin at 1:15 PM sharp starting this Friday.",
                "category": "EVENT",
                "priority": "NORMAL",
                "pinned": False,
                "authorUid": "admin_1",
                "authorName": "Society Admin",
                "createdAt": now_ms - 9 * day_ms,
            },
        ]
        db.announcements.insert_many(sample_announcements)
        summary["announcements"] = len(sample_announcements)

    # 8. Seed Investment Listings
    if db.listings.count_documents({}) == 0:
        sample_listings = [
            {
                "id": "lst_st1_p4",
                "plotId": "st1_p4",
                "plotNumber": "4",
                "street": "St#1",
                "dimensions": "25x50 ft",
                "areaMarla": 5.0,
                "pricePkr": 8_200_000.0,
                "propertyType": "RESIDENTIAL",
                "purpose": "LIVE",
                "installmentTerms": "50% down payment, balance in 6 quarterly installments",
                "status": "AVAILABLE",
                "estimatedMonthlyRentPkr": 0.0,
                "possessionStatus": "Ready for Possession",
                "description": "Prime 5 Marla residential plot on St#1 near Commercial Parking and Main Gate.",
                "available": True,
                "createdAt": now_ms - 15 * day_ms,
            },
            {
                "id": "lst_st3_p4",
                "plotId": "st3_p4",
                "plotNumber": "4",
                "street": "St#3",
                "dimensions": "25x50 ft",
                "areaMarla": 5.0,
                "pricePkr": 9_500_000.0,
                "propertyType": "COMMERCIAL",
                "purpose": "RENT",
                "installmentTerms": "Full payment or 4-installment builder plan",
                "status": "AVAILABLE",
                "estimatedMonthlyRentPkr": 75_000.0,
                "possessionStatus": "Immediate Possession",
                "description": "High-footfall corner commercial-front plot near Fitness Center and East Boulevard.",
                "available": True,
                "createdAt": now_ms - 12 * day_ms,
            },
            {
                "id": "lst_st6_p4",
                "plotId": "st6_p4",
                "plotNumber": "4",
                "street": "St#6",
                "dimensions": "25x50 ft",
                "areaMarla": 5.0,
                "pricePkr": 7_400_000.0,
                "propertyType": "RESIDENTIAL",
                "purpose": "RESALE",
                "installmentTerms": "12 monthly installments (25% booking)",
                "status": "AVAILABLE",
                "estimatedMonthlyRentPkr": 42_000.0,
                "possessionStatus": "Under Development (6 Months)",
                "description": "Peaceful northern-street plot near Library & Public Building with scenic Margalla orientation.",
                "available": True,
                "createdAt": now_ms - 8 * day_ms,
            },
        ]
        db.listings.insert_many(sample_listings)
        summary["listings"] = len(sample_listings)

    return summary

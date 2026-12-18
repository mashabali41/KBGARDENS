"""Dataset preparation, splitting, and validation utility for KB Gardens YOLO11 complaints.

Usage:
    # 1. Split raw labeled images+labels from dataset/raw_inbox/ into train/val/test and validate:
    python scripts/prepare_dataset.py --split

    # 2. Validate an existing train/val/test dataset without moving files:
    python scripts/prepare_dataset.py --validate-only
"""

from __future__ import annotations

import argparse
import random
import shutil
import sys
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
from typing import Dict, List, Sequence, Tuple

IMAGE_EXTENSIONS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}
BASE_DIR = Path(__file__).resolve().parent.parent
DATASET_DIR = BASE_DIR / "dataset"
RAW_INBOX_DIR = DATASET_DIR / "raw_inbox"
CLASSES_FILE = BASE_DIR / "classes.txt"


@dataclass
class ValidationReport:
    split_images: Dict[str, int]
    split_boxes: Dict[str, int]
    class_counts: Counter
    warnings: List[str]
    errors: List[str]


def load_classes(classes_path: Path = CLASSES_FILE) -> List[str]:
    if not classes_path.exists():
        raise FileNotFoundError(f"Classes file not found: {classes_path}")
    classes = [line.strip() for line in classes_path.read_text(encoding="utf-8").splitlines() if line.strip()]
    if not classes:
        raise ValueError(f"No classes defined in {classes_path}")
    return classes


def find_images(directory: Path) -> List[Path]:
    if not directory.exists():
        return []
    return sorted(
        p for p in directory.iterdir()
        if p.is_file() and p.suffix.lower() in IMAGE_EXTENSIONS
    )


def validate_label_file(label_path: Path, num_classes: int) -> Tuple[List[int], List[str]]:
    """Validate a YOLO .txt annotation file and return (class_ids, errors)."""
    class_ids: List[int] = []
    errors: List[str] = []

    raw_lines = label_path.read_text(encoding="utf-8").splitlines()
    for line_no, raw_line in enumerate(raw_lines, start=1):
        line = raw_line.strip()
        if not line:
            continue
        parts = line.split()
        if len(parts) != 5:
            errors.append(
                f"{label_path.name}:{line_no}: expected 5 values (class cx cy w h), got {len(parts)}"
            )
            continue

        try:
            class_id = int(parts[0])
        except ValueError:
            errors.append(f"{label_path.name}:{line_no}: invalid integer class_id '{parts[0]}'")
            continue

        if class_id < 0 or class_id >= num_classes:
            errors.append(
                f"{label_path.name}:{line_no}: class_id {class_id} out of range [0, {num_classes - 1}]"
            )
            continue

        try:
            cx, cy, w, h = (float(v) for v in parts[1:])
        except ValueError:
            errors.append(f"{label_path.name}:{line_no}: non-numeric bbox coordinate")
            continue

        if not (0.0 <= cx <= 1.0 and 0.0 <= cy <= 1.0):
            errors.append(
                f"{label_path.name}:{line_no}: center ({cx}, {cy}) must be normalized in [0, 1]"
            )
            continue
        if not (0.0 < w <= 1.0 and 0.0 < h <= 1.0):
            errors.append(
                f"{label_path.name}:{line_no}: width/height ({w}, {h}) must be in (0, 1]"
            )
            continue

        class_ids.append(class_id)

    return class_ids, errors


def split_raw_inbox(
    dataset_dir: Path,
    train_ratio: float,
    val_ratio: float,
    test_ratio: float,
    seed: int,
    move_files: bool,
) -> Tuple[int, List[str]]:
    """Split labeled image/label pairs from raw_inbox into images/{split} and labels/{split}."""
    inbox = dataset_dir / "raw_inbox"
    images = find_images(inbox)
    if not images:
        return 0, [f"No images found in {inbox}"]

    ratio_sum = train_ratio + val_ratio + test_ratio
    if abs(ratio_sum - 1.0) > 1e-4:
        raise ValueError(f"Split ratios must sum to 1.0, got {ratio_sum:.4f}")

    pairs: List[Tuple[Path, Path | None]] = []
    warnings: List[str] = []
    for img_path in images:
        lbl_path = inbox / f"{img_path.stem}.txt"
        if not lbl_path.exists():
            # Also check raw_inbox/labels/<stem>.txt for Roboflow/Label Studio exports
            alt_lbl = inbox / "labels" / f"{img_path.stem}.txt"
            lbl_path = alt_lbl if alt_lbl.exists() else None
        if lbl_path is None:
            warnings.append(f"raw_inbox/{img_path.name}: no matching .txt label (treated as negative background)")
        pairs.append((img_path, lbl_path))

    rng = random.Random(seed)
    rng.shuffle(pairs)

    n_total = len(pairs)
    n_train = max(1, int(n_total * train_ratio)) if n_total >= 3 else n_total
    n_val = int(n_total * val_ratio)
    if n_total >= 3 and n_val == 0 and val_ratio > 0:
        n_val = 1
        n_train = max(1, n_total - n_val - (1 if test_ratio > 0 else 0))

    split_buckets = {
        "train": pairs[:n_train],
        "val": pairs[n_train : n_train + n_val],
        "test": pairs[n_train + n_val :],
    }

    transfer = shutil.move if move_files else shutil.copy2
    transferred = 0
    for split_name, items in split_buckets.items():
        img_dest_dir = dataset_dir / "images" / split_name
        lbl_dest_dir = dataset_dir / "labels" / split_name
        img_dest_dir.mkdir(parents=True, exist_ok=True)
        lbl_dest_dir.mkdir(parents=True, exist_ok=True)

        for img_path, lbl_path in items:
            transfer(str(img_path), str(img_dest_dir / img_path.name))
            if lbl_path is not None and lbl_path.exists():
                transfer(str(lbl_path), str(lbl_dest_dir / f"{img_path.stem}.txt"))
            else:
                (lbl_dest_dir / f"{img_path.stem}.txt").write_text("", encoding="utf-8")
            transferred += 1

    return transferred, warnings


def validate_dataset(dataset_dir: Path, classes: Sequence[str]) -> ValidationReport:
    split_images: Dict[str, int] = {}
    split_boxes: Dict[str, int] = {}
    class_counts: Counter = Counter()
    warnings: List[str] = []
    errors: List[str] = []

    for split_name in ("train", "val", "test"):
        img_dir = dataset_dir / "images" / split_name
        lbl_dir = dataset_dir / "labels" / split_name
        images = find_images(img_dir)
        split_images[split_name] = len(images)
        split_boxes[split_name] = 0

        image_stems = {p.stem for p in images}
        if lbl_dir.exists():
            for lbl in sorted(lbl_dir.glob("*.txt")):
                if lbl.stem not in image_stems:
                    warnings.append(f"{split_name}/labels/{lbl.name} has no matching image in {split_name}/images")

        for img_path in images:
            if img_path.stat().st_size == 0:
                errors.append(f"{split_name}/images/{img_path.name} is empty (0 bytes)")
                continue

            lbl_path = lbl_dir / f"{img_path.stem}.txt"
            if not lbl_path.exists():
                warnings.append(f"{split_name}/images/{img_path.name} missing label file {lbl_path.name}")
                continue

            ids, lbl_errors = validate_label_file(lbl_path, len(classes))
            errors.extend(lbl_errors)
            split_boxes[split_name] += len(ids)
            for cid in ids:
                class_counts[cid] += 1

    return ValidationReport(
        split_images=split_images,
        split_boxes=split_boxes,
        class_counts=class_counts,
        warnings=warnings,
        errors=errors,
    )


def print_report(report: ValidationReport, classes: Sequence[str]) -> None:
    print("\n=== KB Gardens YOLO Dataset Report ===")
    for split_name in ("train", "val", "test"):
        print(
            f"  {split_name:<5}: {report.split_images.get(split_name, 0):>4} images | "
            f"{report.split_boxes.get(split_name, 0):>5} bboxes"
        )

    print("\nPer-class bounding box counts:")
    for cid, name in enumerate(classes):
        count = report.class_counts.get(cid, 0)
        marker = "  <-- NEEDS SAMPLES" if count == 0 else ""
        print(f"  [{cid}] {name:<24} {count:>5}{marker}")

    if report.warnings:
        print(f"\nWarnings ({len(report.warnings)}):")
        for w in report.warnings[:20]:
            print(f"  ! {w}")
        if len(report.warnings) > 20:
            print(f"  ... and {len(report.warnings) - 20} more warnings")

    if report.errors:
        print(f"\nErrors ({len(report.errors)}):")
        for err in report.errors[:30]:
            print(f"  x {err}")
        if len(report.errors) > 30:
            print(f"  ... and {len(report.errors) - 30} more errors")
    else:
        print("\nValidation status: OK (0 label errors)")


def main() -> int:
    parser = argparse.ArgumentParser(description="Prepare and validate KB Gardens YOLO dataset.")
    parser.add_argument("--dataset-dir", type=Path, default=DATASET_DIR)
    parser.add_argument("--classes-file", type=Path, default=CLASSES_FILE)
    parser.add_argument("--split", action="store_true", help="Split dataset/raw_inbox into train/val/test.")
    parser.add_argument("--move", action="store_true", help="Move files from raw_inbox instead of copying.")
    parser.add_argument("--train-ratio", type=float, default=0.75)
    parser.add_argument("--val-ratio", type=float, default=0.15)
    parser.add_argument("--test-ratio", type=float, default=0.10)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--allow-empty", action="store_true", help="Exit 0 even if train/val sets are empty.")
    args = parser.parse_args()

    classes = load_classes(args.classes_file)
    if args.split:
        count, split_warnings = split_raw_inbox(
            dataset_dir=args.dataset_dir,
            train_ratio=args.train_ratio,
            val_ratio=args.val_ratio,
            test_ratio=args.test_ratio,
            seed=args.seed,
            move_files=args.move,
        )
        print(f"Processed {count} image(s) from raw_inbox.")
        for w in split_warnings[:10]:
            print(f"  ! {w}")

    report = validate_dataset(args.dataset_dir, classes)
    print_report(report, classes)

    if report.errors:
        return 1
    if not args.allow_empty and (report.split_images.get("train", 0) == 0 or report.split_images.get("val", 0) == 0):
        print("\nNote: train and val splits need labeled images before training. Re-run with --allow-empty to suppress this exit code.")
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())

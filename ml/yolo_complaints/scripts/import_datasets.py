"""Multi-source YOLO dataset importer, downloader, and class-remapper for KB Gardens.

Supports importing and remapping datasets from:
  - Local directory or .zip export (--local)
  - Roboflow Universe (--roboflow workspace/project/version)
  - Kaggle Datasets (--kaggle owner/dataset-slug)
  - Hugging Face Datasets (--hf org/repo)
  - Direct .zip URL (--url https://...)

Features:
  - Automatically discovers Roboflow (train/images), Ultralytics (images/train), or flat layouts
  - Maps external class names from data.yaml / classes.txt via class_aliases.yaml + --map overrides
  - Converts YOLO segmentation polygons (>5 tokens/line) into tight YOLO bounding boxes
  - Prefixes filenames per source so merging multiple datasets never collides
  - Validates resulting train/val/test dataset with prepare_dataset.py

Examples:
    python scripts/import_datasets.py --local ~/Downloads/potholes.zip --tag rf_potholes
    python scripts/import_datasets.py --local ./my_garbage_export --map "trash_bin=garbage_overflow"
    python scripts/import_datasets.py --roboflow my-ws/civic-issues/1 --roboflow-key "$ROBOFLOW_API_KEY"
    python scripts/import_datasets.py --kaggle owner/pothole-yolo-dataset --tag kaggle_potholes
"""

from __future__ import annotations

import argparse
import os
import random
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
from typing import Dict, List, Optional, Sequence, Tuple

import yaml

from prepare_dataset import (
    BASE_DIR,
    CLASSES_FILE,
    DATASET_DIR,
    IMAGE_EXTENSIONS,
    load_classes,
    print_report,
    validate_dataset,
)

DEFAULT_ALIASES_FILE = BASE_DIR / "class_aliases.yaml"
SPLIT_NAMES = ("train", "val", "test")
SPLIT_DIR_ALIASES = {
    "train": "train",
    "training": "train",
    "val": "val",
    "valid": "val",
    "validation": "val",
    "test": "test",
    "testing": "test",
}


@dataclass
class ImportStats:
    source_tag: str
    images_imported: int
    images_skipped: int
    boxes_remapped: Counter
    unmapped_classes: Counter
    polygon_lines_converted: int


def normalize_label_key(name: str) -> str:
    return (
        name.strip()
        .lower()
        .replace("-", "_")
        .replace(" ", "_")
        .replace("/", "_")
    )


def load_alias_lookup(
    classes: Sequence[str],
    aliases_file: Path = DEFAULT_ALIASES_FILE,
    cli_overrides: Sequence[str] = (),
) -> Dict[str, int]:
    """Build normalized_source_name -> canonical_class_id lookup."""
    name_to_id = {normalize_label_key(c): idx for idx, c in enumerate(classes)}
    lookup: Dict[str, int] = dict(name_to_id)

    if aliases_file.exists():
        raw = yaml.safe_load(aliases_file.read_text(encoding="utf-8")) or {}
        aliases_block = raw.get("aliases", {})
        if isinstance(aliases_block, dict):
            for canonical_name, synonyms in aliases_block.items():
                cid = name_to_id.get(normalize_label_key(canonical_name))
                if cid is None:
                    continue
                lookup[normalize_label_key(canonical_name)] = cid
                if isinstance(synonyms, list):
                    for syn in synonyms:
                        if isinstance(syn, str) and syn.strip():
                            lookup[normalize_label_key(syn)] = cid

    for item in cli_overrides:
        if "=" not in item:
            raise ValueError(f"Invalid --map '{item}'. Expected format: source_name=canonical_class")
        src, dst = item.split("=", 1)
        dst_key = normalize_label_key(dst)
        if dst_key not in name_to_id:
            raise ValueError(
                f"Unknown target class '{dst}' in --map '{item}'. Valid classes: {', '.join(classes)}"
            )
        lookup[normalize_label_key(src)] = name_to_id[dst_key]

    return lookup


def parse_source_class_names(source_root: Path) -> Dict[int, str]:
    """Extract {source_class_id: source_class_name} from data.yaml or classes.txt."""
    for yaml_name in ("data.yaml", "dataset.yaml"):
        for candidate in sorted(source_root.rglob(yaml_name)):
            data = yaml.safe_load(candidate.read_text(encoding="utf-8")) or {}
            names = data.get("names")
            if isinstance(names, list):
                return {idx: str(val) for idx, val in enumerate(names)}
            if isinstance(names, dict):
                parsed: Dict[int, str] = {}
                for k, v in names.items():
                    try:
                        parsed[int(k)] = str(v)
                    except (TypeError, ValueError):
                        continue
                if parsed:
                    return parsed

    for txt_name in ("classes.txt", "obj.names", "_darknet.labels"):
        for candidate in sorted(source_root.rglob(txt_name)):
            lines = [line.strip() for line in candidate.read_text(encoding="utf-8").splitlines() if line.strip()]
            if lines:
                return {idx: val for idx, val in enumerate(lines)}

    return {}


def _find_label_for_image(img_path: Path, split_root: Optional[Path] = None) -> Optional[Path]:
    # 1. Sibling .txt (flat export)
    sibling = img_path.with_suffix(".txt")
    if sibling.exists():
        return sibling

    # 2. Roboflow style: <split>/images/foo.jpg -> <split>/labels/foo.txt
    if img_path.parent.name.lower() == "images":
        lbl = img_path.parent.parent / "labels" / f"{img_path.stem}.txt"
        if lbl.exists():
            return lbl

    # 3. Ultralytics style: images/<split>/foo.jpg -> labels/<split>/foo.txt
    if img_path.parent.parent.name.lower() == "images":
        split_dir = img_path.parent.name
        lbl = img_path.parent.parent.parent / "labels" / split_dir / f"{img_path.stem}.txt"
        if lbl.exists():
            return lbl

    # 4. Split root fallback
    if split_root is not None:
        lbl = split_root / "labels" / f"{img_path.stem}.txt"
        if lbl.exists():
            return lbl
    return None


def discover_split_pairs(source_root: Path) -> Dict[str, List[Tuple[Path, Optional[Path]]]]:
    """Discover image/label pairs grouped by canonical split (train/val/test)."""
    buckets: Dict[str, List[Tuple[Path, Optional[Path]]]] = {s: [] for s in SPLIT_NAMES}
    seen_images = set()

    # Check standard split directories first
    for path in sorted(source_root.rglob("*")):
        if not path.is_file() or path.suffix.lower() not in IMAGE_EXTENSIONS:
            continue
        if path.resolve() in seen_images:
            continue

        parts_lower = [p.lower() for p in path.relative_to(source_root).parts[:-1]]
        detected_split: Optional[str] = None
        for part in reversed(parts_lower):
            if part in SPLIT_DIR_ALIASES:
                detected_split = SPLIT_DIR_ALIASES[part]
                break

        lbl_path = _find_label_for_image(path)
        seen_images.add(path.resolve())
        buckets[detected_split or "train"].append((path, lbl_path))

    # If everything landed in train (e.g. flat folder without splits), split 75/15/10
    if buckets["train"] and not buckets["val"] and not buckets["test"] and len(buckets["train"]) >= 3:
        all_items = list(buckets["train"])
        rng = random.Random(42)
        rng.shuffle(all_items)
        n = len(all_items)
        n_val = max(1, int(n * 0.15))
        n_test = max(1, int(n * 0.10)) if n >= 5 else 0
        n_train = n - n_val - n_test
        buckets["train"] = all_items[:n_train]
        buckets["val"] = all_items[n_train : n_train + n_val]
        buckets["test"] = all_items[n_train + n_val :]

    return buckets


def convert_line_to_bbox(tokens: Sequence[str]) -> Optional[Tuple[int, float, float, float, float, bool]]:
    """Parse YOLO bbox (5 tokens) or YOLO polygon (>5 odd tokens) into (cls, cx, cy, w, h, was_poly)."""
    if len(tokens) < 5:
        return None
    try:
        src_cls = int(float(tokens[0]))
        coords = [float(t) for t in tokens[1:]]
    except ValueError:
        return None

    if len(coords) == 4:
        cx, cy, w, h = coords
        was_poly = False
    elif len(coords) >= 6 and len(coords) % 2 == 0:
        xs = coords[0::2]
        ys = coords[1::2]
        min_x = max(0.0, min(1.0, min(xs)))
        max_x = max(0.0, min(1.0, max(xs)))
        min_y = max(0.0, min(1.0, min(ys)))
        max_y = max(0.0, min(1.0, max(ys)))
        w = max_x - min_x
        h = max_y - min_y
        cx = (min_x + max_x) / 2.0
        cy = (min_y + max_y) / 2.0
        was_poly = True
    else:
        return None

    cx = max(0.0, min(1.0, cx))
    cy = max(0.0, min(1.0, cy))
    w = max(0.0, min(1.0, w))
    h = max(0.0, min(1.0, h))
    if w <= 1e-4 or h <= 1e-4:
        return None
    return src_cls, cx, cy, w, h, was_poly


def remap_label_file(
    label_path: Optional[Path],
    source_names: Dict[int, str],
    alias_lookup: Dict[str, int],
    canonical_classes: Sequence[str],
) -> Tuple[List[str], Counter, Counter, int]:
    """Remap all annotations in a YOLO label file to canonical KB Gardens class IDs."""
    remapped_lines: List[str] = []
    boxes_remapped: Counter = Counter()
    unmapped_classes: Counter = Counter()
    poly_count = 0

    if label_path is None or not label_path.exists():
        return remapped_lines, boxes_remapped, unmapped_classes, poly_count

    for raw_line in label_path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line:
            continue
        parsed = convert_line_to_bbox(line.split())
        if parsed is None:
            continue
        src_cls, cx, cy, w, h, was_poly = parsed
        if was_poly:
            poly_count += 1

        src_name = source_names.get(src_cls)
        if src_name is None:
            # Fallback if source had no data.yaml/classes.txt and class id fits canonical range
            if 0 <= src_cls < len(canonical_classes):
                target_id = src_cls
            else:
                unmapped_classes[f"class_{src_cls}"] += 1
                continue
        else:
            key = normalize_label_key(src_name)
            target_id = alias_lookup.get(key)
            if target_id is None:
                unmapped_classes[src_name] += 1
                continue

        remapped_lines.append(f"{target_id} {cx:.6f} {cy:.6f} {w:.6f} {h:.6f}")
        boxes_remapped[canonical_classes[target_id]] += 1

    return remapped_lines, boxes_remapped, unmapped_classes, poly_count


def import_yolo_directory(
    source_root: Path,
    dataset_dir: Path,
    classes: Sequence[str],
    alias_lookup: Dict[str, int],
    source_tag: str,
    keep_empty_labels: bool = False,
) -> ImportStats:
    """Import and remap a YOLO dataset directory into dataset_dir/{images,labels}/{train,val,test}."""
    source_names = parse_source_class_names(source_root)
    split_pairs = discover_split_pairs(source_root)

    images_imported = 0
    images_skipped = 0
    boxes_remapped: Counter = Counter()
    unmapped_classes: Counter = Counter()
    poly_converted = 0

    safe_tag = "".join(ch if ch.isalnum() or ch in ("_", "-") else "_" for ch in source_tag).strip("_") or "ext"

    for split_name in SPLIT_NAMES:
        img_out_dir = dataset_dir / "images" / split_name
        lbl_out_dir = dataset_dir / "labels" / split_name
        img_out_dir.mkdir(parents=True, exist_ok=True)
        lbl_out_dir.mkdir(parents=True, exist_ok=True)

        for idx, (img_path, lbl_path) in enumerate(split_pairs.get(split_name, [])):
            lines, box_counts, skipped_counts, polys = remap_label_file(
                lbl_path,
                source_names=source_names,
                alias_lookup=alias_lookup,
                canonical_classes=classes,
            )
            unmapped_classes.update(skipped_counts)
            poly_converted += polys

            if not lines and not keep_empty_labels:
                images_skipped += 1
                continue

            dest_stem = f"{safe_tag}__{split_name}__{idx:05d}_{img_path.stem}"
            dest_img = img_out_dir / f"{dest_stem}{img_path.suffix.lower()}"
            dest_lbl = lbl_out_dir / f"{dest_stem}.txt"

            shutil.copy2(img_path, dest_img)
            dest_lbl.write_text("\n".join(lines) + ("\n" if lines else ""), encoding="utf-8")
            boxes_remapped.update(box_counts)
            images_imported += 1

    return ImportStats(
        source_tag=safe_tag,
        images_imported=images_imported,
        images_skipped=images_skipped,
        boxes_remapped=boxes_remapped,
        unmapped_classes=unmapped_classes,
        polygon_lines_converted=poly_converted,
    )


def download_roboflow_dataset(spec: str, api_key: str, work_dir: Path) -> Path:
    """Download a Roboflow Universe dataset ('workspace/project/version') in YOLOv8/11 format."""
    parts = [p.strip() for p in spec.strip("/").split("/") if p.strip()]
    if len(parts) != 3:
        raise ValueError("Roboflow spec must be 'workspace/project/version', e.g. 'my-ws/civic-issues/1'")
    workspace, project_name, version_str = parts
    version_num = int(version_str)
    if not api_key:
        raise ValueError("Roboflow API key required (--roboflow-key or ROBOFLOW_API_KEY env var).")

    try:
        from roboflow import Roboflow
    except ImportError as exc:
        raise RuntimeError(
            "The 'roboflow' package is not installed. Run: pip install roboflow"
        ) from exc

    rf = Roboflow(api_key=api_key)
    project = rf.workspace(workspace).project(project_name)
    dataset = project.version(version_num).download("yolov8", location=str(work_dir / "roboflow_dl"))
    return Path(dataset.location)


def download_kaggle_dataset(slug: str, work_dir: Path) -> Path:
    """Download and extract a Kaggle dataset ('owner/dataset-slug')."""
    dl_dir = work_dir / "kaggle_dl"
    dl_dir.mkdir(parents=True, exist_ok=True)
    cmd = ["kaggle", "datasets", "download", "-d", slug, "-p", str(dl_dir), "--unzip"]
    try:
        result = subprocess.run(cmd, check=False, capture_output=True, text=True)
    except FileNotFoundError as exc:
        raise RuntimeError(
            "Kaggle CLI not found. Install with 'pip install kaggle' and configure ~/.kaggle/kaggle.json "
            "or KAGGLE_USERNAME/KAGGLE_KEY."
        ) from exc

    if result.returncode != 0:
        raise RuntimeError(f"Kaggle download failed: {result.stderr.strip() or result.stdout.strip()}")
    return dl_dir


def download_hf_dataset(repo_id: str, work_dir: Path) -> Path:
    """Download a YOLO-formatted Hugging Face dataset repository snapshot."""
    try:
        from huggingface_hub import snapshot_download
    except ImportError as exc:
        raise RuntimeError(
            "The 'huggingface_hub' package is not installed. Run: pip install huggingface_hub"
        ) from exc

    dl_dir = work_dir / "hf_dl"
    snapshot_download(repo_id=repo_id, repo_type="dataset", local_dir=str(dl_dir))
    for zf in sorted(dl_dir.glob("*.zip")):
        extract_dir = dl_dir / zf.stem
        with zipfile.ZipFile(zf, "r") as z:
            z.extractall(extract_dir)
    return dl_dir


def download_zip_url(url: str, work_dir: Path) -> Path:
    zip_path = work_dir / "download.zip"
    extract_dir = work_dir / "url_dl"
    urllib.request.urlretrieve(url, zip_path)
    with zipfile.ZipFile(zip_path, "r") as z:
        z.extractall(extract_dir)
    return extract_dir


def resolve_local_source(local_path: Path, work_dir: Path) -> Path:
    if not local_path.exists():
        raise FileNotFoundError(f"Local path not found: {local_path}")
    if local_path.is_file() and local_path.suffix.lower() == ".zip":
        extract_dir = work_dir / "local_zip"
        with zipfile.ZipFile(local_path, "r") as z:
            z.extractall(extract_dir)
        return extract_dir
    if local_path.is_dir():
        return local_path
    raise ValueError(f"Unsupported local path (expected folder or .zip): {local_path}")


def print_import_stats(stats: ImportStats) -> None:
    print(f"\n--- Import Summary [{stats.source_tag}] ---")
    print(f"  Images imported : {stats.images_imported}")
    print(f"  Images skipped  : {stats.images_skipped}")
    if stats.polygon_lines_converted:
        print(f"  Polygons -> box : {stats.polygon_lines_converted}")
    if stats.boxes_remapped:
        print("  Remapped boxes  :")
        for cls_name, cnt in stats.boxes_remapped.most_common():
            print(f"    {cls_name:<24} {cnt}")
    if stats.unmapped_classes:
        print("  Unmapped source classes skipped (add via --map if needed):")
        for cls_name, cnt in stats.unmapped_classes.most_common():
            print(f"    {cls_name:<24} {cnt}")


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Import & remap public or local YOLO datasets into KB Gardens dataset/."
    )
    source_group = parser.add_mutually_exclusive_group(required=True)
    source_group.add_argument("--local", type=Path, help="Local YOLO directory or exported .zip file.")
    source_group.add_argument("--roboflow", help="Roboflow dataset 'workspace/project/version'.")
    source_group.add_argument("--kaggle", help="Kaggle dataset 'owner/dataset-slug'.")
    source_group.add_argument("--hf", help="Hugging Face dataset repo 'org/dataset'.")
    source_group.add_argument("--url", help="Direct HTTPS URL to a YOLO dataset .zip archive.")

    parser.add_argument("--tag", default="", help="Filename prefix tag for this dataset source.")
    parser.add_argument("--roboflow-key", default=os.getenv("ROBOFLOW_API_KEY", ""), help="Roboflow API key.")
    parser.add_argument(
        "--map",
        action="append",
        default=[],
        dest="mappings",
        help="Custom class remap rule 'source_class=canonical_class' (repeatable).",
    )
    parser.add_argument("--dataset-dir", type=Path, default=DATASET_DIR)
    parser.add_argument("--classes-file", type=Path, default=CLASSES_FILE)
    parser.add_argument("--aliases-file", type=Path, default=DEFAULT_ALIASES_FILE)
    parser.add_argument(
        "--keep-empty-labels",
        action="store_true",
        help="Keep images that end up with 0 mapped boxes as background negatives.",
    )
    args = parser.parse_args()

    classes = load_classes(args.classes_file)
    alias_lookup = load_alias_lookup(
        classes=classes,
        aliases_file=args.aliases_file,
        cli_overrides=args.mappings,
    )

    with tempfile.TemporaryDirectory() as tmp:
        work_dir = Path(tmp)
        if args.local is not None:
            source_root = resolve_local_source(args.local, work_dir)
            tag = args.tag or args.local.stem
        elif args.roboflow:
            source_root = download_roboflow_dataset(args.roboflow, args.roboflow_key, work_dir)
            tag = args.tag or args.roboflow.replace("/", "_")
        elif args.kaggle:
            source_root = download_kaggle_dataset(args.kaggle, work_dir)
            tag = args.tag or args.kaggle.replace("/", "_")
        elif args.hf:
            source_root = download_hf_dataset(args.hf, work_dir)
            tag = args.tag or args.hf.replace("/", "_")
        else:
            source_root = download_zip_url(args.url, work_dir)
            tag = args.tag or "url_import"

        stats = import_yolo_directory(
            source_root=source_root,
            dataset_dir=args.dataset_dir,
            classes=classes,
            alias_lookup=alias_lookup,
            source_tag=tag,
            keep_empty_labels=args.keep_empty_labels,
        )
        print_import_stats(stats)

    report = validate_dataset(args.dataset_dir, classes)
    print_report(report, classes)
    return 1 if report.errors else 0


if __name__ == "__main__":
    sys.exit(main())

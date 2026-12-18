"""Local / GPU training script for KB Gardens YOLO11 complaint detector.

Example:
    python scripts/train_yolo.py --model yolo11n.pt --epochs 80 --imgsz 640 --batch 16
"""

from __future__ import annotations

import argparse
import json
import shutil
import sys
import tempfile
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict

import yaml

from prepare_dataset import BASE_DIR, CLASSES_FILE, DATASET_DIR, load_classes, print_report, validate_dataset

DEFAULT_BACKEND_MODELS_DIR = BASE_DIR.parent.parent / "web" / "backend" / "models"
DEFAULT_DATA_YAML = BASE_DIR / "data.yaml"
DEFAULT_MAPPING_FILE = BASE_DIR / "class_complaint_mapping.json"


def build_resolved_data_yaml(source_yaml: Path, dataset_dir: Path, temp_dir: Path) -> Path:
    data = yaml.safe_load(source_yaml.read_text(encoding="utf-8"))
    data["path"] = str(dataset_dir.resolve())
    resolved_path = temp_dir / "data_resolved.yaml"
    resolved_path.write_text(yaml.safe_dump(data, sort_keys=False), encoding="utf-8")
    return resolved_path


def extract_metrics(val_results: Any) -> Dict[str, float]:
    box = getattr(val_results, "box", None)
    if box is None:
        return {}
    metrics: Dict[str, float] = {}
    for attr, key in (("map50", "mAP50"), ("map", "mAP50_95"), ("mp", "precision"), ("mr", "recall")):
        val = getattr(box, attr, None)
        if val is not None:
            metrics[key] = round(float(val), 4)
    return metrics


def main() -> int:
    parser = argparse.ArgumentParser(description="Train YOLO11 model on KB Gardens complaint dataset.")
    parser.add_argument("--model", default="yolo11n.pt", help="Base YOLO checkpoint (yolo11n.pt, yolo11s.pt, yolov8n.pt)")
    parser.add_argument("--data", type=Path, default=DEFAULT_DATA_YAML)
    parser.add_argument("--dataset-dir", type=Path, default=DATASET_DIR)
    parser.add_argument("--classes-file", type=Path, default=CLASSES_FILE)
    parser.add_argument("--epochs", type=int, default=80)
    parser.add_argument("--imgsz", type=int, default=640)
    parser.add_argument("--batch", type=int, default=16)
    parser.add_argument("--patience", type=int, default=20)
    parser.add_argument("--device", default="auto", help="Training device: 'auto', 'cpu', '0', etc.")
    parser.add_argument("--workers", type=int, default=4)
    parser.add_argument("--project", type=Path, default=BASE_DIR / "runs")
    parser.add_argument("--name", default="kb_gardens_complaints")
    parser.add_argument("--export-dir", type=Path, default=DEFAULT_BACKEND_MODELS_DIR)
    parser.add_argument("--export-onnx", action="store_true", help="Also export best.onnx alongside best.pt")
    args = parser.parse_args()

    classes = load_classes(args.classes_file)
    report = validate_dataset(args.dataset_dir, classes)
    print_report(report, classes)

    if report.errors:
        print("\nAborting training: fix dataset label errors first.", file=sys.stderr)
        return 1
    if report.split_images.get("train", 0) == 0 or report.split_images.get("val", 0) == 0:
        print(
            "\nAborting training: dataset/images/train and dataset/images/val must contain labeled images.",
            file=sys.stderr,
        )
        return 2

    try:
        import torch
        from ultralytics import YOLO
    except ImportError as exc:
        print(
            f"\nMissing ML dependencies ({exc}). Install with:\n"
            "  pip install -r ../../web/backend/requirements-ml.txt\n"
            "Or run notebooks/KB_Gardens_YOLO11_Complaint_Training.ipynb on Google Colab GPU.",
            file=sys.stderr,
        )
        return 3

    device = args.device
    if device == "auto":
        device = "0" if torch.cuda.is_available() else "cpu"

    print(f"\nStarting training with base={args.model}, device={device}, epochs={args.epochs}, imgsz={args.imgsz}")

    with tempfile.TemporaryDirectory() as tmp:
        resolved_yaml = build_resolved_data_yaml(args.data, args.dataset_dir, Path(tmp))
        model = YOLO(args.model)
        train_results = model.train(
            data=str(resolved_yaml),
            epochs=args.epochs,
            imgsz=args.imgsz,
            batch=args.batch,
            patience=args.patience,
            device=device,
            workers=args.workers,
            project=str(args.project),
            name=args.name,
            exist_ok=True,
            pretrained=True,
            hsv_h=0.015,
            hsv_s=0.6,
            hsv_v=0.4,
            fliplr=0.5,
            mosaic=0.8,
        )

        save_dir = Path(getattr(train_results, "save_dir", args.project / args.name))
        best_weights = save_dir / "weights" / "best.pt"
        if not best_weights.exists():
            best_weights = save_dir / "weights" / "last.pt"
        if not best_weights.exists():
            print(f"Training completed but weights were not found in {save_dir / 'weights'}", file=sys.stderr)
            return 4

        best_model = YOLO(str(best_weights))
        val_results = best_model.val(data=str(resolved_yaml), imgsz=args.imgsz, device=device)
        metrics = extract_metrics(val_results)

        args.export_dir.mkdir(parents=True, exist_ok=True)
        dest_weights = args.export_dir / "best.pt"
        shutil.copy2(best_weights, dest_weights)

        if DEFAULT_MAPPING_FILE.exists():
            shutil.copy2(DEFAULT_MAPPING_FILE, args.export_dir / "class_complaint_mapping.json")

        if args.export_onnx:
            exported_onnx = Path(best_model.export(format="onnx", imgsz=args.imgsz))
            if exported_onnx.exists():
                shutil.copy2(exported_onnx, args.export_dir / "best.onnx")

        metadata = {
            "baseModel": args.model,
            "trainedAt": datetime.now(timezone.utc).isoformat(),
            "imgsz": args.imgsz,
            "epochs": args.epochs,
            "classes": classes,
            "trainImages": report.split_images.get("train", 0),
            "valImages": report.split_images.get("val", 0),
            "metrics": metrics,
        }
        (args.export_dir / "model_metadata.json").write_text(
            json.dumps(metadata, indent=2), encoding="utf-8"
        )

        print(f"\nExported trained weights to: {dest_weights}")
        print(f"Validation metrics: {json.dumps(metrics)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

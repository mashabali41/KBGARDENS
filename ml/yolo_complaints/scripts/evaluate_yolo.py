"""Evaluate a trained KB Gardens YOLO model on val/test splits and sample images.

Example:
    python scripts/evaluate_yolo.py --weights ../../web/backend/models/best.pt --split val
"""

from __future__ import annotations

import argparse
import json
import sys
import tempfile
from pathlib import Path

from prepare_dataset import BASE_DIR, DATASET_DIR
from train_yolo import DEFAULT_BACKEND_MODELS_DIR, DEFAULT_DATA_YAML, build_resolved_data_yaml, extract_metrics


def main() -> int:
    parser = argparse.ArgumentParser(description="Evaluate KB Gardens YOLO complaint model.")
    parser.add_argument("--weights", type=Path, default=DEFAULT_BACKEND_MODELS_DIR / "best.pt")
    parser.add_argument("--data", type=Path, default=DEFAULT_DATA_YAML)
    parser.add_argument("--dataset-dir", type=Path, default=DATASET_DIR)
    parser.add_argument("--split", choices=("val", "test"), default="val")
    parser.add_argument("--imgsz", type=int, default=640)
    parser.add_argument("--conf", type=float, default=0.30)
    parser.add_argument("--sample-dir", type=Path, default=None, help="Optional folder of images to run sample inference.")
    args = parser.parse_args()

    if not args.weights.exists():
        print(f"Weights not found: {args.weights}", file=sys.stderr)
        return 1

    try:
        from ultralytics import YOLO
    except ImportError as exc:
        print(f"Missing ultralytics ({exc}). Install web/backend/requirements-ml.txt first.", file=sys.stderr)
        return 2

    model = YOLO(str(args.weights))

    with tempfile.TemporaryDirectory() as tmp:
        resolved_yaml = build_resolved_data_yaml(args.data, args.dataset_dir, Path(tmp))
        val_results = model.val(data=str(resolved_yaml), split=args.split, imgsz=args.imgsz, conf=args.conf)
        metrics = extract_metrics(val_results)
        print("\nEvaluation metrics:", json.dumps(metrics, indent=2))

    if args.sample_dir and args.sample_dir.exists():
        model.predict(
            source=str(args.sample_dir),
            conf=args.conf,
            imgsz=args.imgsz,
            save=True,
            project=str(BASE_DIR / "runs"),
            name="eval_preview",
            exist_ok=True,
        )
        print(f"Saved annotated previews to {BASE_DIR / 'runs' / 'eval_preview'}")

    return 0


if __name__ == "__main__":
    sys.exit(main())

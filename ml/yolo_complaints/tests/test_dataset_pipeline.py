"""Unit tests for dataset preparation, class-remapping, polygon conversion, and multi-source import."""

from __future__ import annotations

import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

from PIL import Image

SCRIPTS_DIR = Path(__file__).resolve().parent.parent / "scripts"
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

from import_datasets import (  # noqa: E402
    import_yolo_directory,
    load_alias_lookup,
    resolve_local_source,
)
from prepare_dataset import load_classes, split_raw_inbox, validate_dataset  # noqa: E402


def _write_dummy_jpg(path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    Image.new("RGB", (100, 100), color=(90, 120, 140)).save(path, format="JPEG")


class DatasetPipelineTests(unittest.TestCase):
    def setUp(self) -> None:
        self.classes = load_classes()
        self.alias_lookup = load_alias_lookup(self.classes)

    def test_import_roboflow_style_zip_remaps_aliases_and_polygons(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            src_dir = tmp_path / "rf_src"
            src_dir.mkdir(parents=True, exist_ok=True)
            (src_dir / "data.yaml").write_text(
                "names: ['Alligator Crack', 'Litter', 'Pipe Leak', 'person']\n",
                encoding="utf-8",
            )
            _write_dummy_jpg(src_dir / "train" / "images" / "img1.jpg")
            (src_dir / "train" / "labels").mkdir(parents=True, exist_ok=True)
            # Class 0 (Alligator Crack -> road_damage=1) as bbox
            # Class 1 (Litter -> garbage_overflow=2) as 4-point polygon
            # Class 3 (person -> unmapped, should be skipped)
            (src_dir / "train" / "labels" / "img1.txt").write_text(
                "0 0.5 0.5 0.4 0.3\n"
                "1 0.1 0.2 0.3 0.2 0.3 0.6 0.1 0.6\n"
                "3 0.5 0.5 0.2 0.4\n",
                encoding="utf-8",
            )

            _write_dummy_jpg(src_dir / "valid" / "images" / "img2.jpg")
            (src_dir / "valid" / "labels").mkdir(parents=True, exist_ok=True)
            (src_dir / "valid" / "labels" / "img2.txt").write_text(
                "2 0.4 0.4 0.2 0.2\n",
                encoding="utf-8",
            )

            zip_path = tmp_path / "export.zip"
            with zipfile.ZipFile(zip_path, "w") as zf:
                for file in src_dir.rglob("*"):
                    if file.is_file():
                        zf.write(file, file.relative_to(src_dir))

            dataset_dir = tmp_path / "kb_dataset"
            with tempfile.TemporaryDirectory() as extract_tmp:
                resolved = resolve_local_source(zip_path, Path(extract_tmp))
                stats = import_yolo_directory(
                    source_root=resolved,
                    dataset_dir=dataset_dir,
                    classes=self.classes,
                    alias_lookup=self.alias_lookup,
                    source_tag="rf_test",
                )

            self.assertEqual(stats.images_imported, 2)
            self.assertEqual(stats.images_skipped, 0)
            self.assertEqual(stats.polygon_lines_converted, 1)
            self.assertEqual(stats.boxes_remapped["road_damage"], 1)
            self.assertEqual(stats.boxes_remapped["garbage_overflow"], 1)
            self.assertEqual(stats.boxes_remapped["water_leak"], 1)
            self.assertEqual(stats.unmapped_classes["person"], 1)

            report = validate_dataset(dataset_dir, self.classes)
            self.assertEqual(report.errors, [])
            self.assertEqual(report.split_images["train"], 1)
            self.assertEqual(report.split_images["val"], 1)
            self.assertEqual(report.split_boxes["train"], 2)
            self.assertEqual(report.split_boxes["val"], 1)

    def test_cli_map_override_maps_custom_label(self) -> None:
        lookup = load_alias_lookup(
            self.classes,
            cli_overrides=["broken_bulb=streetlight_damage"],
        )
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            src = tmp_path / "custom"
            src.mkdir(parents=True, exist_ok=True)
            (src / "classes.txt").write_text("broken_bulb\n", encoding="utf-8")
            _write_dummy_jpg(src / "images" / "test" / "lamp.jpg")
            (src / "labels" / "test").mkdir(parents=True, exist_ok=True)
            (src / "labels" / "test" / "lamp.txt").write_text(
                "0 0.5 0.5 0.25 0.25\n", encoding="utf-8"
            )

            dataset_dir = tmp_path / "kb_dataset"
            stats = import_yolo_directory(
                source_root=src,
                dataset_dir=dataset_dir,
                classes=self.classes,
                alias_lookup=lookup,
                source_tag="custom_lamp",
            )
            self.assertEqual(stats.boxes_remapped["streetlight_damage"], 1)
            report = validate_dataset(dataset_dir, self.classes)
            self.assertEqual(report.errors, [])
            self.assertEqual(report.split_images["test"], 1)

    def test_split_raw_inbox_and_validate(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            dataset_dir = Path(tmp) / "dataset"
            inbox = dataset_dir / "raw_inbox"
            inbox.mkdir(parents=True, exist_ok=True)
            for idx in range(5):
                _write_dummy_jpg(inbox / f"sample_{idx}.jpg")
                (inbox / f"sample_{idx}.txt").write_text("0 0.5 0.5 0.3 0.3\n", encoding="utf-8")

            count, warnings = split_raw_inbox(
                dataset_dir=dataset_dir,
                train_ratio=0.6,
                val_ratio=0.2,
                test_ratio=0.2,
                seed=42,
                move_files=False,
            )
            self.assertEqual(count, 5)
            self.assertEqual(warnings, [])
            report = validate_dataset(dataset_dir, self.classes)
            self.assertEqual(report.errors, [])
            self.assertEqual(sum(report.split_images.values()), 5)
            self.assertEqual(sum(report.split_boxes.values()), 5)


if __name__ == "__main__":
    unittest.main()

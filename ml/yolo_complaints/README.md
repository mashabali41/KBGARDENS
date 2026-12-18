# KB Gardens — YOLO11 Complaint & Infrastructure Detection Pipeline

## 1. Selected Model: **YOLO11n (`yolo11n.pt`)**

We selected **Ultralytics YOLO11n (Nano)** as the default detection model for KB Gardens:
- **Fast FastAPI CPU & GPU inference**: ~2.6M parameters (`imgsz=640`), ideal for responsive photo analysis when residents attach a complaint image.
- **Fast fine-tuning**: Trains comfortably on a free Google Colab T4 GPU in ~10–25 minutes for typical society datasets (500–2,000 images).
- **Easy scaling**: Pass `--model yolo11s.pt` in `train_yolo.py` or the Colab notebook if you want higher recall on small distant cracks or wires.

---

## 2. Target Classes & App Category Mapping

Defined in `classes.txt`, `data.yaml`, and `class_complaint_mapping.json`:

| Class ID | YOLO Class Name | KB Gardens Category | Suggested Urgency |
|---:|---|---|---|
| `0` | `pothole` | `ROAD` | `MEDIUM` |
| `1` | `road_damage` | `ROAD` | `HIGH` |
| `2` | `garbage_overflow` | `OTHER` | `MEDIUM` |
| `3` | `water_leak` | `WATER` | `HIGH` |
| `4` | `sewerage_overflow` | `SEWERAGE` | `URGENT` |
| `5` | `streetlight_damage` | `ELECTRICITY` | `MEDIUM` |
| `6` | `electrical_hazard` | `ELECTRICITY` | `URGENT` |
| `7` | `gas_meter_leak_damage` | `GAS` | `URGENT` |

---

## 3. Dataset Folder Structure & Labeling Workflow

```text
ml/yolo_complaints/
├── classes.txt
├── data.yaml
├── class_complaint_mapping.json
├── dataset/
│   ├── raw_inbox/          # Drop raw images + YOLO .txt files here before splitting
│   ├── images/
│   │   ├── train/
│   │   ├── val/
│   │   └── test/
│   └── labels/
│       ├── train/
│       ├── val/
│       └── test/
├── scripts/
│   ├── import_datasets.py  # Imports & remaps Roboflow/Kaggle/HF/local YOLO datasets
│   ├── prepare_dataset.py  # Splits raw_inbox (75/15/10) & validates YOLO annotations
│   ├── train_yolo.py       # Local/GPU YOLO11 training + export to web/backend/models/
│   └── evaluate_yolo.py    # Validation mAP + sample predictions
├── class_aliases.yaml      # Maps public dataset labels to KB Gardens' 8 classes
└── notebooks/
    └── KB_Gardens_YOLO11_Complaint_Training.ipynb
```

### Recommended Labeling Workflow
1. **Collect Images (minimum 100–250 images per active class recommended):**
   - Capture real photos around KB Gardens streets/utilities under daylight, shade, and evening conditions, and optionally supplement with public Roboflow Universe / Kaggle datasets for potholes, garbage, water leaks, and broken streetlights.
2. **Annotate in YOLO Format (normalized `class_id cx cy w h`):**
   - Use **Roboflow**, **CVAT**, or **Label Studio** and import `classes.txt` so class IDs `0..7` stay aligned.
   - Export in **YOLOv8 / YOLO11 `.txt` format**.
3. **Import & Validate:**
   - Option A: Put all labeled images + `.txt` files into `dataset/raw_inbox/`, then run:
     ```bash
     cd ml/yolo_complaints
     python scripts/prepare_dataset.py --split
     ```
   - Option B: If Roboflow already split `train/valid/test`, copy images/labels into `dataset/images/{train,val,test}` and `dataset/labels/{train,val,test}` and run:
     ```bash
     python scripts/prepare_dataset.py
     ```
   - Option C (Recommended for public datasets): Use `scripts/import_datasets.py` + `class_aliases.yaml` to automatically remap external class IDs/labels, convert polygon annotations to bounding boxes, prevent filename collisions, and merge multiple datasets:
     ```bash
     cd ml/yolo_complaints
     # From an exported Roboflow/Kaggle/CVAT zip or directory:
     python scripts/import_datasets.py --local path/to/potholes_export.zip --tag rf_potholes

     # With custom class override:
     python scripts/import_datasets.py --local ./waste_export --map "plastic_bag=garbage_overflow" --tag waste

     # Directly from Roboflow Universe, Kaggle, or Hugging Face:
     python scripts/import_datasets.py --roboflow WORKSPACE/PROJECT/1 --roboflow-key "$ROBOFLOW_API_KEY"
     python scripts/import_datasets.py --kaggle OWNER/DATASET-SLUG --tag kaggle_road
     python scripts/import_datasets.py --hf ORG/DATASET-REPO --tag hf_civic
     ```

---

## 4. Training Options

### Option A — Google Colab GPU (Recommended when local machine has no NVIDIA GPU)
1. Zip `ml/yolo_complaints/` (or upload to Google Drive / Roboflow).
2. Open `notebooks/KB_Gardens_YOLO11_Complaint_Training.ipynb` in Google Colab (`Runtime -> Change runtime type -> T4 GPU`).
3. Run all cells to train `yolo11n.pt`, inspect mAP/confusion matrix, and download `best.pt` + `model_metadata.json`.
4. Place `best.pt` and `model_metadata.json` into `web/backend/models/`.

### Option B — Local Python Training (Python 3.10–3.12 recommended for PyTorch/Ultralytics)
```bash
python -m venv .venv-yolo
# Windows PowerShell: .\.venv-yolo\Scripts\Activate.ps1
pip install -r web/backend/requirements-ml.txt

cd ml/yolo_complaints
python scripts/train_yolo.py --model yolo11n.pt --epochs 80 --imgsz 640 --batch 16
python scripts/evaluate_yolo.py --weights ../../web/backend/models/best.pt
```

---

## 5. Serving & Android Integration

Once `web/backend/models/best.pt` is in place, start the FastAPI vision server from `web/backend/`:
```bash
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```
Verify `/health` shows `"modelLoaded": true`. In the Android app (`Submit Complaint` dialog), attaching a photo automatically sends the compressed image to `POST /api/v1/complaints/analyze-photo`, draws bounding boxes on the preview, and auto-suggests the matching KB Gardens category, urgency, and safety tip.

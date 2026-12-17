package com.kbgardens.data.repo;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.annotation.NonNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;

/**
 * Shared image downscaling and JPEG compression utility for Cloud Firestore
 * inline image data URIs (replacing Firebase Storage on the Spark free plan).
 */
public final class ImageCompressionHelper {

    private static final int MAX_IMAGE_DIMENSION_PX = 1280;
    private static final int MAX_FIRESTORE_DIMENSION_PX = 800;
    private static final int FALLBACK_FIRESTORE_DIMENSION_PX = 540;
    private static final int JPEG_QUALITY_PRIMARY = 75;
    private static final int JPEG_QUALITY_FALLBACK = 60;
    private static final int TARGET_MAX_BYTES = 512 * 1024;
    static final int FIRESTORE_MAX_JPEG_BYTES = 240 * 1024;
    private static final String JPEG_DATA_URI_PREFIX = "data:image/jpeg;base64,";

    private ImageCompressionHelper() {
    }

    @NonNull
    static byte[] compressToJpegBytes(
            @NonNull ContentResolver contentResolver,
            @NonNull Uri uri
    ) throws IOException {
        return compressToBoundedJpeg(
                contentResolver,
                uri,
                MAX_IMAGE_DIMENSION_PX,
                TARGET_MAX_BYTES,
                new int[]{JPEG_QUALITY_PRIMARY, JPEG_QUALITY_FALLBACK}
        );
    }

    /**
     * Compresses an image to a bounded JPEG and encodes it as a {@code data:image/jpeg;base64,...}
     * URI safely sized for Cloud Firestore documents (max 240 KB raw JPEG / ~320 KB Base64).
     */
    @NonNull
    public static String compressToFirestoreDataUri(
            @NonNull ContentResolver contentResolver,
            @NonNull Uri uri
    ) throws IOException {
        byte[] jpegBytes = compressToBoundedJpeg(
                contentResolver,
                uri,
                MAX_FIRESTORE_DIMENSION_PX,
                FIRESTORE_MAX_JPEG_BYTES,
                new int[]{72, 56, 42}
        );
        if (jpegBytes.length > FIRESTORE_MAX_JPEG_BYTES) {
            jpegBytes = compressToBoundedJpeg(
                    contentResolver,
                    uri,
                    FALLBACK_FIRESTORE_DIMENSION_PX,
                    FIRESTORE_MAX_JPEG_BYTES,
                    new int[]{52, 38, 28}
            );
        }
        if (jpegBytes.length > FIRESTORE_MAX_JPEG_BYTES) {
            throw new IOException("Selected image is too large to store in Cloud Firestore.");
        }
        return encodeJpegDataUri(jpegBytes);
    }

    @NonNull
    public static String encodeJpegDataUri(@NonNull byte[] jpegBytes) {
        if (jpegBytes.length == 0) {
            throw new IllegalArgumentException("JPEG payload must not be empty.");
        }
        return JPEG_DATA_URI_PREFIX + Base64.getEncoder().encodeToString(jpegBytes);
    }

    @NonNull
    private static byte[] compressToBoundedJpeg(
            @NonNull ContentResolver contentResolver,
            @NonNull Uri uri,
            int maxDimensionPx,
            int maxBytes,
            @NonNull int[] qualities
    ) throws IOException {
        BitmapFactory.Options boundsOptions = new BitmapFactory.Options();
        boundsOptions.inJustDecodeBounds = true;
        try (InputStream boundsStream = contentResolver.openInputStream(uri)) {
            if (boundsStream == null) {
                throw new IOException("Unable to open selected image.");
            }
            BitmapFactory.decodeStream(boundsStream, null, boundsOptions);
        }

        int srcWidth = boundsOptions.outWidth;
        int srcHeight = boundsOptions.outHeight;
        if (srcWidth <= 0 || srcHeight <= 0) {
            throw new IOException("Invalid image dimensions.");
        }

        int sampleSize = 1;
        while ((srcWidth / sampleSize) > maxDimensionPx * 2
                || (srcHeight / sampleSize) > maxDimensionPx * 2) {
            sampleSize *= 2;
        }

        BitmapFactory.Options decodeOptions = new BitmapFactory.Options();
        decodeOptions.inSampleSize = sampleSize;

        Bitmap decodedBitmap;
        try (InputStream imageStream = contentResolver.openInputStream(uri)) {
            if (imageStream == null) {
                throw new IOException("Unable to read selected image.");
            }
            decodedBitmap = BitmapFactory.decodeStream(imageStream, null, decodeOptions);
        }
        if (decodedBitmap == null) {
            throw new IOException("Failed to decode image.");
        }

        Bitmap scaledBitmap = decodedBitmap;
        try {
            int width = decodedBitmap.getWidth();
            int height = decodedBitmap.getHeight();
            int maxDim = Math.max(width, height);
            if (maxDim > maxDimensionPx) {
                float scale = (float) maxDimensionPx / (float) maxDim;
                int targetW = Math.max(1, Math.round(width * scale));
                int targetH = Math.max(1, Math.round(height * scale));
                scaledBitmap = Bitmap.createScaledBitmap(decodedBitmap, targetW, targetH, true);
            }

            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            byte[] result = new byte[0];
            for (int quality : qualities) {
                outputStream.reset();
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, quality, outputStream);
                result = outputStream.toByteArray();
                if (result.length <= maxBytes) {
                    break;
                }
            }
            return result;
        } finally {
            if (scaledBitmap != decodedBitmap) {
                scaledBitmap.recycle();
            }
            decodedBitmap.recycle();
        }
    }
}

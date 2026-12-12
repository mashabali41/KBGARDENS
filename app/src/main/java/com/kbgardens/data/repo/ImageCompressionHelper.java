package com.kbgardens.data.repo;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.annotation.NonNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Shared image downscaling and JPEG compression utility for Firebase Storage uploads.
 */
final class ImageCompressionHelper {

    private static final int MAX_IMAGE_DIMENSION_PX = 1280;
    private static final int JPEG_QUALITY_PRIMARY = 75;
    private static final int JPEG_QUALITY_FALLBACK = 60;
    private static final int TARGET_MAX_BYTES = 512 * 1024;

    private ImageCompressionHelper() {
    }

    @NonNull
    static byte[] compressToJpegBytes(
            @NonNull ContentResolver contentResolver,
            @NonNull Uri uri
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
        while ((srcWidth / sampleSize) > MAX_IMAGE_DIMENSION_PX * 2
                || (srcHeight / sampleSize) > MAX_IMAGE_DIMENSION_PX * 2) {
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
            if (maxDim > MAX_IMAGE_DIMENSION_PX) {
                float scale = (float) MAX_IMAGE_DIMENSION_PX / (float) maxDim;
                int targetW = Math.max(1, Math.round(width * scale));
                int targetH = Math.max(1, Math.round(height * scale));
                scaledBitmap = Bitmap.createScaledBitmap(decodedBitmap, targetW, targetH, true);
            }

            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY_PRIMARY, outputStream);
            byte[] result = outputStream.toByteArray();

            if (result.length > TARGET_MAX_BYTES) {
                outputStream.reset();
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY_FALLBACK, outputStream);
                result = outputStream.toByteArray();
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

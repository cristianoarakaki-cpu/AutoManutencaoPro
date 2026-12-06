package br.com.garagememdia;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class VehiclePhotos {
    private static final int MAX_SIDE = 1200;
    private static final ExecutorService FILES = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private VehiclePhotos() {}

    interface ImportResult {
        void onComplete(boolean success);
    }

    private static AtomicFile file(Context context, String id) {
        if (!id.matches("[a-f0-9-]{36}")) throw new IllegalArgumentException("Identificador de veículo inválido");
        return new AtomicFile(new File(context.getFilesDir(), "vehicle-" + id + ".jpg"));
    }

    static Bitmap load(Context context, String id, boolean thumbnail) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = thumbnail ? 3 : 1;
        try (InputStream input = file(context, id).openRead()) {
            return BitmapFactory.decodeStream(input, null, options);
        } catch (IOException | IllegalArgumentException error) {
            return null;
        }
    }

    static void importPhoto(Context context, String id, Uri source, ImportResult callback) {
        Context app = context.getApplicationContext();
        FILES.execute(() -> {
            boolean saved = false;
            FileOutputStream output = null;
            AtomicFile target = file(app, id);
            Bitmap image = null;
            try {
                image = decode(app.getContentResolver(), source);
                output = target.startWrite();
                if (image == null || !image.compress(Bitmap.CompressFormat.JPEG, 84, output)) {
                    throw new IOException("Imagem inválida");
                }
                target.finishWrite(output);
                saved = true;
            } catch (IOException | RuntimeException error) {
                if (output != null) target.failWrite(output);
                Log.w("GaragemEmDia", "Falha ao importar foto do veículo", error);
            } finally {
                if (image != null) image.recycle();
            }
            boolean result = saved;
            MAIN.post(() -> callback.onComplete(result));
        });
    }

    static void remove(Context context, String id, Runnable callback) {
        Context app = context.getApplicationContext();
        FILES.execute(() -> {
            file(app, id).delete();
            if (callback != null) MAIN.post(callback);
        });
    }

    private static Bitmap decode(ContentResolver resolver, Uri uri) throws IOException {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri), (decoder, info, source) -> {
                int width = info.getSize().getWidth();
                int height = info.getSize().getHeight();
                float scale = Math.min(1f, (float) MAX_SIDE / Math.max(width, height));
                decoder.setTargetSize(Math.max(1, Math.round(width * scale)),
                    Math.max(1, Math.round(height * scale)));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > MAX_SIDE) {
            options.inSampleSize *= 2;
        }
        Bitmap bitmap;
        try (InputStream input = resolver.openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(input, null, options);
        }
        if (bitmap == null) return null;
        int rotation = 0;
        try (InputStream input = resolver.openInputStream(uri)) {
            int orientation = new ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90) rotation = 90;
            if (orientation == ExifInterface.ORIENTATION_ROTATE_180) rotation = 180;
            if (orientation == ExifInterface.ORIENTATION_ROTATE_270) rotation = 270;
        } catch (IOException ignored) {
            // Images without Exif metadata can be rendered directly.
        }
        if (rotation == 0) return bitmap;
        Matrix transform = new Matrix();
        transform.postRotate(rotation);
        Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), transform, true);
        if (rotated != bitmap) bitmap.recycle();
        return rotated;
    }
}

package com.notsavages.dualreveal;

import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class MainActivity extends AppCompatActivity {

    private WebView previewWebView;
    private int pickingSlot = 1; // 1 = bottom, 2 = top

    private final ActivityResultLauncher<String> imagePicker =
        registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri != null) {
                saveAndReloadImage(uri, pickingSlot);
            }
        });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        previewWebView = new WebView(this);
        setContentView(previewWebView);

        WebSettings settings = previewWebView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);

        previewWebView.addJavascriptInterface(new AppBridge(), "AndroidApp");
        previewWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                syncStateToWebView();
            }
        });

        previewWebView.loadUrl("file:///android_asset/studio.html");
    }

    private int readExifRotation(Uri uri) {
        try (InputStream exifStream = getContentResolver().openInputStream(uri)) {
            if (exifStream == null) return 0;
            ExifInterface exif = new ExifInterface(exifStream);
            int orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            );
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    return 90;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    return 180;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    return 270;
                default:
                    return 0;
            }
        } catch (Exception ignored) {
            return 0;
        }
    }

    private void saveAndReloadImage(Uri uri, int slot) {
        try {
            int rotationDegrees = readExifRotation(uri);

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream bStream = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(bStream, null, bounds);
            }

            int maxDim = 2200;
            int sampleSize = 1;
            int longest = Math.max(bounds.outWidth, bounds.outHeight);
            while (longest / (sampleSize * 2) >= maxDim) {
                sampleSize *= 2;
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = sampleSize;
            decodeOpts.inPreferredConfig = Bitmap.Config.ARGB_8888;

            Bitmap decoded;
            try (InputStream dStream = getContentResolver().openInputStream(uri)) {
                decoded = BitmapFactory.decodeStream(dStream, null, decodeOpts);
            }
            if (decoded == null) return;

            if (rotationDegrees != 0) {
                Matrix matrix = new Matrix();
                matrix.postRotate(rotationDegrees);
                Bitmap rotated = Bitmap.createBitmap(
                    decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), matrix, true
                );
                if (rotated != decoded) {
                    decoded.recycle();
                }
                decoded = rotated;
            }

            int w = decoded.getWidth();
            int h = decoded.getHeight();
            if (Math.max(w, h) > maxDim) {
                float scale = (float) maxDim / Math.max(w, h);
                Bitmap resized = Bitmap.createScaledBitmap(
                    decoded, Math.round(w * scale), Math.round(h * scale), true
                );
                if (resized != decoded) {
                    decoded.recycle();
                }
                decoded = resized;
            }

            String filename = (slot == 1) ? "img_bottom.jpg" : "img_top.jpg";
            File outFile = new File(getFilesDir(), filename);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                decoded.compress(Bitmap.CompressFormat.JPEG, 96, fos);
                fos.flush();
            }
            decoded.recycle();

            SharedPreferences prefs = getSharedPreferences("DualRevealPrefs", MODE_PRIVATE);
            SharedPreferences.Editor ed = prefs.edit();
            if (slot == 1) {
                ed.putFloat("b_scale", 1.0f).putFloat("b_px", 0.0f).putFloat("b_py", 0.0f);
            } else {
                ed.putFloat("t_scale", 1.0f).putFloat("t_px", 0.0f).putFloat("t_py", 0.0f);
            }
            ed.putLong("updated_at", System.currentTimeMillis()).apply();

            syncStateToWebView();
            Toast.makeText(
                this,
                (slot == 1 ? "Base" : "Reveal") + " photo saved (EXIF fixed)",
                Toast.LENGTH_SHORT
            ).show();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to load image: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void syncStateToWebView() {
        SharedPreferences prefs = getSharedPreferences("DualRevealPrefs", MODE_PRIVATE);
        String mode = prefs.getString("reveal_mode", "trail");
        int size = prefs.getInt("brush_size", 150);
        long ts = prefs.getLong("updated_at", 0L);

        float bScale = prefs.getFloat("b_scale", 1.0f);
        float bPx = prefs.getFloat("b_px", 0.0f);
        float bPy = prefs.getFloat("b_py", 0.0f);

        float tScale = prefs.getFloat("t_scale", 1.0f);
        float tPx = prefs.getFloat("t_px", 0.0f);
        float tPy = prefs.getFloat("t_py", 0.0f);

        File f1 = new File(getFilesDir(), "img_bottom.jpg");
        File f2 = new File(getFilesDir(), "img_top.jpg");
        String u1 = f1.exists() ? ("file://" + f1.getAbsolutePath() + "?t=" + ts) : "";
        String u2 = f2.exists() ? ("file://" + f2.getAbsolutePath() + "?t=" + ts) : "";

        String js = String.format(
            java.util.Locale.US,
            "javascript:applyFullConfig('%s','%s','%s',%d,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f);",
            u1, u2, mode, size, bScale, bPx, bPy, tScale, tPx, tPy
        );
        previewWebView.evaluateJavascript(js, null);
    }

    public class AppBridge {
        @JavascriptInterface
        public void pickImage(int slot) {
            runOnUiThread(() -> {
                pickingSlot = slot;
                imagePicker.launch("image/*");
            });
        }

        @JavascriptInterface
        public void saveFullConfig(
            String mode, int size,
            float bScale, float bPx, float bPy,
            float tScale, float tPx, float tPy
        ) {
            SharedPreferences prefs = getSharedPreferences("DualRevealPrefs", MODE_PRIVATE);
            prefs.edit()
                .putString("reveal_mode", mode)
                .putInt("brush_size", size)
                .putFloat("b_scale", bScale)
                .putFloat("b_px", bPx)
                .putFloat("b_py", bPy)
                .putFloat("t_scale", tScale)
                .putFloat("t_py", tPy)
                .putFloat("t_px", tPx)
                .putLong("updated_at", System.currentTimeMillis())
                .apply();
        }

        @JavascriptInterface
        public void applyLiveWallpaper() {
            runOnUiThread(() -> {
                try {
                    Intent intent = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
                    intent.putExtra(
                        WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        new ComponentName(MainActivity.this, RevealWallpaperService.class)
                    );
                    startActivity(intent);
                } catch (Exception e) {
                    Intent fallback = new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER);
                    startActivity(fallback);
                }
            });
        }
    }
}

package com.notsavages.dualreveal;

import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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

    private void saveAndReloadImage(Uri uri, int slot) {
        try {
            InputStream is = getContentResolver().openInputStream(uri);
            Bitmap original = BitmapFactory.decodeStream(is);
            if (is != null) is.close();
            if (original == null) return;

            // Downscale safely to max 1600px so it never runs out of memory on older devices
            int maxDim = 1600;
            int w = original.getWidth();
            int h = original.getHeight();
            if (w > maxDim || h > maxDim) {
                float scale = Math.min((float) maxDim / w, (float) maxDim / h);
                original = Bitmap.createScaledBitmap(original, Math.round(w * scale), Math.round(h * scale), true);
            }

            String filename = (slot == 1) ? "img_bottom.jpg" : "img_top.jpg";
            File outFile = new File(getFilesDir(), filename);
            FileOutputStream fos = new FileOutputStream(outFile);
            original.compress(Bitmap.CompressFormat.JPEG, 90, fos);
            fos.flush();
            fos.close();

            SharedPreferences prefs = getSharedPreferences("DualRevealPrefs", MODE_PRIVATE);
            prefs.edit().putLong("updated_at", System.currentTimeMillis()).apply();

            syncStateToWebView();
            Toast.makeText(this, (slot == 1 ? "Base" : "Reveal") + " image updated!", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to load image: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void syncStateToWebView() {
        SharedPreferences prefs = getSharedPreferences("DualRevealPrefs", MODE_PRIVATE);
        String mode = prefs.getString("reveal_mode", "trail");
        int size = prefs.getInt("brush_size", 150);
        long ts = prefs.getLong("updated_at", 0L);

        File f1 = new File(getFilesDir(), "img_bottom.jpg");
        File f2 = new File(getFilesDir(), "img_top.jpg");
        String u1 = f1.exists() ? ("file://" + f1.getAbsolutePath() + "?t=" + ts) : "";
        String u2 = f2.exists() ? ("file://" + f2.getAbsolutePath() + "?t=" + ts) : "";

        String js = String.format("javascript:applyConfig('%s', '%s', '%s', %d);", u1, u2, mode, size);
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
        public void saveSettings(String mode, int size) {
            SharedPreferences prefs = getSharedPreferences("DualRevealPrefs", MODE_PRIVATE);
            prefs.edit()
                .putString("reveal_mode", mode)
                .putInt("brush_size", size)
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

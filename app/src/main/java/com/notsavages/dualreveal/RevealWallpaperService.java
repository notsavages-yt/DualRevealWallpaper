package com.notsavages.dualreveal;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.File;

public class RevealWallpaperService extends WallpaperService {

    @Override
    public Engine onCreateEngine() {
        return new RevealEngine();
    }

    private class RevealEngine extends Engine {
        private WebView webView;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private boolean visible = false;
        private int width = 1080;
        private int height = 1920;
        private long lastLoadedTimestamp = -1L;

        private final Runnable drawRunner = new Runnable() {
            @Override
            public void run() {
                drawFrame();
                if (visible) {
                    handler.postDelayed(this, 16); // ~60 FPS when visible
                }
            }
        };

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            setTouchEventsEnabled(true);

            webView = new WebView(RevealWallpaperService.this);
            WebSettings settings = webView.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setAllowFileAccess(true);

            webView.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageFinished(WebView view, String url) {
                    reloadUserConfig();
                }
            });

            webView.loadUrl("file:///android_asset/wallpaper.html");
        }

        private void reloadUserConfig() {
            SharedPreferences prefs = getSharedPreferences("DualRevealPrefs", MODE_PRIVATE);
            long ts = prefs.getLong("updated_at", 0L);
            if (ts == lastLoadedTimestamp) return;
            lastLoadedTimestamp = ts;

            String mode = prefs.getString("reveal_mode", "trail");
            int size = prefs.getInt("brush_size", 150);

            File f1 = new File(getFilesDir(), "img_bottom.jpg");
            File f2 = new File(getFilesDir(), "img_top.jpg");
            String u1 = f1.exists() ? ("file://" + f1.getAbsolutePath() + "?t=" + ts) : "";
            String u2 = f2.exists() ? ("file://" + f2.getAbsolutePath() + "?t=" + ts) : "";

            String js = String.format("javascript:applyConfig('%s', '%s', '%s', %d);", u1, u2, mode, size);
            webView.evaluateJavascript(js, null);
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            this.width = width;
            this.height = height;
            layoutWebView();
        }

        private void layoutWebView() {
            if (webView == null) return;
            int widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);
            int heightSpec = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY);
            webView.measure(widthSpec, heightSpec);
            webView.layout(0, 0, width, height);
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            this.visible = visible;
            if (visible) {
                reloadUserConfig();
                if (webView != null) {
                    webView.onResume();
                    webView.evaluateJavascript("javascript:setPaused(false);", null);
                }
                handler.removeCallbacks(drawRunner);
                handler.post(drawRunner);
            } else {
                handler.removeCallbacks(drawRunner);
                if (webView != null) {
                    webView.evaluateJavascript("javascript:setPaused(true);", null);
                    webView.onPause();
                }
            }
        }

        @Override
        public void onTouchEvent(MotionEvent event) {
            super.onTouchEvent(event);
            if (webView != null && visible) {
                int action = event.getActionMasked();
                float x = event.getX();
                float y = event.getY();
                if (action == MotionEvent.ACTION_DOWN) {
                    webView.evaluateJavascript("javascript:onNativeTouch('start'," + x + "," + y + ");", null);
                } else if (action == MotionEvent.ACTION_MOVE) {
                    webView.evaluateJavascript("javascript:onNativeTouch('move'," + x + "," + y + ");", null);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    webView.evaluateJavascript("javascript:onNativeTouch('end'," + x + "," + y + ");", null);
                }
            }
        }

        private void drawFrame() {
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas != null && webView != null) {
                    webView.draw(canvas);
                }
            } catch (Exception ignored) {
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas);
                    } catch (Exception ignored) {}
                }
            }
        }

        @Override
        public void onDestroy() {
            super.onDestroy();
            visible = false;
            handler.removeCallbacks(drawRunner);
            if (webView != null) {
                webView.destroy();
                webView = null;
            }
        }
    }
}

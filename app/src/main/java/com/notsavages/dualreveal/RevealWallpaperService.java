package com.notsavages.dualreveal;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.view.MotionEvent;
import android.view.SurfaceHolder;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public class RevealWallpaperService extends WallpaperService {

    @Override
    public Engine onCreateEngine() {
        return new NativeRevealEngine();
    }

    private static class TrailPoint {
        float x, y;
        TrailPoint(float x, float y) { this.x = x; this.y = y; }
    }

    private static class RippleWave {
        float x, y, r, maxR, alpha;
        RippleWave(float x, float y, float r, float maxR, float alpha) {
            this.x = x; this.y = y; this.r = r; this.maxR = maxR; this.alpha = alpha;
        }
    }

    private static class FlipTile {
        final int col, row;
        float flip = 0f, target = 0f;
        FlipTile(int col, int row) { this.col = col; this.row = row; }
    }

    private class NativeRevealEngine extends Engine {
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Random rng = new Random();

        private boolean visible = false;
        private int width = 1080;
        private int height = 2340;
        private long lastLoadedTimestamp = -1L;

        private Bitmap baseBitmap;
        private Bitmap revealBitmap;
        private Bitmap maskBitmap;
        private Canvas maskCanvas;

        private Bitmap scratchBitmap;
        private Canvas scratchCanvas;

        private String mode = "trail";
        private int brushSize = 150;
        private float bScale = 1.0f, bPx = 0.0f, bPy = 0.0f;
        private float tScale = 1.0f, tPx = 0.0f, tPy = 0.0f;

        private boolean pointerActive = false;
        private float pointerX = -9999f, pointerY = -9999f;
        private float smoothX = -9999f, smoothY = -9999f;
        private float curtainX = 0.5f;
        private long lastTapTime = 0L;

        private final List<TrailPoint> trail = new ArrayList<>();
        private final List<RippleWave> ripples = new ArrayList<>();
        private final List<FlipTile> tiles = new ArrayList<>();

        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint topXferPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Runnable frameRunnable = new Runnable() {
            @Override
            public void run() {
                renderFrame();
                if (visible) {
                    handler.postDelayed(this, 16);
                }
            }
        };

        NativeRevealEngine() {
            topXferPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
            initTiles();
        }

        private void initTiles() {
            tiles.clear();
            for (int r = 0; r < 13; r++) {
                for (int c = 0; c < 7; c++) {
                    tiles.add(new FlipTile(c, r));
                }
            }
        }

        private void ensureOffscreenBuffers() {
            if (width <= 0 || height <= 0) return;
            if (maskBitmap != null && (maskBitmap.getWidth() != width || maskBitmap.getHeight() != height)) {
                maskBitmap.recycle();
                maskBitmap = null;
            }
            if (maskBitmap == null) {
                maskBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                maskCanvas = new Canvas(maskBitmap);
            }
            if (scratchBitmap != null && (scratchBitmap.getWidth() != width || scratchBitmap.getHeight() != height)) {
                scratchBitmap.recycle();
                scratchBitmap = null;
            }
            if (scratchBitmap == null) {
                scratchBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                scratchCanvas = new Canvas(scratchBitmap);
            }
        }

        private Bitmap createFallbackBitmap(int colorStart, int colorEnd) {
            Bitmap bm = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            Paint p = new Paint();
            p.setShader(new LinearGradient(0, 0, 720, 1280, colorStart, colorEnd, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 720, 1280, p);
            return bm;
        }

        private void reloadConfigIfNeeded() {
            SharedPreferences prefs = getSharedPreferences("DualRevealPrefs", MODE_PRIVATE);
            long ts = prefs.getLong("updated_at", 0L);
            if (ts == lastLoadedTimestamp && baseBitmap != null && revealBitmap != null) return;
            lastLoadedTimestamp = ts;

            mode = prefs.getString("reveal_mode", "trail");
            brushSize = prefs.getInt("brush_size", 150);

            bScale = prefs.getFloat("b_scale", 1.0f);
            bPx = prefs.getFloat("b_px", 0.0f);
            bPy = prefs.getFloat("b_py", 0.0f);

            tScale = prefs.getFloat("t_scale", 1.0f);
            tPx = prefs.getFloat("t_px", 0.0f);
            tPy = prefs.getFloat("t_py", 0.0f);

            File f1 = new File(getFilesDir(), "img_bottom.jpg");
            File f2 = new File(getFilesDir(), "img_top.jpg");

            if (baseBitmap != null && !baseBitmap.isRecycled()) {
                baseBitmap.recycle();
            }
            if (revealBitmap != null && !revealBitmap.isRecycled()) {
                revealBitmap.recycle();
            }

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;

            baseBitmap = f1.exists()
                ? BitmapFactory.decodeFile(f1.getAbsolutePath(), opts)
                : createFallbackBitmap(Color.parseColor("#090d16"), Color.parseColor("#1e293b"));
            if (baseBitmap == null) {
                baseBitmap = createFallbackBitmap(Color.parseColor("#090d16"), Color.parseColor("#1e293b"));
            }

            revealBitmap = f2.exists()
                ? BitmapFactory.decodeFile(f2.getAbsolutePath(), opts)
                : createFallbackBitmap(Color.parseColor("#b91c1c"), Color.parseColor("#f59e0b"));
            if (revealBitmap == null) {
                revealBitmap = createFallbackBitmap(Color.parseColor("#b91c1c"), Color.parseColor("#f59e0b"));
            }

            if (scratchCanvas != null) {
                scratchCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            }
            for (FlipTile t : tiles) {
                t.flip = 0f;
                t.target = 0f;
            }
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            this.width = Math.max(1, width);
            this.height = Math.max(1, height);
            ensureOffscreenBuffers();
            reloadConfigIfNeeded();
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            this.visible = visible;
            if (visible) {
                ensureOffscreenBuffers();
                reloadConfigIfNeeded();
                handler.removeCallbacks(frameRunnable);
                handler.post(frameRunnable);
            } else {
                handler.removeCallbacks(frameRunnable);
                pointerActive = false;
            }
        }

        @Override
        public void onTouchEvent(MotionEvent event) {
            super.onTouchEvent(event);
            float x = event.getX();
            float y = event.getY();
            int action = event.getActionMasked();

            if (action == MotionEvent.ACTION_DOWN) {
                long now = System.currentTimeMillis();
                if (now - lastTapTime < 320) {
                    if (scratchCanvas != null) {
                        scratchCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
                    }
                    for (FlipTile t : tiles) {
                        t.target = 0f;
                    }
                    ripples.clear();
                }
                lastTapTime = now;
                pointerActive = true;
                pointerX = x;
                pointerY = y;
                if (smoothX < -1000f) {
                    smoothX = x;
                    smoothY = y;
                }
                if ("ripple".equals(mode)) {
                    ripples.add(new RippleWave(x, y, 16f, Math.max(width, height) * 0.72f, 1.0f));
                }
            } else if (action == MotionEvent.ACTION_MOVE) {
                pointerActive = true;
                pointerX = x;
                pointerY = y;

                if ("curtain".equals(mode)) {
                    curtainX = Math.max(0.02f, Math.min(0.98f, x / Math.max(1f, (float) width)));
                } else if ("ripple".equals(mode) && rng.nextFloat() < 0.28f) {
                    ripples.add(new RippleWave(x, y, 12f, brushSize * 2.1f, 0.92f));
                } else if ("scratch".equals(mode) && scratchCanvas != null) {
                    Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
                    sp.setColor(Color.BLACK);
                    scratchCanvas.drawCircle(x, y, brushSize * 0.55f, sp);
                } else if ("tiles".equals(mode)) {
                    float cw = width / 7f;
                    float ch = height / 13f;
                    for (FlipTile t : tiles) {
                        float tx = (t.col + 0.5f) * cw;
                        float ty = (t.row + 0.5f) * ch;
                        if (Math.hypot(x - tx, y - ty) < brushSize * 0.85f) {
                            t.target = 1f;
                        }
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                pointerActive = false;
            }
        }

        private void drawFramedBitmap(Canvas canvas, Bitmap bm, float scale, float px, float py, Paint paint) {
            if (bm == null || bm.isRecycled()) return;
            float iw = bm.getWidth();
            float ih = bm.getHeight();
            float baseScale = Math.max(width / iw, height / ih);
            float finalScale = baseScale * Math.max(0.5f, scale);

            float dw = iw * finalScale;
            float dh = ih * finalScale;

            float cx = width * 0.5f + px * width;
            float cy = height * 0.5f + py * height;

            RectF dst = new RectF(cx - dw * 0.5f, cy - dh * 0.5f, cx + dw * 0.5f, cy + dh * 0.5f);
            canvas.drawBitmap(bm, null, dst, paint);
        }

        private void renderFrame() {
            SurfaceHolder holder = getSurfaceHolder();
            if (holder == null || holder.getSurface() == null || !holder.getSurface().isValid()) return;

            Canvas canvas = null;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    canvas = holder.lockHardwareCanvas();
                }
                if (canvas == null) {
                    canvas = holder.lockCanvas();
                }
                if (canvas == null) return;

                ensureOffscreenBuffers();
                canvas.drawColor(Color.parseColor("#04060c"));

                drawFramedBitmap(canvas, baseBitmap, bScale, bPx, bPy, bitmapPaint);

                maskCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);

                if ("trail".equals(mode)) {
                    if (pointerActive) {
                        if (smoothX < -1000f) { smoothX = pointerX; smoothY = pointerY; }
                        smoothX += (pointerX - smoothX) * 0.24f;
                        smoothY += (pointerY - smoothY) * 0.24f;
                        trail.add(0, new TrailPoint(smoothX, smoothY));
                    } else if (!trail.isEmpty()) {
                        trail.remove(trail.size() - 1);
                    }
                    while (trail.size() > 45) {
                        trail.remove(trail.size() - 1);
                    }

                    for (int i = 0; i < trail.size(); i++) {
                        float t = 1f - (float) i / Math.max(1, trail.size());
                        float r = brushSize * (0.28f + 0.72f * t);
                        maskPaint.setStyle(Paint.Style.FILL);
                        maskPaint.setAlpha(Math.min(255, Math.max(0, Math.round(Math.pow(t, 1.35) * 255))));
                        maskCanvas.drawCircle(trail.get(i).x, trail.get(i).y, r, maskPaint);
                    }

                } else if ("curtain".equals(mode)) {
                    float split = width * curtainX;
                    maskPaint.setStyle(Paint.Style.FILL);
                    maskPaint.setAlpha(255);
                    maskCanvas.drawRect(0, 0, split, height, maskPaint);

                } else if ("spotlight".equals(mode)) {
                    if (pointerX > -100f) {
                        if (smoothX < -1000f) { smoothX = pointerX; smoothY = pointerY; }
                        smoothX += (pointerX - smoothX) * 0.25f;
                        smoothY += (pointerY - smoothY) * 0.25f;
                        maskPaint.setStyle(Paint.Style.FILL);
                        maskPaint.setAlpha(255);
                        maskCanvas.drawCircle(smoothX, smoothY, brushSize * 1.15f, maskPaint);
                    }

                } else if ("ripple".equals(mode)) {
                    Iterator<RippleWave> it = ripples.iterator();
                    while (it.hasNext()) {
                        RippleWave rp = it.next();
                        rp.r += 10f;
                        rp.alpha -= 0.015f;
                        if (rp.alpha <= 0f || rp.r > rp.maxR) {
                            it.remove();
                            continue;
                        }
                        Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                        wavePaint.setStyle(Paint.Style.STROKE);
                        wavePaint.setStrokeWidth(46f);
                        wavePaint.setColor(Color.BLACK);
                        wavePaint.setAlpha(Math.min(255, Math.max(0, Math.round(rp.alpha * 255))));
                        maskCanvas.drawCircle(rp.x, rp.y, rp.r, wavePaint);
                    }

                } else if ("scratch".equals(mode)) {
                    maskCanvas.drawBitmap(scratchBitmap, 0, 0, null);

                } else if ("tiles".equals(mode)) {
                    float cw = width / 7f;
                    float ch = height / 13f;
                    maskPaint.setStyle(Paint.Style.FILL);
                    maskPaint.setAlpha(255);
                    for (FlipTile t : tiles) {
                        t.flip += (t.target - t.flip) * 0.16f;
                        if (t.flip > 0.02f) {
                            float cx = (t.col + 0.5f) * cw;
                            float cy = (t.row + 0.5f) * ch;
                            float hw = cw * 0.48f * t.flip;
                            float hh = ch * 0.48f * t.flip;
                            maskCanvas.drawRect(cx - hw, cy - hh, cx + hw, cy + hh, maskPaint);
                        }
                    }
                }

                Bitmap clipped = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                Canvas cc = new Canvas(clipped);
                cc.drawBitmap(maskBitmap, 0, 0, null);
                drawFramedBitmap(cc, revealBitmap, tScale, tPx, tPy, topXferPaint);

                canvas.drawBitmap(clipped, 0, 0, bitmapPaint);
                clipped.recycle();

                if ("curtain".equals(mode)) {
                    float split = width * curtainX;
                    accentPaint.setStyle(Paint.Style.FILL);
                    accentPaint.setColor(Color.parseColor("#F4C430"));
                    canvas.drawRect(split - 3f, 0f, split + 3f, height, accentPaint);
                } else if ("spotlight".equals(mode) && pointerX > -100f) {
                    accentPaint.setStyle(Paint.Style.STROKE);
                    accentPaint.setStrokeWidth(5f);
                    accentPaint.setColor(Color.parseColor("#D8F4C430"));
                    canvas.drawCircle(smoothX, smoothY, brushSize * 1.15f, accentPaint);
                } else if ("trail".equals(mode) && !trail.isEmpty()) {
                    TrailPoint head = trail.get(0);
                    Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
                    gp.setShader(new RadialGradient(
                        head.x, head.y, brushSize * 1.25f,
                        Color.parseColor("#44FFF5D7"),
                        Color.TRANSPARENT,
                        Shader.TileMode.CLAMP
                    ));
                    canvas.drawCircle(head.x, head.y, brushSize * 1.25f, gp);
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
            handler.removeCallbacks(frameRunnable);
            if (baseBitmap != null && !baseBitmap.isRecycled()) baseBitmap.recycle();
            if (revealBitmap != null && !revealBitmap.isRecycled()) revealBitmap.recycle();
            if (maskBitmap != null && !maskBitmap.isRecycled()) maskBitmap.recycle();
            if (scratchBitmap != null && !scratchBitmap.isRecycled()) scratchBitmap.recycle();
        }
    }
}

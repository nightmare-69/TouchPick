package com.example.touchpick;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TouchView extends View {

    // App state machine
    private static final int STATE_IDLE = 0;
    private static final int STATE_COUNTING = 1;
    private static final int STATE_RESULT = 2;

    private int currentState = STATE_IDLE;

    // Target circle size in pixels
    private static final float BASE_RADIUS = 120f;
    private static final float WINNER_RADIUS = 150f;

    // Helper class for tracking active touch fingers & touch entrance ripples
    private static class FingerPoint {
        int pointerId;
        float x;
        float y;
        float currentRadius = 0f;
        ValueAnimator appearanceAnimator;

        // Requirement 5: Touch entrance ripple animation (0.5s duration)
        float entranceRippleRadius = 0f;
        int entranceRippleAlpha = 0;
        ValueAnimator entranceRippleAnimator;

        FingerPoint(int pointerId, float x, float y) {
            this.pointerId = pointerId;
            this.x = x;
            this.y = y;
        }
    }

    // Requirement 2: Soft Light Glow Radial Blobs
    private static class LightBlob {
        float baseRatioX, baseRatioY;
        float currentX, currentY;
        float radius;
        int centerColor;
        float orbitRadius;
        float speed;
        float phaseOffset;
        Paint paint;

        LightBlob(float baseRatioX, float baseRatioY, float radius, int centerColor, float orbitRadius, float speed, float phaseOffset) {
            this.baseRatioX = baseRatioX;
            this.baseRatioY = baseRatioY;
            this.radius = radius;
            this.centerColor = centerColor;
            this.orbitRadius = orbitRadius;
            this.speed = speed;
            this.phaseOffset = phaseOffset;
            this.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            this.paint.setStyle(Paint.Style.FILL);
        }

        void update(int width, int height, float timeSec) {
            float cx = width * baseRatioX;
            float cy = height * baseRatioY;
            currentX = cx + (float) Math.sin(timeSec * speed + phaseOffset) * orbitRadius;
            currentY = cy + (float) Math.cos(timeSec * speed * 0.8f + phaseOffset) * orbitRadius;

            // Efficient radial gradient shader without expensive blur filters
            RadialGradient shader = new RadialGradient(
                    currentX, currentY, radius,
                    new int[]{centerColor, Color.TRANSPARENT},
                    new float[]{0.0f, 1.0f},
                    Shader.TileMode.CLAMP
            );
            paint.setShader(shader);
        }
    }

    // Particle representation for winner explosion effect
    private static class Particle {
        float x, y;
        float vx, vy;
        float radius;
        int alpha = 255;

        Particle(float startX, float startY, float angle, float speed, float radius) {
            this.x = startX;
            this.y = startY;
            this.vx = (float) (Math.cos(angle) * speed);
            this.vy = (float) (Math.sin(angle) * speed);
            this.radius = radius;
        }

        void update(float progress) {
            x += vx;
            y += vy;
            vx *= 0.95f;
            vy *= 0.95f;
            alpha = (int) (255 * (1.0f - progress));
        }
    }

    // Requirement 3: Soft Floating Background Bubbles
    private static class BackgroundBubble {
        float initialX;
        float x, y;
        float radius;
        float speedY;
        float wobbleSpeed;
        float wobbleAmount;
        int baseAlpha;
        float fadeSpeed;
        float phaseOffset;
        int currentAlpha;
    }

    // Active touch points map: PointerID -> FingerPoint
    private final Map<Integer, FingerPoint> activePointers = new HashMap<>();

    // Explosion particles list
    private final List<Particle> particles = new ArrayList<>();

    // Background floating elements
    private final List<BackgroundBubble> backgroundBubbles = new ArrayList<>();
    private final List<LightBlob> lightBlobs = new ArrayList<>();

    // Result tracking
    private PointF selectedPoint = null;
    private float selectedCircleRadius = WINNER_RADIUS;
    private float rippleRadius = 0f;
    private int rippleAlpha = 0;

    // Paints
    private Paint backgroundPaint;
    private Paint bubblePaint;
    private Paint fingerGlowPaint;
    private Paint entranceRipplePaint;
    private Paint circlePaint;
    private Paint ringPaint;
    private Paint selectedCirclePaint;
    private Paint ripplePaint;
    private Paint particlePaint;

    // Gradient pre-allocation structures
    private final int[] gradientColors = new int[4];
    private final float[] gradientPositions = new float[]{0.0f, 0.35f, 0.70f, 1.0f};

    // Random generator
    private final Random random = new Random();

    // 3-second timer and animators
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timerRunnable = this::pickRandomFinger;

    private ValueAnimator countdownRingAnimator;
    private float countdownProgress = 1.0f;

    private ValueAnimator winnerScaleAnimator;
    private ValueAnimator winnerRippleAnimator;
    private ValueAnimator particleExplosionAnimator;
    private ValueAnimator fadeOutAnimator;

    // 60 FPS Background animation loop via Choreographer
    private boolean isAnimating = false;
    private long animationStartTime = 0;
    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (isAnimating) {
                updateBackgroundAnimation();
                invalidate();
                Choreographer.getInstance().postFrameCallback(this);
            }
        }
    };

    // Executor for network requests (backend untouched)
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private String serverUrl = "http://192.168.1.100:3000/pick";

    public TouchView(Context context) {
        super(context);
        init();
    }

    public TouchView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public TouchView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bubblePaint.setColor(Color.WHITE);
        bubblePaint.setStyle(Paint.Style.FILL);

        // Requirement 4: Soft white radial glow behind each finger circle
        fingerGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fingerGlowPaint.setStyle(Paint.Style.FILL);

        // Requirement 5: Subtle entrance touch ripple paint
        entranceRipplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        entranceRipplePaint.setColor(Color.WHITE);
        entranceRipplePaint.setStyle(Paint.Style.STROKE);
        entranceRipplePaint.setStrokeWidth(4f);

        // Main sharp white circle for active fingers
        circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        circlePaint.setColor(Color.WHITE);
        circlePaint.setStyle(Paint.Style.FILL);

        // Translucent white contracting ring for 3-second countdown
        ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ringPaint.setColor(Color.WHITE);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(8f);

        // Solid white circle for winner
        selectedCirclePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        selectedCirclePaint.setColor(Color.WHITE);
        selectedCirclePaint.setStyle(Paint.Style.FILL);

        // Expanding translucent ripple ring for winner reveal
        ripplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ripplePaint.setColor(Color.WHITE);
        ripplePaint.setStyle(Paint.Style.STROKE);
        ripplePaint.setStrokeWidth(6f);

        // White particles for winner explosion
        particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        particlePaint.setColor(Color.WHITE);
        particlePaint.setStyle(Paint.Style.FILL);

        // Setup 3-second countdown ring animator
        countdownRingAnimator = ValueAnimator.ofFloat(1.0f, 0.0f);
        countdownRingAnimator.setDuration(3000);
        countdownRingAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        countdownRingAnimator.addUpdateListener(animation -> {
            countdownProgress = (float) animation.getAnimatedValue();
            invalidate();
        });

        // Initialize 3 soft floating radial light blobs (Pink, Purple, Orange)
        lightBlobs.add(new LightBlob(0.3f, 0.25f, 450f, Color.argb(110, 255, 20, 147), 90f, 0.5f, 0.0f)); // Hot Pink Blob
        lightBlobs.add(new LightBlob(0.7f, 0.50f, 500f, Color.argb(100, 138, 43, 226), 110f, 0.4f, 2.1f)); // Purple Blob
        lightBlobs.add(new LightBlob(0.4f, 0.80f, 480f, Color.argb(120, 255, 111, 0), 100f, 0.6f, 4.2f)); // Warm Orange Blob

        animationStartTime = SystemClock.uptimeMillis();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            initBackgroundBubbles(w, h);
        }
    }

    private void initBackgroundBubbles(int width, int height) {
        backgroundBubbles.clear();
        int count = 18; // Varied floating bubbles
        for (int i = 0; i < count; i++) {
            BackgroundBubble b = new BackgroundBubble();
            b.initialX = random.nextFloat() * width;
            b.x = b.initialX;
            b.y = random.nextFloat() * height;
            b.radius = 25f + random.nextFloat() * 85f; // Varied sizes (25px - 110px)
            b.speedY = 0.4f + random.nextFloat() * 1.6f; // Varied speeds
            b.wobbleSpeed = 0.001f + random.nextFloat() * 0.002f;
            b.wobbleAmount = 15f + random.nextFloat() * 35f;
            b.baseAlpha = 15 + random.nextInt(35);
            b.fadeSpeed = 0.5f + random.nextFloat() * 1.5f;
            b.phaseOffset = random.nextFloat() * 6.28f;
            backgroundBubbles.add(b);
        }
    }

    // Lifecycle helper: Start 60 FPS animation when app is active
    public void startAnimation() {
        if (!isAnimating) {
            isAnimating = true;
            Choreographer.getInstance().postFrameCallback(frameCallback);
        }
    }

    // Lifecycle helper: Stop animation in onPause to save battery
    public void stopAnimation() {
        if (isAnimating) {
            isAnimating = false;
            Choreographer.getInstance().removeFrameCallback(frameCallback);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopAnimation();
    }

    private void updateBackgroundAnimation() {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;

        long elapsed = SystemClock.uptimeMillis() - animationStartTime;
        float timeSec = elapsed / 1000f;

        // Update 3 radial light blobs
        for (LightBlob blob : lightBlobs) {
            blob.update(width, height, timeSec);
        }

        // Update floating bubbles (upward drift + smooth alpha pulse fade in/out)
        for (BackgroundBubble b : backgroundBubbles) {
            b.y -= b.speedY;
            b.x = b.initialX + (float) Math.sin(timeSec * b.wobbleSpeed * 1000f) * b.wobbleAmount;

            // Fade alpha oscillation
            float alphaFactor = (float) (Math.sin(timeSec * b.fadeSpeed + b.phaseOffset) * 0.4 + 0.6);
            b.currentAlpha = Math.max(5, Math.min(70, (int) (b.baseAlpha * alphaFactor)));

            // Reset bubble to bottom when drifting past top screen edge
            if (b.y < -b.radius) {
                b.y = height + b.radius;
                b.initialX = random.nextFloat() * width;
                b.x = b.initialX;
            }
        }
    }

    public void setServerUrl(String url) {
        this.serverUrl = url;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int actionIndex = event.getActionIndex();
        int pointerId = event.getPointerId(actionIndex);

        // Touch while displaying result resets state back to idle
        if (currentState == STATE_RESULT) {
            if (action == MotionEvent.ACTION_DOWN) {
                performClick();
                resetStateWithTransition();
            }
            return true;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                performClick();
                // fall through
            case MotionEvent.ACTION_POINTER_DOWN:
                float x = event.getX(actionIndex);
                float y = event.getY(actionIndex);

                FingerPoint fp = new FingerPoint(pointerId, x, y);
                activePointers.put(pointerId, fp);

                // Smooth pop-in animation for new finger
                ValueAnimator appearAnim = ValueAnimator.ofFloat(0f, BASE_RADIUS);
                appearAnim.setDuration(250);
                appearAnim.setInterpolator(new OvershootInterpolator(1.5f));
                appearAnim.addUpdateListener(anim -> {
                    fp.currentRadius = (float) anim.getAnimatedValue();
                    invalidate();
                });
                fp.appearanceAnimator = appearAnim;
                appearAnim.start();

                // Requirement 5: Subtle expanding touch entrance ripple (0.5s fade out)
                ValueAnimator rippleAnim = ValueAnimator.ofFloat(BASE_RADIUS, BASE_RADIUS + 90f);
                rippleAnim.setDuration(500);
                rippleAnim.setInterpolator(new DecelerateInterpolator());
                rippleAnim.addUpdateListener(anim -> {
                    fp.entranceRippleRadius = (float) anim.getAnimatedValue();
                    float fraction = anim.getAnimatedFraction();
                    fp.entranceRippleAlpha = (int) (200 * (1.0f - fraction));
                    invalidate();
                });
                fp.entranceRippleAnimator = rippleAnim;
                rippleAnim.start();

                currentState = STATE_COUNTING;

                // Require at least 2 fingers to start 3-second timer and ring animation
                if (activePointers.size() >= 2) {
                    restartTimerAndCountdown();
                } else {
                    stopTimerAndCountdown();
                }
                invalidate();
                break;

            case MotionEvent.ACTION_MOVE:
                // Update finger coordinates as they slide
                for (int i = 0; i < event.getPointerCount(); i++) {
                    int pid = event.getPointerId(i);
                    FingerPoint p = activePointers.get(pid);
                    if (p != null) {
                        p.x = event.getX(i);
                        p.y = event.getY(i);
                    }
                }
                invalidate();
                break;

            case MotionEvent.ACTION_POINTER_UP:
                FingerPoint removed = activePointers.remove(pointerId);
                if (removed != null) {
                    if (removed.appearanceAnimator != null) removed.appearanceAnimator.cancel();
                    if (removed.entranceRippleAnimator != null) removed.entranceRippleAnimator.cancel();
                }

                if (activePointers.size() >= 2) {
                    restartTimerAndCountdown();
                } else {
                    stopTimerAndCountdown();
                    if (activePointers.isEmpty()) {
                        resetStateWithTransition();
                    }
                }
                invalidate();
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                resetStateWithTransition();
                break;
        }

        return true;
    }

    private void restartTimerAndCountdown() {
        handler.removeCallbacks(timerRunnable);
        handler.postDelayed(timerRunnable, 3000);

        countdownRingAnimator.cancel();
        countdownProgress = 1.0f;
        countdownRingAnimator.start();
    }

    private void stopTimerAndCountdown() {
        handler.removeCallbacks(timerRunnable);
        countdownRingAnimator.cancel();
        countdownProgress = 0.0f;
    }

    private void resetStateWithTransition() {
        stopTimerAndCountdown();
        cancelWinnerAnimators();

        for (FingerPoint fp : activePointers.values()) {
            if (fp.appearanceAnimator != null) fp.appearanceAnimator.cancel();
            if (fp.entranceRippleAnimator != null) fp.entranceRippleAnimator.cancel();
        }
        activePointers.clear();
        particles.clear();
        selectedPoint = null;
        currentState = STATE_IDLE;
        invalidate();
    }

    private void cancelWinnerAnimators() {
        if (winnerScaleAnimator != null) winnerScaleAnimator.cancel();
        if (winnerRippleAnimator != null) winnerRippleAnimator.cancel();
        if (particleExplosionAnimator != null) particleExplosionAnimator.cancel();
        if (fadeOutAnimator != null) fadeOutAnimator.cancel();
    }

    private void pickRandomFinger() {
        if (activePointers.size() < 2) return;

        List<FingerPoint> pointsList = new ArrayList<>(activePointers.values());
        FingerPoint chosen = pointsList.get(random.nextInt(pointsList.size()));

        selectedPoint = new PointF(chosen.x, chosen.y);
        currentState = STATE_RESULT;
        stopTimerAndCountdown();

        // 1. Non-selected circles shrink smoothly to 0
        fadeOutAnimator = ValueAnimator.ofFloat(BASE_RADIUS, 0f);
        fadeOutAnimator.setDuration(250);
        fadeOutAnimator.setInterpolator(new DecelerateInterpolator());
        fadeOutAnimator.addUpdateListener(anim -> {
            float val = (float) anim.getAnimatedValue();
            for (FingerPoint fp : activePointers.values()) {
                if (fp.pointerId != chosen.pointerId) {
                    fp.currentRadius = val;
                }
            }
            invalidate();
        });
        fadeOutAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                activePointers.clear();
            }
        });
        fadeOutAnimator.start();

        // 2. Winner circle bounce pop animation
        winnerScaleAnimator = ValueAnimator.ofFloat(BASE_RADIUS, 200f, WINNER_RADIUS);
        winnerScaleAnimator.setDuration(500);
        winnerScaleAnimator.setInterpolator(new OvershootInterpolator(2.5f));
        winnerScaleAnimator.addUpdateListener(anim -> {
            selectedCircleRadius = (float) anim.getAnimatedValue();
            invalidate();
        });
        winnerScaleAnimator.start();

        // 3. White Particle Explosion in 360 directions
        spawnParticleExplosion(selectedPoint.x, selectedPoint.y);

        // 4. Expanding translucent ripple pulse around winner
        winnerRippleAnimator = ValueAnimator.ofFloat(0f, 300f);
        winnerRippleAnimator.setDuration(1200);
        winnerRippleAnimator.setRepeatCount(ValueAnimator.INFINITE);
        winnerRippleAnimator.setInterpolator(new DecelerateInterpolator());
        winnerRippleAnimator.addUpdateListener(anim -> {
            rippleRadius = (float) anim.getAnimatedValue();
            float fraction = anim.getAnimatedFraction();
            rippleAlpha = (int) (200 * (1.0f - fraction));
            invalidate();
        });
        winnerRippleAnimator.start();

        // Send result to backend server (code untouched)
        sendResultToServer(selectedPoint.x, selectedPoint.y, pointsList.size());
    }

    private void spawnParticleExplosion(float centerX, float centerY) {
        particles.clear();
        int particleCount = 40;

        for (int i = 0; i < particleCount; i++) {
            double angle = (2 * Math.PI / particleCount) * i + (random.nextDouble() * 0.2 - 0.1);
            float speed = 12f + random.nextFloat() * 20f;
            float radius = 5f + random.nextFloat() * 10f;

            particles.add(new Particle(centerX, centerY, (float) angle, speed, radius));
        }

        particleExplosionAnimator = ValueAnimator.ofFloat(0f, 1.0f);
        particleExplosionAnimator.setDuration(900);
        particleExplosionAnimator.setInterpolator(new DecelerateInterpolator());
        particleExplosionAnimator.addUpdateListener(anim -> {
            float progress = (float) anim.getAnimatedValue();
            for (Particle p : particles) {
                p.update(progress);
            }
            invalidate();
        });
        particleExplosionAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                particles.clear();
            }
        });
        particleExplosionAnimator.start();
    }

    private void sendResultToServer(float x, float y, int totalFingers) {
        if (serverUrl == null || serverUrl.isEmpty()) return;

        executor.execute(() -> {
            try {
                URL url = new URL(serverUrl);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(3000);

                String jsonPayload = String.format(
                        Locale.US,
                        "{\"x\":%.2f, \"y\":%.2f, \"totalFingers\":%d}",
                        x, y, totalFingers
                );

                try (OutputStream os = conn.getOutputStream()) {
                    byte[] input = jsonPayload.getBytes(StandardCharsets.UTF_8);
                    os.write(input, 0, input.length);
                }

                conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {
            }
        });
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);

        int width = getWidth();
        int height = getHeight();

        if (width > 0 && height > 0) {
            long elapsed = SystemClock.uptimeMillis() - animationStartTime;
            float timeSec = elapsed / 1000f;

            // Requirement 1: Shifting 4-color gradient (Hot Pink -> Purple -> Violet -> Orange) over ~10s cycle
            float shiftPhase = (float) (Math.sin(timeSec * (2 * Math.PI / 10.0)) * 0.5 + 0.5);

            gradientColors[0] = interpolateColor(0xFFFF1493, 0xFF9C27B0, shiftPhase); // Hot Pink -> Magenta
            gradientColors[1] = interpolateColor(0xFF8A2BE2, 0xFF673AB7, shiftPhase); // Purple -> Deep Violet
            gradientColors[2] = interpolateColor(0xFFC2185B, 0xFFAB47BC, shiftPhase); // Violet Red -> Soft Purple
            gradientColors[3] = interpolateColor(0xFFFF6F00, 0xFFFF3D00, shiftPhase); // Orange -> Deep Orange

            LinearGradient backgroundGradient = new LinearGradient(
                    0, 0, width, height,
                    gradientColors,
                    gradientPositions,
                    Shader.TileMode.CLAMP
            );
            backgroundPaint.setShader(backgroundGradient);
            canvas.drawRect(0, 0, width, height, backgroundPaint);

            // Requirement 2: Draw 3 soft floating radial light blobs (Pink, Purple, Orange)
            for (LightBlob blob : lightBlobs) {
                canvas.drawCircle(blob.currentX, blob.currentY, blob.radius, blob.paint);
            }

            // Requirement 3: Draw floating bubbles with dynamic alpha fading
            for (BackgroundBubble b : backgroundBubbles) {
                bubblePaint.setAlpha(b.currentAlpha);
                canvas.drawCircle(b.x, b.y, b.radius, bubblePaint);
            }
        } else {
            canvas.drawColor(Color.parseColor("#FF1493"));
        }

        if (currentState == STATE_RESULT && selectedPoint != null) {
            // Draw 360-degree exploding white particles
            for (Particle p : particles) {
                if (p.alpha > 0) {
                    particlePaint.setAlpha(p.alpha);
                    canvas.drawCircle(p.x, p.y, p.radius, particlePaint);
                }
            }

            // Draw expanding ripple pulse around winner
            if (rippleAlpha > 0) {
                ripplePaint.setAlpha(rippleAlpha);
                canvas.drawCircle(selectedPoint.x, selectedPoint.y, selectedCircleRadius + rippleRadius, ripplePaint);
            }

            // Requirement 4: Soft white radial glow behind winner circle
            RadialGradient winnerGlow = new RadialGradient(
                    selectedPoint.x, selectedPoint.y, selectedCircleRadius + 70f,
                    new int[]{Color.argb(140, 255, 255, 255), Color.TRANSPARENT},
                    new float[]{0.0f, 1.0f},
                    Shader.TileMode.CLAMP
            );
            fingerGlowPaint.setShader(winnerGlow);
            canvas.drawCircle(selectedPoint.x, selectedPoint.y, selectedCircleRadius + 70f, fingerGlowPaint);

            // Draw sharp winning circle
            canvas.drawCircle(selectedPoint.x, selectedPoint.y, selectedCircleRadius, selectedCirclePaint);
        } else if (currentState == STATE_COUNTING) {
            for (FingerPoint fp : activePointers.values()) {
                if (fp.currentRadius > 0) {
                    // Requirement 5: Draw entrance touch ripple ring
                    if (fp.entranceRippleAlpha > 0) {
                        entranceRipplePaint.setAlpha(fp.entranceRippleAlpha);
                        canvas.drawCircle(fp.x, fp.y, fp.entranceRippleRadius, entranceRipplePaint);
                    }

                    // Requirement 4: Draw soft white radial glow behind finger circle
                    float glowRadius = fp.currentRadius + 60f;
                    RadialGradient fingerGlow = new RadialGradient(
                            fp.x, fp.y, glowRadius,
                            new int[]{Color.argb(120, 255, 255, 255), Color.TRANSPARENT},
                            new float[]{0.0f, 1.0f},
                            Shader.TileMode.CLAMP
                    );
                    fingerGlowPaint.setShader(fingerGlow);
                    canvas.drawCircle(fp.x, fp.y, glowRadius, fingerGlowPaint);

                    // Draw main sharp white circle
                    canvas.drawCircle(fp.x, fp.y, fp.currentRadius, circlePaint);

                    // Draw contracting 3-second countdown ring if 2+ fingers active
                    if (activePointers.size() >= 2 && countdownProgress > 0) {
                        float ringRadius = fp.currentRadius + (70f * countdownProgress);
                        int ringAlpha = (int) (180 * countdownProgress);
                        ringPaint.setAlpha(ringAlpha);
                        canvas.drawCircle(fp.x, fp.y, ringRadius, ringPaint);
                    }
                }
            }
        }
    }

    // Color interpolation helper
    private int interpolateColor(int colorA, int colorB, float fraction) {
        float aA = (Color.alpha(colorA) + fraction * (Color.alpha(colorB) - Color.alpha(colorA)));
        float rA = (Color.red(colorA) + fraction * (Color.red(colorB) - Color.red(colorA)));
        float gA = (Color.green(colorA) + fraction * (Color.green(colorB) - Color.green(colorA)));
        float bA = (Color.blue(colorA) + fraction * (Color.blue(colorB) - Color.blue(colorA)));
        return Color.argb((int) aA, (int) rA, (int) gA, (int) bA);
    }
}

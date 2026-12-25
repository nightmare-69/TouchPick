package com.example.touchpick;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PointF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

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

    // Active touch points: Pointer ID -> PointF(x, y)
    private final Map<Integer, PointF> activePointers = new HashMap<>();

    // Position of the selected finger
    private PointF selectedPoint = null;

    // Drawing paints
    private Paint circlePaint;
    private Paint selectedCirclePaint;

    // Reuse a single Random instance for uniform distribution
    private final Random random = new Random();

    // 3-second timer handler
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timerRunnable = this::pickRandomFinger;

    // Background thread executor for network updates
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    // Node.js server URL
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
        // White filled circle paint for active fingers
        circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        circlePaint.setColor(Color.WHITE);
        circlePaint.setStyle(Paint.Style.FILL);

        // White filled circle paint for chosen finger
        selectedCirclePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        selectedCirclePaint.setColor(Color.WHITE);
        selectedCirclePaint.setStyle(Paint.Style.FILL);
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

        // Touch while displaying result resets state back to empty orange screen
        if (currentState == STATE_RESULT) {
            if (action == MotionEvent.ACTION_DOWN) {
                performClick();
                resetState();
            }
            return true;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                performClick();
                // fall through
            case MotionEvent.ACTION_POINTER_DOWN:
                // Track finger positions by pointer ID
                float x = event.getX(actionIndex);
                float y = event.getY(actionIndex);
                activePointers.put(pointerId, new PointF(x, y));

                currentState = STATE_COUNTING;

                // Require at least 2 fingers to start/restart the selection timer
                if (activePointers.size() >= 2) {
                    restartTimer();
                } else {
                    handler.removeCallbacks(timerRunnable);
                }
                invalidate();
                break;

            case MotionEvent.ACTION_MOVE:
                // Update coordinates of all active fingers
                for (int i = 0; i < event.getPointerCount(); i++) {
                    int pid = event.getPointerId(i);
                    PointF p = activePointers.get(pid);
                    if (p != null) {
                        p.x = event.getX(i);
                        p.y = event.getY(i);
                    }
                }
                invalidate();
                break;

            case MotionEvent.ACTION_POINTER_UP:
                // Finger lifted
                activePointers.remove(pointerId);
                if (activePointers.size() >= 2) {
                    // Still 2+ fingers: restart 3-second timer
                    restartTimer();
                } else {
                    // Less than 2 fingers: cancel timer
                    handler.removeCallbacks(timerRunnable);
                    if (activePointers.isEmpty()) {
                        resetState();
                    }
                }
                invalidate();
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                // All fingers lifted
                resetState();
                invalidate();
                break;
        }

        return true;
    }

    private void restartTimer() {
        handler.removeCallbacks(timerRunnable);
        handler.postDelayed(timerRunnable, 3000); // 3 seconds
    }

    private void resetState() {
        handler.removeCallbacks(timerRunnable);
        activePointers.clear();
        selectedPoint = null;
        currentState = STATE_IDLE;
        invalidate();
    }

    private void pickRandomFinger() {
        // Must have at least 2 fingers to make a choice
        if (activePointers.size() < 2) {
            return;
        }

        // Convert active points values to a List for uniform random selection
        List<PointF> pointsList = new ArrayList<>(activePointers.values());
        PointF chosen = pointsList.get(random.nextInt(pointsList.size()));

        selectedPoint = new PointF(chosen.x, chosen.y);
        currentState = STATE_RESULT;
        invalidate();

        // Send result to Node.js backend server
        sendResultToServer(selectedPoint.x, selectedPoint.y, pointsList.size());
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
                // Fails silently if server is offline
            }
        });
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);

        // Solid ORANGE background
        canvas.drawColor(Color.parseColor("#FF8C00"));

        if (currentState == STATE_RESULT && selectedPoint != null) {
            // Draw ONLY the chosen finger's white circle
            canvas.drawCircle(selectedPoint.x, selectedPoint.y, 140f, selectedCirclePaint);
        } else if (currentState == STATE_COUNTING) {
            // Draw a white circle for every active finger
            for (PointF point : activePointers.values()) {
                canvas.drawCircle(point.x, point.y, 120f, circlePaint);
            }
        }
    }
}

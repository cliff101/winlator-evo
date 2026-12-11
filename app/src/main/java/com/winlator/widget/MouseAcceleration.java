package com.winlator.widget;

import android.content.Context;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.VelocityTracker;

// Android's mouse pointer acceleration (CurvedVelocityControl), which pointer capture leaves out
public class MouseAcceleration {
    private static final float[][] CURVE = {{32.002f, 3.19f, 0}, {52.83f, 4.79f, -51.254f}, {119.124f, 7.28f, -182.737f}, {Float.POSITIVE_INFINITY, 15.04f, -1107.556f}};
    private static final byte[] SENSITIVITY_FACTORS = {1, 2, 4, 6, 7, 8, 9, 10, 11, 12, 13, 14, 16, 18, 20};
    private static final float MM_PER_COUNT = 25.4f / 800;
    private static final short STOP_MILLISECONDS = 500;
    private final VelocityTracker velocityTracker = VelocityTracker.obtain();
    private final float gainFactor;
    private long startTime;
    private long lastTime = Long.MIN_VALUE / 2;
    private float positionX;
    private float positionY;

    public MouseAcceleration(Context context) {
        int speed = 0;
        try {
            speed = Settings.System.getInt(context.getContentResolver(), "pointer_speed", 0);
        }
        catch (SecurityException e) {}
        gainFactor = 0.064f * SENSITIVITY_FACTORS[Math.max(-7, Math.min(7, speed)) + 7];
    }

    public float getGain(long time, float dx, float dy) {
        if (time - lastTime >= STOP_MILLISECONDS) {
            velocityTracker.clear();
            positionX = 0;
            positionY = 0;
            startTime = time;
        }
        lastTime = time;
        positionX += dx;
        positionY += dy;

        MotionEvent sample = MotionEvent.obtain(startTime, time, MotionEvent.ACTION_MOVE, positionX, positionY, 0);
        velocityTracker.addMovement(sample);
        sample.recycle();
        velocityTracker.computeCurrentVelocity(1000);

        float speed = (float)Math.hypot(velocityTracker.getXVelocity(), velocityTracker.getYVelocity()) * MM_PER_COUNT;
        if (speed == 0) return gainFactor * CURVE[0][1];
        for (float[] segment : CURVE) {
            if (speed <= segment[0]) return gainFactor * (segment[1] + segment[2] / speed);
        }
        return gainFactor * CURVE[0][1];
    }
}

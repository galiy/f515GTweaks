package su.dsr.f515gtweaks;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import java.util.ArrayDeque;
import java.util.Locale;

final class EngineGaugeView extends View {
    private static final double RPM_WINDOW_MS = 250.0;
    private static final double RPM_TAU_S = 1.0;
    private static final double RPM_MAX_SLEW = 1800.0;
    private static final double TEMP_WINDOW_MS = 5000.0;
    private static final double RPM_MAX = 6000.0;
    private static final double RPM_REDLINE = 5000.0;
    private static final double RPM_ON = 500.0;
    private static final double RPM_OFF = 300.0;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF arcRect = new RectF();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<long[]> rpmSamples = new ArrayDeque<long[]>();
    private final ArrayDeque<long[]> tempSamples = new ArrayDeque<long[]>();

    private long lastRpmSeen = 0;
    private long lastTempSeen = 0;
    private long lastTick = 0;
    private float emaRpm = 0f;
    private boolean hasEmaRpm = false;
    private int displayRpm = 0;
    private int displayTemp = 0;
    private boolean hasDisplayTemp = false;
    private boolean validRpm = false;
    private boolean validTemp = false;
    private boolean engineOn = false;
    private boolean proven = false;
    private boolean brakeOn = false;
    private long lastBrakeSeen = 0;
    private long onSince = 0;
    private long offSince = 0;
    private boolean running = false;

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            tick();
            invalidate();
            handler.postDelayed(this, 33L);
        }
    };

    EngineGaugeView(Context context) {
        super(context);
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        lastTick = SystemClock.uptimeMillis();
        handler.removeCallbacks(frame);
        handler.post(frame);
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        handler.removeCallbacks(frame);
        super.onDetachedFromWindow();
    }

    /** Called on the UI thread with raw tokens from engine.txt (number or ERR). */
    void onSample(String rpmToken, String tempToken, String brakeToken) {
        long now = SystemClock.uptimeMillis();
        try {
            brakeOn = Integer.parseInt(brakeToken) != 0;
            lastBrakeSeen = now;
        } catch (Throwable t) {
            brakeOn = false;
            lastBrakeSeen = now;
        }
        try {
            int rpm = Integer.parseInt(rpmToken);
            rpmSamples.addLast(new long[]{now, rpm});
            lastRpmSeen = now;
        } catch (Throwable ignored) {
        }
        try {
            int temp = Integer.parseInt(tempToken);
            tempSamples.addLast(new long[]{now, temp});
            lastTempSeen = now;
        } catch (Throwable ignored) {
        }
    }

    void reset() {
        rpmSamples.clear();
        tempSamples.clear();
        lastRpmSeen = 0;
        lastTempSeen = 0;
        emaRpm = 0f;
        hasEmaRpm = false;
        displayRpm = 0;
        displayTemp = 0;
        hasDisplayTemp = false;
        validRpm = false;
        validTemp = false;
        engineOn = false;
        proven = false;
        brakeOn = false;
        lastBrakeSeen = 0;
        onSince = 0;
        offSince = 0;
        invalidate();
    }

    private void tick() {
        long now = SystemClock.uptimeMillis();
        double dt = Math.max(0.001, Math.min(0.1, (now - lastTick) / 1000.0));
        lastTick = now;

        while (!rpmSamples.isEmpty() && now - rpmSamples.peekFirst()[0] > RPM_WINDOW_MS) {
            rpmSamples.removeFirst();
        }
        if (rpmSamples.isEmpty() || now - lastRpmSeen > 1500L) {
            validRpm = false;
        } else {
            double sum = 0;
            for (long[] s : rpmSamples) {
                sum += s[1];
            }
            double avg = sum / rpmSamples.size();
            validRpm = true;
            if (!hasEmaRpm) {
                emaRpm = (float) Math.max(0.0, Math.min(RPM_MAX, avg));
                hasEmaRpm = true;
            } else {
                double k = 1.0 - Math.exp(-dt / RPM_TAU_S);
                double next = emaRpm + (avg - emaRpm) * k;
                double maxDelta = RPM_MAX_SLEW * dt;
                double delta = next - emaRpm;
                if (delta > maxDelta) {
                    next = emaRpm + maxDelta;
                } else if (delta < -maxDelta) {
                    next = emaRpm - maxDelta;
                }
                emaRpm = (float) Math.max(0.0, Math.min(RPM_MAX, next));
            }
            if (avg > RPM_ON) {
                if (onSince == 0) {
                    onSince = now;
                }
                offSince = 0;
                if (now - onSince >= 300L) {
                    engineOn = true;
                    proven = true;
                }
            } else if (avg < RPM_OFF) {
                onSince = 0;
                if (offSince == 0) {
                    offSince = now;
                }
                if (now - offSince >= 1000L && proven) {
                    engineOn = false;
                }
            } else {
                onSince = 0;
                offSince = 0;
            }
            if (Math.abs(emaRpm - displayRpm) >= 30f) {
                displayRpm = (int) (Math.round(emaRpm / 50f) * 50);
            }
            if (!engineOn && emaRpm < 40f) {
                displayRpm = 0;
            }
        }

        while (!tempSamples.isEmpty() && now - tempSamples.peekFirst()[0] > TEMP_WINDOW_MS) {
            tempSamples.removeFirst();
        }
        if (now - lastBrakeSeen > 1500L) {
            brakeOn = false;
        }
        if (tempSamples.isEmpty() || now - lastTempSeen > 8000L) {
            validTemp = false;
        } else {
            double sum = 0;
            for (long[] s : tempSamples) {
                sum += s[1];
            }
            double avg = sum / tempSamples.size();
            validTemp = true;
            int candidate = (int) Math.round(avg);
            if (!hasDisplayTemp) {
                displayTemp = candidate;
                hasDisplayTemp = true;
            } else if (candidate != displayTemp && Math.abs(avg - displayTemp) >= 1.0) {
                displayTemp = candidate;
            }
        }
    }

    private static float cx(float w) {
        return w * 0.5f;
    }

    private static float cy(float h) {
        return h * 0.52f;
    }

    private static float radius(float w, float h) {
        return (float) Math.min(w * 0.432, h * 0.46);
    }

    private float angleFor(double rpm) {
        double v = Math.max(0.0, Math.min(RPM_MAX, rpm));
        return (float) (150.0 + 240.0 * (v / RPM_MAX));
    }

    private static float px(float cx, float r, double deg) {
        return cx + (float) (r * Math.cos(Math.toRadians(deg)));
    }

    private static float py(float cy, float r, double deg) {
        return cy + (float) (r * Math.sin(Math.toRadians(deg)));
    }

    private void centerText(Canvas c, String text, float x, float yCenter, Paint p) {
        Paint.FontMetrics fm = p.getFontMetrics();
        float baseline = yCenter - (fm.ascent + fm.descent) / 2f;
        c.drawText(text, x, baseline, p);
    }

    private static String formatRpm(int rpm) {
        if (rpm >= 1000) {
            return String.format(Locale.ROOT, "%d %03d", rpm / 1000, rpm % 1000);
        }
        return String.valueOf(rpm);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float cx = cx(w);
        float cy = cy(h);
        float R = radius(w, h);
        float band = R * 0.075f;
        float rBg = R * 0.86f;

        // dark circular plate + subtle outer ring
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(215, 10, 14, 18));
        canvas.drawCircle(cx, cy, R * 0.965f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, R * 0.012f));
        paint.setColor(Color.rgb(128, 150, 172));
        canvas.drawCircle(cx, cy, R * 0.985f, paint);

        // base arc + redline
        arcRect.set(cx - rBg, cy - rBg, cx + rBg, cy + rBg);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(band);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setColor(Color.rgb(38, 46, 56));
        canvas.drawArc(arcRect, 150f, 240f, false, paint);
        paint.setColor(Color.rgb(120, 44, 48));
        canvas.drawArc(arcRect, angleFor(RPM_REDLINE), 390f - angleFor(RPM_REDLINE), false, paint);

        boolean redline = validRpm && emaRpm >= RPM_REDLINE;
        int activeColor = redline ? Color.rgb(235, 86, 70) : Color.rgb(44, 166, 196);
        if (validRpm && emaRpm > 0f) {
            float end = angleFor(emaRpm);
            paint.setColor(Color.argb(redline ? 90 : 85, Color.red(activeColor), Color.green(activeColor), Color.blue(activeColor)));
            paint.setStrokeWidth(band * 1.75f);
            canvas.drawArc(arcRect, 150f, end - 150f, false, paint);
            paint.setColor(activeColor);
            paint.setStrokeWidth(band);
            canvas.drawArc(arcRect, 150f, end - 150f, false, paint);
        }

        // ticks and scale numbers
        Paint tick = paint;
        tick.setStyle(Paint.Style.STROKE);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        text.setTextSize(R * 0.125f);
        float labelR = R * 0.68f;
        for (int v = 0; v <= 6000; v += 250) {
            boolean major = v % 1000 == 0;
            boolean mid = v % 500 == 0;
            float a = angleFor(v);
            float r1 = rBg + band * 0.55f + R * 0.02f;
            float r2 = r1 + (major ? R * 0.085f : (mid ? R * 0.055f : R * 0.032f));
            int color = v >= RPM_REDLINE ? Color.rgb(255, 110, 96)
                    : (major ? Color.rgb(225, 236, 245) : Color.rgb(120, 136, 150));
            tick.setColor(color);
            tick.setStrokeWidth(major ? R * 0.016f : R * 0.008f);
            canvas.drawLine(px(cx, r1, a), py(cy, r1, a), px(cx, r2, a), py(cy, r2, a), tick);
            if (major) {
                text.setColor(color);
                centerText(canvas, String.valueOf(v / 1000), px(cx, labelR, a), py(cy, labelR, a), text);
            }
        }

        // floating needle on arc (no center axis)
        if (validRpm) {
            float na = angleFor(emaRpm);
            double rad = Math.toRadians(na);
            float ux = (float) Math.cos(rad);
            float uy = (float) Math.sin(rad);
            float vx = (float) Math.cos(rad + Math.PI / 2.0);
            float vy = (float) Math.sin(rad + Math.PI / 2.0);
            float baseR = rBg - band * 0.25f;
            float bx = cx + ux * baseR;
            float by = cy + uy * baseR;
            float half = R * 0.042f;
            float tipR = rBg + band * 1.45f;
            float tailR = rBg - band * 0.55f;
            path.reset();
            path.moveTo(cx + ux * tipR, cy + uy * tipR);
            path.lineTo(bx + vx * half, by + vy * half);
            path.lineTo(cx + ux * tailR, cy + uy * tailR);
            path.lineTo(bx - vx * half, by - vy * half);
            path.close();
            Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
            pp.setColor(Color.argb(100, 255, 255, 255));
            pp.setStyle(Paint.Style.FILL);
            canvas.drawPath(path, pp);
            pp.setColor(Color.rgb(250, 252, 255));
            canvas.drawPath(path, pp);
            pp.setColor(Color.rgb(190, 220, 235));
            pp.setStyle(Paint.Style.STROKE);
            pp.setStrokeWidth(Math.max(1f, R * 0.008f));
            canvas.drawPath(path, pp);
        }

        // center text block
        Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        big.setTextSize(R * 0.318f);
        String rpmText;
        if (!validRpm) {
            rpmText = "—";
            big.setColor(Color.rgb(110, 124, 136));
        } else if (redline) {
            rpmText = formatRpm(displayRpm);
            big.setColor(Color.rgb(255, 120, 104));
        } else {
            rpmText = formatRpm(displayRpm);
            big.setColor(Color.rgb(245, 248, 252));
        }
        centerText(canvas, rpmText, cx, cy - R * 0.255f, big);

        Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        small.setTextSize(R * 0.09f);
        String unit;
        if (!validRpm) {
            unit = "нет данных";
        } else if (engineOn) {
            unit = "об/мин";
        } else if (proven) {
            unit = "ДВС выкл";
        } else {
            unit = "ДВС ?";
        }
        small.setColor(Color.rgb(143, 161, 174));
        centerText(canvas, unit, cx, cy - R * 0.02f, small);

        float dy = cy + R * 0.135f;
        paint.setColor(Color.rgb(42, 54, 66));
        paint.setStrokeWidth(Math.max(1f, R * 0.009f));
        canvas.drawLine(cx - R * 0.27f, dy, cx + R * 0.27f, dy, paint);

        Paint temp = new Paint(Paint.ANTI_ALIAS_FLAG);
        temp.setTextAlign(Paint.Align.CENTER);
        temp.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        temp.setTextSize(R * 0.134f);
        String tempText;
        if (!validTemp) {
            tempText = "—";
            temp.setColor(Color.rgb(110, 124, 136));
        } else {
            tempText = displayTemp + "°C";
            if (displayTemp < 60) {
                temp.setColor(Color.rgb(108, 199, 255));
            } else if (displayTemp > 105) {
                temp.setColor(Color.rgb(255, 107, 90));
            } else {
                temp.setColor(Color.rgb(126, 229, 164));
            }
        }
        centerText(canvas, tempText, cx, cy + R * 0.235f, temp);

        // brake indicator: disc with brake pads on both sides, below temperature
        float brR = R * 0.064f;
        float brY = cy + R * 0.405f + brR * 2.0f;
        Paint br = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (brakeOn) {
            br.setStyle(Paint.Style.FILL);
            br.setColor(Color.argb(105, 255, 64, 56));
            canvas.drawCircle(cx, brY, brR * 1.75f, br);
            br.setColor(Color.rgb(255, 69, 60));
            canvas.drawCircle(cx, brY, brR, br);
            br.setStyle(Paint.Style.STROKE);
            br.setStrokeWidth(Math.max(1f, R * 0.012f));
            br.setColor(Color.rgb(255, 170, 160));
            canvas.drawCircle(cx, brY, brR * 0.55f, br);
        } else {
            br.setStyle(Paint.Style.FILL);
            br.setColor(Color.rgb(54, 28, 30));
            canvas.drawCircle(cx, brY, brR, br);
            br.setStyle(Paint.Style.STROKE);
            br.setStrokeWidth(Math.max(1f, R * 0.010f));
            br.setColor(Color.rgb(96, 52, 54));
            canvas.drawCircle(cx, brY, brR * 0.55f, br);
        }
        // caliper pads left and right
        float padW = R * 0.034f;
        float padH = brR * 1.55f;
        float padOff = brR + padW * 0.35f;
        Paint pad = new Paint(Paint.ANTI_ALIAS_FLAG);
        pad.setStyle(Paint.Style.FILL);
        pad.setColor(brakeOn ? Color.rgb(255, 110, 96) : Color.rgb(78, 86, 96));
        canvas.drawRoundRect(cx - padOff - padW, brY - padH / 2f, cx - padOff, brY + padH / 2f, padW * 0.5f, padW * 0.5f, pad);
        canvas.drawRoundRect(cx + padOff, brY - padH / 2f, cx + padOff + padW, brY + padH / 2f, padW * 0.5f, padW * 0.5f, pad);
    }
}

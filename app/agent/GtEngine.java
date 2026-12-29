package su.dsr.f515gtweaks;

import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * GtEngine — root-процесс твика приборки: читает CarProperty (RPM, температура
 * ОЖ, педаль тормоза) и сам рисует виджет на дисплее приборки (без
 * foreground-сервиса приложения, без разрешений SYSTEM_ALERT_WINDOW и без
 * уведомлений; окно uid 0 на дисплее 1). Пишет engine.txt для статуса:
 * "<epoch_ms> <rpm|ERR> <coolant|ERR> <brake|ERR>".
 */
public final class GtEngine {
    private static final int RPM_ID = 0x2140016c;
    private static final int COOLANT_ID = 0x21400174;
    private static final int BRAKE_ID = 0x21400143;
    private static final String ENGINE_FILE = "/data/local/tmp/f515gtweaks/engine.txt";

    private static Handler ui;
    private static EngineGaugeView gauge;
    private static WindowManager wm;
    private static Context displayContext;
    private static android.view.View attached;
    private static long attachedAt;
    private static int attachAttempts;

    private static Object connect() throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        Object car = sm.getMethod("getService", String.class).invoke(null, "car_service");
        if (car == null) throw new IllegalStateException("car_service not registered");
        Object iCar = asInterface("android.car.ICar$Stub", car);
        Object propBinder = Class.forName("android.car.ICar")
                .getMethod("getCarService", String.class).invoke(iCar, "property");
        if (propBinder == null) throw new IllegalStateException("getCarService(property) null");
        return asInterface("android.car.hardware.property.ICarProperty$Stub", propBinder);
    }

    private static Object asInterface(String stub, Object binder) throws Exception {
        Class<?> binderClass = Class.forName("android.os.IBinder");
        return Class.forName(stub).getMethod("asInterface", binderClass).invoke(null, binder);
    }

    private static String readValue(Object prop, int id) {
        try {
            Method m;
            try {
                m = prop.getClass().getMethod("getCarPropertyValue", int.class, int.class);
            } catch (NoSuchMethodException e) {
                m = prop.getClass().getMethod("getProperty", int.class, int.class);
            }
            Object value = m.invoke(prop, id, 0);
            if (value == null) return "ERR";
            Object v = value.getClass().getMethod("getValue").invoke(value);
            if (v == null) return "ERR";
            if (v instanceof int[]) {
                int[] arr = (int[]) v;
                if (arr.length == 0) return "ERR";
                return String.valueOf(arr[0]);
            }
            return String.valueOf(v);
        } catch (Throwable t) {
            return "ERR";
        }
    }

    private static void write(FileOutputStream fos, String s) throws Exception {
        byte[] b = s.getBytes("UTF-8");
        fos.getChannel().position(0);
        fos.write(b);
        fos.flush();
    }

    private static void readLoop(String path, int intervalMs) {
        FileOutputStream fos = null;
        Object prop = null;
        int errors = 0;
        while (true) {
            try {
                if (prop == null) prop = connect();
                final String rpm = readValue(prop, RPM_ID);
                final String temp = readValue(prop, COOLANT_ID);
                final String brake = readValue(prop, BRAKE_ID);
                if ("ERR".equals(rpm) && "ERR".equals(temp)) errors++;
                else errors = 0;
                if (errors >= 10) {
                    prop = null;
                    errors = 0;
                }
                if (fos == null) fos = new FileOutputStream(path, false);
                String line = String.format(Locale.ROOT, "%013d %-5s %-5s %-5s\n",
                        System.currentTimeMillis(), rpm, temp, brake);
                write(fos, line);
                Handler h = ui;
                if (h != null) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            if (gauge != null) gauge.onSample(rpm, temp, brake);
                        }
                    });
                }
            } catch (Throwable t) {
                if (fos != null) {
                    try { fos.close(); } catch (Throwable ignored) {}
                    fos = null;
                }
                prop = null;
                try { Thread.sleep(500); } catch (InterruptedException ignored) {}
            }
            try {
                Thread.sleep(intervalMs);
            } catch (InterruptedException ignored) {
                return;
            }
        }
    }

    private static void cleanupOverlay() {
        if (attached != null && wm != null) {
            try { wm.removeView(attached); } catch (Throwable ignored) {}
        }
        attached = null;
        gauge = null;
        wm = null;
        displayContext = null;
    }

    private static final Runnable attachLoop = new Runnable() {
        @Override
        public void run() {
            if (attached != null) return;
            attachAttempts++;
            if (tryAttach()) {
                attachAttempts = 0;
            } else if (attachAttempts < 60) {
                ui.postDelayed(this, 2000L);
            }
        }
    };

    private static final Runnable watchLoop = new Runnable() {
        @Override
        public void run() {
            if (attached != null && System.currentTimeMillis() - attachedAt > 1500L
                    && (!attached.isAttachedToWindow() || attached.getWindowToken() == null)) {
                cleanupOverlay();
                attachAttempts = 0;
                ui.postDelayed(attachLoop, 1500L);
            }
            ui.postDelayed(this, 2000L);
        }
    };

    private static Display findClusterDisplay(Context ctx) {
        try {
            DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
            if (dm == null) return null;
            Display fallback = null;
            for (Display d : dm.getDisplays()) {
                if (d.getDisplayId() == Display.DEFAULT_DISPLAY || d.getState() != Display.STATE_ON) continue;
                Display.Mode m = d.getMode();
                int w = m != null ? m.getPhysicalWidth() : 0;
                int h = m != null ? m.getPhysicalHeight() : 0;
                if (w == 1280 && h == 480) return d;
                if (fallback == null) fallback = d;
            }
            return fallback;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean tryAttach() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("systemMain").invoke(null);
            Context ctx = (Context) at.getMethod("getSystemContext").invoke(thread);
            Display display = findClusterDisplay(ctx);
            if (display == null) return false;
            displayContext = ctx.createDisplayContext(display);
            wm = (WindowManager) displayContext.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) return false;
            gauge = new EngineGaugeView(displayContext);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    352, 340, 2038,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = 880;
            lp.y = 70;
            wm.addView(gauge, lp);
            attached = gauge;
            attachedAt = System.currentTimeMillis();
            return true;
        } catch (Throwable t) {
            cleanupOverlay();
            return false;
        }
    }

    public static void main(String[] args) throws Exception {
        String path = args.length > 0 ? args[0] : ENGINE_FILE;
        int intervalMs = args.length > 1 ? Integer.parseInt(args[1]) : 100;
        Looper.prepareMainLooper();
        ui = new Handler(Looper.getMainLooper());
        Thread reader = new Thread(new Runnable() {
            @Override
            public void run() {
                readLoop(path, intervalMs);
            }
        }, "gtengine-reader");
        reader.setDaemon(true);
        reader.start();
        ui.post(attachLoop);
        ui.postDelayed(watchLoop, 2000L);
        Looper.loop();
    }
}

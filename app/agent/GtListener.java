import android.content.ComponentName;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.view.KeyEvent;

import java.io.File;
import java.io.FileWriter;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * GtListener — медиа-слушатель кнопок руля для F515 G-Tweaks.
 *
 * Запускается как app_process в домене shell (runcon u:r:shell:s0), uid/gid 1000.
 * Через IActivityManager.peekService(CoreSystemServer) -> ICoreSystemServer
 * получает binder input_policy и регистрирует собственный IKeyEventCallback
 * на сцену 525 (scene_wd_hw_h5, приоритет 12 > медиасцен 11): кнопки 85/87/88
 * перехватываются у штатных медиасцен, поэтому двойного срабатывания нет.
 * На нажатие слушатель инжектит DOWN+UP медиа-клавиши в активную MediaSession
 * Android (флаг 0x8000 вендорного KeycodeUtil), что покрывает Яндекс.Музыку/Навигатор, BT и AA.
 */
public class GtListener extends Binder {
    private static final String DIR = "/data/local/tmp/f515gtweaks/";
    private static final String LOG = DIR + "listener.log";
    private static final long LOG_MAX = 100000L;
    private static final long RECONNECT_MS = 2000L;

    private static final int SCENE_CAPTURE = 525;
    private static final int TX_GET_SERVICE = 2;
    private static final int TX_ADD_KEY = 1;
    private static final String POLICY_DESCRIPTOR = "ts.car.input.IHardKeyPolicyManager";
    private static final String CALLBACK_DESCRIPTOR = "ts.car.input.IKeyEventCallback";
    private static final String CORE_DESCRIPTOR = "com.core.lib.common.ICoreSystemServer";
    private static final String CORE_COMPONENT = "com.core.system.service/.CoreSystemServer";

    private static final Object LOCK = new Object();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static volatile IBinder policy;
    private static IBinder callbackBinder;

    private static Object inputManager;
    private static Method injectM;
    private static Method keyActivityInjectM;
    private static Class<?> keyEventClass;
    private static java.lang.reflect.Constructor<?> keyEventCtor;
    private static Method changeFlagsM;
    private static Method getKeyCodeM;
    private static Method getFlagsM;
    private static Method getDownTimeM;
    private static Method getRepeatCountM;
    private static Method uptimeMillisM;

    private static int lastKey = -1;
    private static long lastDown = -1;

    private static synchronized void log(String s) {
        try {
            File f = new File(LOG);
            boolean append = !(f.exists() && f.length() > LOG_MAX);
            FileWriter fw = new FileWriter(f, append);
            fw.write(s + "\n");
            fw.close();
        } catch (Exception ignored) {
        }
    }

    private static void initInput() throws Exception {
        keyEventClass = KeyEvent.class;
        keyEventCtor = keyEventClass.getConstructor(long.class, long.class, int.class, int.class, int.class);
        changeFlagsM = keyEventClass.getMethod("changeFlags", keyEventClass, int.class);
        getKeyCodeM = keyEventClass.getMethod("getKeyCode");
        getFlagsM = keyEventClass.getMethod("getFlags");
        getDownTimeM = keyEventClass.getMethod("getDownTime");
        getRepeatCountM = keyEventClass.getMethod("getRepeatCount");
        uptimeMillisM = Class.forName("android.os.SystemClock").getMethod("uptimeMillis");
        Class<?> inputEventClass = Class.forName("android.view.InputEvent");
        Class<?> inputManagerClass = Class.forName("android.hardware.input.InputManager");
        injectM = inputManagerClass.getDeclaredMethod("injectInputEvent", inputEventClass, int.class);
        injectM.setAccessible(true);
        try {
            Method getInstance = inputManagerClass.getMethod("getInstance");
            inputManager = getInstance.invoke(null);
        } catch (Throwable ignored) {
        }
        if (inputManager == null) {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("systemMain").invoke(null);
            Object ctx = at.getMethod("getSystemContext").invoke(thread);
            inputManager = Class.forName("android.content.Context").getMethod("getSystemService", String.class).invoke(ctx, "input");
        }
    }

    private static boolean injectKey(int keyCode) {
        try {
            long now = (Long) uptimeMillisM.invoke(null);
            // 0x8000 — вендорный флаг KeycodeUtil (не KeyEvent.FLAG_FROM_SYSTEM);
            // помечает наши события и исключает повторный перехват политикой.
            Object down = changeFlagsM.invoke(null, keyEventCtor.newInstance(now, now, 0, keyCode, 0), 0x8000);
            Object up = changeFlagsM.invoke(null, keyEventCtor.newInstance(now, now + 1, 1, keyCode, 0), 0x8000);
            boolean okDown = (Boolean) injectM.invoke(inputManager, down, 2);
            boolean okUp = (Boolean) injectM.invoke(inputManager, up, 2);
            log("inject key=" + keyCode + " down=" + okDown + " up=" + okUp);
            return okDown || okUp;
        } catch (Throwable t) {
            log("inject EXC " + t);
            return false;
        }
    }

    private static void handleKey(KeyEvent ev, int scene, int display) {
        try {
            int keyCode = (Integer) getKeyCodeM.invoke(ev);
            int flags = (Integer) getFlagsM.invoke(ev);
            long downTime = (Long) getDownTimeM.invoke(ev);
            int repeat = (Integer) getRepeatCountM.invoke(ev);
            if ((flags & 0x8000) != 0) {
                return;
            }
            if (ev.getAction() != KeyEvent.ACTION_UP) {
                return;
            }
            if ((flags & KeyEvent.FLAG_LONG_PRESS) != 0 || repeat != 0) {
                return;
            }
            if (keyCode != 85 && keyCode != 87 && keyCode != 88) {
                return;
            }
            synchronized (GtListener.class) {
                if (keyCode == lastKey && downTime == lastDown) {
                    return;
                }
                lastKey = keyCode;
                lastDown = downTime;
            }
            log("key=" + keyCode + " downTime=" + downTime + " scene=" + scene + " display=" + display);
            injectKey(keyCode);
        } catch (Throwable t) {
            log("handle EXC " + t);
        }
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
        if (code == 1) {
            try {
                data.enforceInterface(CALLBACK_DESCRIPTOR);
                final KeyEvent ev = data.readInt() != 0 ? KeyEvent.CREATOR.createFromParcel(data) : null;
                final int scene = data.readInt();
                final int display = data.readInt();
                if (ev != null) {
                    WORKER.execute(new Runnable() {
                        @Override
                        public void run() {
                            handleKey(ev, scene, display);
                        }
                    });
                }
            } catch (Throwable t) {
                log("cb EXC " + t);
            }
            if (reply != null) {
                reply.writeNoException();
            }
            return true;
        }
        if (code == 2) {
            if (reply != null) {
                reply.writeNoException();
            }
            return true;
        }
        try {
            return super.onTransact(code, data, reply, flags);
        } catch (Throwable t) {
            return false;
        }
    }

    private static IBinder getPolicyBinder() throws Exception {
        Object am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
        Method peek = am.getClass().getMethod("peekService", Intent.class, String.class, String.class);
        Intent intent = new Intent().setComponent(ComponentName.unflattenFromString(CORE_COMPONENT));
        IBinder core = (IBinder) peek.invoke(am, intent, null, "android");
        if (core == null) {
            return null;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(CORE_DESCRIPTOR);
            data.writeString("input_policy");
            core.transact(TX_GET_SERVICE, data, reply, 0);
            reply.readException();
            return reply.readStrongBinder();
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static boolean register(IBinder binder, IBinder callback) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(POLICY_DESCRIPTOR);
            data.writeStrongBinder(callback);
            data.writeInt(SCENE_CAPTURE);
            binder.transact(TX_ADD_KEY, data, reply, 0);
            reply.readException();
            return true;
        } catch (Throwable t) {
            log("register EXC " + t);
            return false;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static boolean ensureRegistered(boolean first) {
        synchronized (LOCK) {
            IBinder current = policy;
            if (current != null && current.isBinderAlive()) {
                return true;
            }
            if (current != null) {
                log("input_policy died, reconnect");
            }
            policy = null;
            try {
                IBinder next = getPolicyBinder();
                if (next == null) {
                    return false;
                }
                if (register(next, callbackBinder)) {
                    policy = next;
                    log("READY pid=" + android.os.Process.myPid() + " scene=" + SCENE_CAPTURE);
                    return true;
                }
            } catch (Throwable t) {
                if (first) {
                    log("connect EXC " + t);
                }
            }
            return false;
        }
    }

    public static void main(String[] args) throws Exception {
        try {
            if (android.os.Process.myUid() == 0) {
                Class<?> os = Class.forName("android.system.Os");
                try {
                    os.getMethod("setgroups", int[].class).invoke(null, (Object) new int[0]);
                } catch (Throwable ignored) {
                }
                os.getMethod("setgid", int.class).invoke(null, 1000);
                os.getMethod("setuid", int.class).invoke(null, 1000);
            }
        } catch (Throwable t) {
            log("setuid EXC " + t);
            return;
        }
        log("start pid=" + android.os.Process.myPid() + " uid=" + android.os.Process.myUid());
        try {
            initInput();
        } catch (Throwable t) {
            log("initInput EXC " + t);
            return;
        }
        callbackBinder = new GtListener();
        boolean first = true;
        while (true) {
            if (ensureRegistered(first)) {
                first = false;
            } else if (!first) {
                // политика перезапустилась/недоступна — пробуем переподключиться
                first = true;
            }
            Thread.sleep(RECONNECT_MS);
        }
    }
}

package su.dsr.f515gtweaks;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

final class UpdateManager {
    static final String REPO = "galiy/f515GTweaks";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String PREFS = "gtweaks_prefs";
    private static final String KEY_AUTO = "auto_update_enabled";
    private static final int MAX_JSON = 1024 * 1024;
    private static final long MAX_APK = 150L * 1024L * 1024L;
    private static final String DIR = WheelMediaTweak.DIR;
    private static final Object LOCK = new Object();
    private static Info cachedInfo;
    private static long cachedAt;

    private UpdateManager() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isAutoUpdateEnabled(Context context) {
        return prefs(context).getBoolean(KEY_AUTO, true);
    }

    static void setAutoUpdateEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_AUTO, enabled).apply();
    }

    static String currentVersion(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.versionName == null ? "?" : info.versionName;
        } catch (Throwable t) {
            return "?";
        }
    }

    static final class Info {
        String latestVersion = "";
        String apkUrl = null;
        String shaUrl = null;
        String shaName = null;
        String apkName = null;
        String error = null;
        boolean newer = false;
    }

    static final class Outcome {
        Info info = new Info();
        String message = null;
    }

    private static String httpGetString(String url, int timeoutMs, int maxBytes) throws Exception {
        if (url == null || !url.startsWith("https://")) throw new IllegalStateException("не HTTPS URL");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "F515-G-Tweaks");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IllegalStateException("HTTP " + code);
            int cl = c.getContentLength();
            if (cl > maxBytes) throw new IllegalStateException("слишком большой ответ");
            InputStream in = c.getInputStream();
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > maxBytes) throw new IllegalStateException("слишком большой ответ");
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), "UTF-8");
            } finally {
                in.close();
            }
        } finally {
            c.disconnect();
        }
    }

    private static int comparePrerelease(String a, String b) {
        if (a.isEmpty() && b.isEmpty()) return 0;
        if (a.isEmpty()) return 1;
        if (b.isEmpty()) return -1;
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            if (i >= pa.length) return -1;
            if (i >= pb.length) return 1;
            String x = pa[i];
            String y = pb[i];
            boolean nx = x.matches("[0-9]+");
            boolean ny = y.matches("[0-9]+");
            int cmp;
            if (nx && ny) {
                cmp = Long.compare(parseLong(x), parseLong(y));
            } else if (nx != ny) {
                cmp = nx ? -1 : 1;
            } else {
                cmp = x.compareTo(y);
            }
            if (cmp != 0) return cmp < 0 ? -1 : 1;
        }
        return 0;
    }

    private static long parseLong(String s) {
        try { return Long.parseLong(s); } catch (Throwable t) { return 0L; }
    }

    static int compareVersions(String a, String b) {
        String[] na = splitVersion(a);
        String[] nb = splitVersion(b);
        String coreA = na[0];
        String preA = na[1];
        String coreB = nb[0];
        String preB = nb[1];
        String[] pa = coreA.split("\\.");
        String[] pb = coreB.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            long x = i < pa.length ? parseNumeric(pa[i]) : 0L;
            long y = i < pb.length ? parseNumeric(pb[i]) : 0L;
            if (x != y) return x < y ? -1 : 1;
        }
        int pc = comparePrerelease(preA, preB);
        return pc;
    }

    private static String[] splitVersion(String v) {
        if (v == null) return new String[]{"", ""};
        v = v.trim();
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        int plus = v.indexOf('+');
        if (plus >= 0) v = v.substring(0, plus);
        String pre = "";
        int dash = v.indexOf('-');
        if (dash >= 0) {
            pre = v.substring(dash + 1);
            v = v.substring(0, dash);
        }
        return new String[]{v, pre};
    }

    private static long parseNumeric(String s) {
        String digits = s.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return 0L;
        return parseLong(digits);
    }

    static Info check(Context context, boolean useCache) {
        synchronized (LOCK) {
            if (useCache && cachedInfo != null && System.currentTimeMillis() - cachedAt < 60000L) {
                return cachedInfo;
            }
            Info info = new Info();
            try {
                String body = httpGetString(API, 15000, MAX_JSON);
                JSONObject json = new JSONObject(body);
                String tag = json.optString("tag_name", "").trim();
                info.latestVersion = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
                JSONArray assets = json.optJSONArray("assets");
                String wantName = null;
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.getJSONObject(i);
                        String name = a.optString("name", "");
                        String lower = name.toLowerCase();
                        String url = a.optString("browser_download_url", "");
                        if (lower.endsWith(".apk") && info.apkUrl == null) {
                            if (tag.isEmpty() || lower.contains(tag.toLowerCase().replace("v", ""))) {
                                info.apkUrl = url;
                                info.apkName = name;
                            }
                        }
                    }
                    if (info.apkUrl == null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            String name = a.optString("name", "");
                            if (name.toLowerCase().endsWith(".apk")) {
                                info.apkUrl = a.optString("browser_download_url", "");
                                info.apkName = name;
                                break;
                            }
                        }
                    }
                    if (info.apkName != null) {
                        wantName = info.apkName + ".sha256";
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            String name = a.optString("name", "");
                            if (name.equals(wantName)) {
                                info.shaUrl = a.optString("browser_download_url", "");
                                info.shaName = name;
                                break;
                            }
                        }
                    }
                    if (info.shaUrl == null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            String name = a.optString("name", "");
                            if (name.toLowerCase().endsWith(".apk.sha256")) {
                                info.shaUrl = a.optString("browser_download_url", "");
                                info.shaName = name;
                                break;
                            }
                        }
                    }
                }
                String current = currentVersion(context);
                int cmp = compareVersions(info.latestVersion, current);
                info.newer = cmp > 0;
                if (info.newer && (info.apkUrl == null || !info.apkUrl.startsWith("https://"))) {
                    info.error = "в релизе нет APK (HTTPS)";
                    info.newer = false;
                } else if (info.newer && (info.shaUrl == null || !info.shaUrl.startsWith("https://"))) {
                    info.error = "в релизе нет .apk.sha256";
                    info.newer = false;
                }
            } catch (Throwable t) {
                String m = t.getMessage();
                info.error = m == null || m.isEmpty() ? t.getClass().getSimpleName() : m;
                info.newer = false;
            }
            cachedInfo = info;
            cachedAt = System.currentTimeMillis();
            return info;
        }
    }

    static Info checkCached(Context context) {
        return check(context, true);
    }

    private static String sha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        FileInputStream in = new FileInputStream(file);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        } finally {
            in.close();
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b & 255));
        return sb.toString();
    }

    private static File downloadApk(Context context, Info info) throws Exception {
        if (info.apkUrl == null) throw new IllegalStateException("нет ссылки на APK");
        if (info.apkUrl == null || !info.apkUrl.startsWith("https://")) throw new IllegalStateException("APK URL не HTTPS");
        File out = new File(context.getCacheDir(), "update.apk");
        if (out.exists()) out.delete();
        boolean ok = false;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(info.apkUrl).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(60000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "F515-G-Tweaks/" + currentVersion(context));
            try {
                int code = c.getResponseCode();
                if (code != 200) throw new IllegalStateException("HTTP " + code);
                long cl = c.getContentLength();
                if (cl > MAX_APK) throw new IllegalStateException("APK слишком большой");
                InputStream in = c.getInputStream();
                FileOutputStream fos = new FileOutputStream(out);
                try {
                    byte[] buf = new byte[16384];
                    int n;
                    long total = 0;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > MAX_APK) throw new IllegalStateException("APK слишком большой");
                        fos.write(buf, 0, n);
                    }
                    fos.flush();
                } finally {
                    fos.close();
                    in.close();
                }
            } finally {
                c.disconnect();
            }
            if (info.shaUrl == null) throw new IllegalStateException("нет .sha256");
            String expected = httpGetString(info.shaUrl, 15000, 4096).trim();
            int sp = expected.indexOf(' ');
            if (sp > 0) expected = expected.substring(0, sp);
            expected = expected.trim().toLowerCase();
            String actual = sha256(out);
            if (!expected.equals(actual)) throw new IllegalStateException("SHA256 не совпадает");
            ok = true;
            return out;
        } finally {
            if (!ok && out.exists()) out.delete();
        }
    }

    static void cleanupLeftovers(Context context) {
        synchronized (LOCK) {
            cleanupLocked(context);
        }
    }

    private static final int CLEAN_OK = 0;
    private static final int CLEAN_BUSY = 1;
    private static final int CLEAN_ERROR = 2;

    private static final class CleanResult {
        int state = CLEAN_ERROR;
        String error = null;
    }

    private static CleanResult cleanupLocked(Context context) {
        CleanResult cr = new CleanResult();
        try {
            Privilege privilege = new Privilege(context);
            Privilege.Result helper = WheelMediaTweak.installHelper(context, privilege);
            if (!helper.ok) {
                cr.state = CLEAN_ERROR;
                cr.error = TweakManager.describeError(helper);
                return cr;
            }
            Privilege.Result r = privilege.exec("sh '" + WheelMediaTweak.HELPER + "' update_cleanup");
            if (!r.ok) {
                cr.state = CLEAN_ERROR;
                cr.error = TweakManager.describeError(r);
                return cr;
            }
            String out = r.output == null ? "" : r.output.trim();
            if (out.contains("BUSY")) {
                cr.state = CLEAN_BUSY;
                return cr;
            }
            if (!out.contains("OK")) {
                cr.state = CLEAN_ERROR;
                cr.error = "неожиданный ответ helper: " + out;
                return cr;
            }
        } catch (Throwable t) {
            cr.state = CLEAN_ERROR;
            String m = t.getMessage();
            cr.error = m == null || m.isEmpty() ? t.getClass().getSimpleName() : m;
            return cr;
        }
        try {
            File dir = context.getCacheDir();
            File[] names = new File[]{new File(dir, "update.apk"), new File(dir, "update.result"),
                    new File(dir, "update.log"), new File(dir, "update.result.tmp")};
            for (File f : names) {
                if (f.exists()) f.delete();
            }
        } catch (Throwable ignored) {
        }
        cr.state = CLEAN_OK;
        return cr;
    }

    static Outcome runUpdate(Context context) {
        synchronized (LOCK) {
            Outcome outcome = new Outcome();
            CleanResult cr = cleanupLocked(context);
            if (cr.state == CLEAN_BUSY) {
                outcome.message = "установка уже выполняется";
                return outcome;
            }
            if (cr.state == CLEAN_ERROR) {
                outcome.message = "проверка блокировки обновления: " + cr.error;
                return outcome;
            }
            Info info = check(context, false);
            outcome.info = info;
            if (info.error != null) {
                outcome.message = "проверка: " + info.error;
                return outcome;
            }
            if (info.latestVersion == null || info.latestVersion.isEmpty()) {
                outcome.message = "версия релиза не определена";
                return outcome;
            }
            if (Thread.currentThread().isInterrupted()) {
                outcome.message = "обновление прервано";
                return outcome;
            }
            String cur = currentVersion(context);
            int cmp = compareVersions(info.latestVersion, cur);
            if (cmp < 0) {
                outcome.message = "текущая версия новее релиза (" + info.latestVersion + ")";
                return outcome;
            }
            if (!info.newer) {
                outcome.message = "установлена последняя версия (" + info.latestVersion + ")";
                return outcome;
            }
            File cacheApk = null;
            try {
                cacheApk = downloadApk(context, info);
                if (Thread.currentThread().isInterrupted()) {
                    return fail(outcome, "обновление прервано", cacheApk);
                }
                Privilege privilege = new Privilege(context);
                Privilege.Result helper = WheelMediaTweak.installHelper(context, privilege);
                if (!helper.ok) {
                    return fail(outcome, "нет helper: " + TweakManager.describeError(helper), cacheApk);
                }
                String cmd = "setsid sh '" + WheelMediaTweak.HELPER + "' update_install '" + cacheApk.getAbsolutePath()
                        + "' '" + context.getCacheDir().getAbsolutePath() + "' </dev/null >/dev/null 2>&1";
                final Privilege lp = privilege;
                final Privilege.Result[] execResult = new Privilege.Result[1];
                final Throwable[] execError = new Throwable[1];
                final boolean[] execDone = new boolean[1];
                Thread execThread = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            execResult[0] = lp.exec(cmd);
                        } catch (Throwable t) {
                            execError[0] = t;
                        } finally {
                            synchronized (execDone) {
                                execDone[0] = true;
                            }
                        }
                    }
                }, "gtweaks-update-exec");
                execThread.setDaemon(true);
                execThread.start();
                File res = new File(context.getCacheDir(), "update.result");
                File lf = new File(context.getCacheDir(), "update.log");
                long deadline = System.currentTimeMillis() + 180000L;
                while (true) {
                    if (res.isFile()) {
                        return finishResult(outcome, context, res, lf, cacheApk);
                    }
                    boolean done;
                    synchronized (execDone) {
                        done = execDone[0];
                    }
                    boolean interrupted = Thread.currentThread().isInterrupted();
                    if (!done) {
                        if (interrupted) {
                            outcome.message = "установка продолжается в фоне";
                            return outcome;
                        }
                        if (System.currentTimeMillis() >= deadline) {
                            outcome.message = "установка продолжается в фоне";
                            return outcome;
                        }
                        try { Thread.sleep(200L); } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            outcome.message = "установка продолжается в фоне";
                            return outcome;
                        }
                        continue;
                    }
                    if (res.isFile()) {
                        return finishResult(outcome, context, res, lf, cacheApk);
                    }
                    Privilege.Result r = execResult[0];
                    Throwable err = execError[0];
                    if (err == null && r != null && r.ok) {
                        outcome.message = "Установка запущена, приложение перезапускается";
                        return outcome;
                    }
                    if (r != null && r.rc == 99) {
                        outcome.message = "установка уже выполняется";
                        return outcome;
                    }
                    if (updateLockAlive()) {
                        if (interrupted) {
                            outcome.message = "установка продолжается в фоне";
                            return outcome;
                        }
                        if (System.currentTimeMillis() >= deadline) {
                            outcome.message = "установка продолжается в фоне";
                            return outcome;
                        }
                        try { Thread.sleep(200L); } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            outcome.message = "установка продолжается в фоне";
                            return outcome;
                        }
                        continue;
                    }
                    cleanupLocked(context);
                    String detail = err != null
                            ? (err.getMessage() == null || err.getMessage().isEmpty() ? err.getClass().getSimpleName() : err.getMessage())
                            : TweakManager.describeError(r);
                    return fail(outcome, "не удалось запустить установку: " + detail, cacheApk);
                }
            } catch (Throwable t) {
                String m = t.getMessage();
                return fail(outcome, m == null || m.isEmpty() ? t.getClass().getSimpleName() : m, cacheApk);
            }
        }
    }

    private static boolean updateLockAlive() {
        try {
            File lock = new File(DIR, "update.lock");
            if (!lock.isDirectory()) return false;
            String pid = readSmall(new File(lock, "pid")).trim();
            if (pid.isEmpty()) return false;
            for (int i = 0; i < pid.length(); i++) {
                if (!Character.isDigit(pid.charAt(i))) return false;
            }
            File proc = new File("/proc/" + pid);
            if (!proc.isDirectory()) return false;
            String cmd = readSmall(new File(proc, "cmdline")).replace('\0', ' ');
            return cmd.contains("tweak.sh") && cmd.contains("update_install");
        } catch (Throwable t) {
            return false;
        }
    }

    private static Outcome finishResult(Outcome o, Context context, File res, File lf, File cacheApk) {
        String rc = readSmall(res).trim();
        try { res.delete(); } catch (Throwable ignored) {}
        if ("0".equals(rc)) {
            try { lf.delete(); } catch (Throwable ignored) {}
            o.message = "Установка запущена, приложение перезапускается";
            return o;
        }
        String log = lf.isFile() ? readSmall(lf).trim() : "";
        try { lf.delete(); } catch (Throwable ignored) {}
        cleanupLocked(context);
        if ("99".equals(rc)) {
            return fail(o, "установка уже выполняется", null);
        }
        return fail(o, "установка не удалась (rc=" + rc + ")" + (log.isEmpty() ? "" : ": " + log), cacheApk);
    }

    private static Outcome fail(Outcome o, String msg, File cacheApk) {
        o.message = msg;
        if (cacheApk != null && cacheApk.exists()) {
            try { cacheApk.delete(); } catch (Throwable ignored) {}
        }
        return o;
    }

    private static String readSmall(File f) {
        try {
            FileInputStream in = new FileInputStream(f);
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[1024];
                int n;
                int total = 0;
                while ((n = in.read(b)) > 0 && total < 4096) {
                    out.write(b, 0, n);
                    total += n;
                }
                return new String(out.toByteArray(), "UTF-8");
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return "";
        }
    }
}

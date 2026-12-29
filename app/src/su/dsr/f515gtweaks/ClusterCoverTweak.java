package su.dsr.f515gtweaks;

import android.content.Context;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

final class ClusterCoverTweak {
    static final String ASSET_JS = "cover.js";
    static final String REMOTE_JS = WheelMediaTweak.DIR + "/cover.js";
    private static final int CHUNK = 40000;

    private ClusterCoverTweak() {
    }

    private static byte[] readAsset(Context context, String name) throws Exception {
        InputStream in = context.getAssets().open(name);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    static Privilege.Result writeJs(Context context, Privilege privilege) {
        try {
            byte[] js = readAsset(context, ASSET_JS);
            String encoded = Base64.encodeToString(js, Base64.NO_WRAP);
            String tmp = REMOTE_JS + ".tmp";
            String tmpB64 = tmp + ".b64";
            String pre = "if [ -L '" + WheelMediaTweak.DIR + "' ]; then echo ERR_BAD_DIR; exit 2; fi\n"
                    + "mkdir -p '" + WheelMediaTweak.DIR + "' && chown 0:0 '" + WheelMediaTweak.DIR + "' && chmod 755 '" + WheelMediaTweak.DIR + "' || { echo ERR_BAD_DIR; exit 2; }\n"
                    + "if [ -L '" + REMOTE_JS + "' ]; then rm -f '" + REMOTE_JS + "'; fi\n"
                    + "rm -f '" + tmp + "' '" + tmpB64 + "' || { echo ERR_WRITE; exit 23; }";
            Privilege.Result result = privilege.exec(pre);
            if (!result.ok) {
                return result;
            }
            for (int offset = 0; offset < encoded.length(); offset += CHUNK) {
                int end = Math.min(encoded.length(), offset + CHUNK);
                String part = encoded.substring(offset, end);
                result = privilege.exec("printf '%s' '" + part + "' >> '" + tmpB64 + "' || { echo ERR_WRITE; exit 23; }");
                if (!result.ok) {
                    privilege.exec("rm -f '" + tmp + "' '" + tmpB64 + "'");
                    return result;
                }
            }
            result = privilege.exec("base64 -d '" + tmpB64 + "' > '" + tmp + "' && chown 0:0 '" + tmp + "' && chmod 644 '" + tmp + "' && mv -f '" + tmp + "' '" + REMOTE_JS + "' && chmod 644 '" + REMOTE_JS + "' && rm -f '" + tmpB64 + "' || { echo ERR_WRITE; exit 23; }");
            return result;
        } catch (Exception e) {
            String message = e.getMessage();
            if (message == null || message.isEmpty()) {
                message = e.getClass().getSimpleName();
            }
            return new Privilege.Result(false, -1, message);
        }
    }

    static Privilege.Result runHelper(Privilege privilege, String mode) {
        return privilege.exec("sh '" + WheelMediaTweak.HELPER + "' cover '" + mode + "'");
    }

    static Privilege.Result writeHooks(Context context, Privilege privilege) {
        Privilege.Result r = writeSmallAsset(context, privilege, "gt-coverhook64.so", WheelMediaTweak.DIR + "/gt-coverhook64.so");
        if (!r.ok) return r;
        return writeSmallAsset(context, privilege, "gt-coverhook32.so", WheelMediaTweak.DIR + "/gt-coverhook32.so");
    }

    private static Privilege.Result writeSmallAsset(Context context, Privilege privilege, String assetName, String dst) {
        try {
            byte[] data = readAsset(context, assetName);
            String encoded = Base64.encodeToString(data, Base64.NO_WRAP);
            String tmp = dst + ".tmp";
            String cmd = "if [ -L '" + WheelMediaTweak.DIR + "' ]; then echo ERR_BAD_DIR; exit 2; fi\n"
                    + "mkdir -p '" + WheelMediaTweak.DIR + "' && chown 0:0 '" + WheelMediaTweak.DIR + "' && chmod 755 '" + WheelMediaTweak.DIR + "' || { echo ERR_BAD_DIR; exit 2; }\n"
                    + "if [ -L '" + dst + "' ]; then rm -f '" + dst + "'; fi\n"
                    + "rm -f '" + tmp + "'\n"
                    + "echo '" + encoded + "' | base64 -d > '" + tmp + "' || { echo ERR_WRITE; exit 23; }\n"
                    + "chown 0:0 '" + tmp + "' && chmod 644 '" + tmp + "' || { echo ERR_WRITE; exit 23; }\n"
                    + "mv -f '" + tmp + "' '" + dst + "' || { echo ERR_WRITE; exit 23; }";
            return privilege.exec(cmd);
        } catch (Exception e) {
            String message = e.getMessage();
            if (message == null || message.isEmpty()) message = e.getClass().getSimpleName();
            return new Privilege.Result(false, -1, message);
        }
    }
}

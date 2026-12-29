package su.dsr.f515gtweaks;

import android.content.Context;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;

final class EngineTweak {
    static final String ASSET_DEX = "engine.dex";
    static final String REMOTE_DEX = WheelMediaTweak.DIR + "/engine.dex";

    private EngineTweak() {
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

    static Privilege.Result writeDex(Context context, Privilege privilege) {
        try {
            byte[] dex = readAsset(context, ASSET_DEX);
            String encoded = Base64.encodeToString(dex, Base64.NO_WRAP);
            String dst = REMOTE_DEX;
            String tmp = dst + ".tmp";
            String command = "if [ -L '" + WheelMediaTweak.DIR + "' ]; then echo ERR_BAD_DIR; exit 2; fi\n"
                    + "mkdir -p '" + WheelMediaTweak.DIR + "' && chown 0:0 '" + WheelMediaTweak.DIR + "' && chmod 755 '" + WheelMediaTweak.DIR + "' || { echo ERR_BAD_DIR; exit 2; }\n"
                    + "if [ -L '" + dst + "' ]; then rm -f '" + dst + "'; fi\n"
                    + "rm -f '" + tmp + "'\n"
                    + "echo '" + encoded + "' | base64 -d > '" + tmp + "' || { echo ERR_WRITE; exit 23; }\n"
                    + "chown 0:0 '" + tmp + "' && chmod 644 '" + tmp + "' || { echo ERR_WRITE; exit 23; }\n"
                    + "mv -f '" + tmp + "' '" + dst + "' || { echo ERR_WRITE; exit 23; }";
            return privilege.exec(command);
        } catch (Exception e) {
            String message = e.getMessage();
            if (message == null || message.isEmpty()) {
                message = e.getClass().getSimpleName();
            }
            return new Privilege.Result(false, -1, message);
        }
    }

    static String assetDexSha256(Context context) {
        try {
            byte[] data = readAsset(context, ASSET_DEX);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b & 255));
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    static Privilege.Result runHelper(Privilege privilege, String mode) {
        return privilege.exec("sh '" + WheelMediaTweak.HELPER + "' engine '" + mode + "'");
    }
}

package su.dsr.f515gtweaks;

import android.content.Context;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

final class WheelMediaTweak {
    static final String DIR = "/data/local/tmp/f515gtweaks";
    static final String DEX = DIR + "/listener.dex";
    static final String HELPER = DIR + "/tweak.sh";
    static final String ASSET_DEX = "listener.dex";
    static final String ASSET_HELPER = "tweak.sh";

    private WheelMediaTweak() {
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

    static Privilege.Result installHelper(Context context, Privilege privilege) throws Exception {
        byte[] script = readAsset(context, ASSET_HELPER);
        String encoded = Base64.encodeToString(script, Base64.NO_WRAP);
        String command = "if [ -L '" + DIR + "' ]; then echo ERR_BAD_DIR; exit 2; fi\n"
                + "mkdir -p '" + DIR + "' && chown 0:0 '" + DIR + "' && chmod 755 '" + DIR + "' || { echo ERR_BAD_DIR; exit 2; }\n"
                + "if [ -L '" + HELPER + "' ]; then rm -f '" + HELPER + "'; fi\n"
                + "rm -f '" + HELPER + ".tmp'\n"
                + "echo '" + encoded + "' | base64 -d > '" + HELPER + ".tmp' || { echo ERR_WRITE; exit 23; }\n"
                + "chown 0:0 '" + HELPER + ".tmp' && chmod 755 '" + HELPER + ".tmp' || { echo ERR_WRITE; exit 23; }\n"
                + "mv -f '" + HELPER + ".tmp' '" + HELPER + "' || { echo ERR_WRITE; exit 23; }";
        return privilege.exec(command);
    }

    static Privilege.Result writeListenerDex(Context context, Privilege privilege) throws Exception {
        byte[] dex = readAsset(context, ASSET_DEX);
        String encoded = Base64.encodeToString(dex, Base64.NO_WRAP);
        String command = "if [ -L '" + DIR + "' ]; then echo ERR_BAD_DIR; exit 2; fi\n"
                + "mkdir -p '" + DIR + "' && chown 0:0 '" + DIR + "' && chmod 755 '" + DIR + "' || { echo ERR_BAD_DIR; exit 2; }\n"
                + "if [ -L '" + DEX + "' ]; then rm -f '" + DEX + "'; fi\n"
                + "rm -f '" + DEX + ".tmp'\n"
                + "echo '" + encoded + "' | base64 -d > '" + DEX + ".tmp' || { echo ERR_WRITE; exit 23; }\n"
                + "chown 0:0 '" + DEX + ".tmp' && chmod 644 '" + DEX + ".tmp' || { echo ERR_WRITE; exit 23; }\n"
                + "if [ -f '" + DEX + "' ] && [ \"$(stat -c '%u' '" + DEX + "' 2>/dev/null)\" = \"0\" ] && cmp -s '" + DEX + ".tmp' '" + DEX + "'; then\n"
                + "  rm -f '" + DEX + ".tmp'\n"
                + "else\n"
                + "  mv -f '" + DEX + ".tmp' '" + DEX + "' && chmod 644 '" + DEX + "' && chown 0:0 '" + DEX + "' || { echo ERR_WRITE; exit 23; }\n"
                + "fi";
        return privilege.exec(command);
    }

    static Privilege.Result runHelper(Privilege privilege, String mode) {
        return privilege.exec("sh '" + HELPER + "' '" + mode + "'");
    }
}

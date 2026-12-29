package su.dsr.f515gtweaks;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

final class Privilege {
    static final String HOST = "127.0.0.1";
    static final int PORT = 5555;
    private static final int CONNECT_TIMEOUT_MS = 8000;

    private final Context context;

    Privilege(Context context) {
        this.context = context.getApplicationContext();
    }

    static final class Result {
        final boolean ok;
        final int rc;
        final String output;

        Result(boolean ok, int rc, String output) {
            this.ok = ok;
            this.rc = rc;
            this.output = output;
        }
    }

    private static byte[] asset(Context context, String name) throws Exception {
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

    private AdbClient connect() throws Exception {
        return new AdbClient(HOST, PORT, asset(this.context, "adbkey"), asset(this.context, "adbkey.pub"), CONNECT_TIMEOUT_MS);
    }

    Result exec(String script) {
        AdbClient client = null;
        try {
            client = connect();
            String wrapped = "(\n" + script + "\n) </dev/null 2>&1; echo __GT_RC=$?";
            String text = client.shell(wrapped).trim();
            int marker = text.lastIndexOf("__GT_RC=");
            if (marker < 0) {
                return new Result(false, -1, "команда не завершена");
            }
            String out = text.substring(0, marker).trim();
            int rc;
            try {
                rc = Integer.parseInt(text.substring(marker + "__GT_RC=".length()).trim());
            } catch (NumberFormatException e) {
                rc = -1;
            }
            return new Result(rc == 0, rc, out);
        } catch (Exception e) {
            String message = e.getMessage();
            if (message == null || message.isEmpty()) {
                message = e.getClass().getSimpleName();
            }
            return new Result(false, -1, message);
        } finally {
            if (client != null) {
                client.close();
            }
        }
    }
}

package su.dsr.f515gtweaks;

import android.util.Base64;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;

import javax.crypto.Cipher;

final class AdbClient implements Closeable {
    private static final int A_AUTH = 0x48545541;
    private static final int A_CLSE = 0x45534c43;
    private static final int A_CNXN = 0x4e584e43;
    private static final int A_OKAY = 0x59414b4f;
    private static final int A_OPEN = 0x4e45504f;
    private static final int A_WRTE = 0x45545257;
    private static final int A_VERSION = 0x01000000;
    private static final int MAXDATA = 262144;
    private static final int AUTH_TOKEN = 1;
    private static final int AUTH_SIGNATURE = 2;
    private static final int AUTH_RSAPUBLICKEY = 3;
    private static final int SHELL_TIMEOUT_MS = 60000;
    private static final byte[] SHA1_DIGEST_INFO = {
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
    };

    private static final class Message {
        int command;
        int arg0;
        int arg1;
        byte[] data = new byte[0];
    }

    private final DataInputStream in;
    private final OutputStream out;
    private final Socket socket;
    private int nextLocalId = 1;

    AdbClient(String host, int port, byte[] privatePem, byte[] publicKey, int timeoutMs) throws Exception {
        this.socket = new Socket();
        try {
            this.socket.connect(new InetSocketAddress(host, port), timeoutMs);
            this.socket.setSoTimeout(timeoutMs);
            this.in = new DataInputStream(new BufferedInputStream(this.socket.getInputStream()));
            this.out = new BufferedOutputStream(this.socket.getOutputStream());
            this.handshake(privatePem, publicKey);
        } catch (Exception e) {
            close();
            throw e;
        }
    }

    private void send(int command, int arg0, int arg1, byte[] data) throws IOException {
        if (data == null) {
            data = new byte[0];
        }
        int checksum = 0;
        for (byte b : data) {
            checksum += b & 255;
        }
        ByteBuffer header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(command).putInt(arg0).putInt(arg1).putInt(data.length).putInt(checksum).putInt(~command);
        this.out.write(header.array());
        if (data.length > 0) {
            this.out.write(data);
        }
        this.out.flush();
    }

    private Message recv() throws IOException {
        byte[] raw = new byte[24];
        this.in.readFully(raw);
        ByteBuffer header = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        Message message = new Message();
        message.command = header.getInt();
        message.arg0 = header.getInt();
        message.arg1 = header.getInt();
        int length = header.getInt();
        header.getInt();
        if ((~message.command) != header.getInt()) {
            throw new IOException("bad adb magic");
        }
        if (length < 0 || length > MAXDATA) {
            throw new IOException("bad adb payload length " + length);
        }
        if (length > 0) {
            message.data = new byte[length];
            this.in.readFully(message.data);
        }
        return message;
    }

    private void handshake(byte[] privatePem, byte[] publicKey) throws Exception {
        send(A_CNXN, A_VERSION, MAXDATA, "host::f515gtweaks ".getBytes("UTF-8"));
        PrivateKey key = loadKey(privatePem);
        byte[] pub = new String(publicKey, "UTF-8").trim().getBytes("UTF-8");
        int attempt = 0;
        for (int i = 0; i < 8; i++) {
            Message message = recv();
            if (message.command == A_CNXN) {
                return;
            }
            if (message.command == A_AUTH && message.arg0 == AUTH_TOKEN) {
                if (attempt == 0) {
                    send(A_AUTH, AUTH_SIGNATURE, 0, sign(key, message.data));
                    attempt++;
                } else {
                    send(A_AUTH, AUTH_RSAPUBLICKEY, 0, pub);
                }
            }
        }
        throw new IOException("adb auth failed");
    }

    private static PrivateKey loadKey(byte[] pem) throws Exception {
        String body = new String(pem, "UTF-8")
                .replaceAll("-----[A-Z ]+-----", "")
                .replaceAll("\\s", "");
        byte[] der = Base64.decode(body, Base64.DEFAULT);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private static byte[] sign(PrivateKey key, byte[] token) throws Exception {
        byte[] data = new byte[SHA1_DIGEST_INFO.length + token.length];
        System.arraycopy(SHA1_DIGEST_INFO, 0, data, 0, SHA1_DIGEST_INFO.length);
        System.arraycopy(token, 0, data, SHA1_DIGEST_INFO.length, token.length);
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        return cipher.doFinal(data);
    }

    String shell(String command) throws IOException {
        this.socket.setSoTimeout(SHELL_TIMEOUT_MS);
        int localId = this.nextLocalId++;
        int remoteId = 0;
        send(A_OPEN, localId, 0, ("shell:" + command).getBytes("UTF-8"));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        long deadline = System.currentTimeMillis() + 90000L;
        while (true) {
            if (System.currentTimeMillis() > deadline) {
                throw new IOException("adb shell timeout");
            }
            Message message = recv();
            if (message.command == A_OKAY) {
                remoteId = message.arg0;
            } else if (message.command == A_WRTE) {
                remoteId = message.arg0;
                output.write(message.data);
                send(A_OKAY, localId, remoteId, null);
            } else if (message.command == A_CLSE) {
                break;
            }
        }
        send(A_CLSE, localId, remoteId, null);
        return new String(output.toByteArray(), "UTF-8");
    }

    @Override
    public void close() {
        try {
            this.socket.close();
        } catch (IOException ignored) {
        }
    }
}

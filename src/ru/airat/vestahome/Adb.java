package ru.airat.vestahome;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.interfaces.RSAPrivateKey;
import java.util.Arrays;
import java.util.Base64;

/**
 * Маленький клиент adb. Подключается к отладке самой магнитолы (127.0.0.1) и выполняет команду от имени shell.
 * Нужен, чтобы включить свободные окна без компьютера. Всё решает пользователь: система показывает свой запрос на отладку.
 */
final class Adb implements AutoCloseable {
    /** Отладка по сети закрыта: никто не слушает порт. */
    static final class Closed extends IOException { }
    /** Пользователь не подтвердил запрос на отладку. */
    static final class Denied extends IOException { }

    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f, WRTE = 0x45545257, CLSE = 0x45534c43;
    private static final int VERSION = 0x01000000, MAX = 4096;
    private static final byte[] SHA1_PREFIX = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

    private final Socket socket = new Socket();
    private DataInputStream in;
    private OutputStream out;
    private int cmd, arg0, nextId = 1;
    private byte[] data;

    /** waitMs: сколько ждать, пока на экране подтвердят отладку. */
    Adb(int port, RSAPrivateKey key, int waitMs) throws IOException {
        try {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 3000);
        } catch (ConnectException | SocketTimeoutException e) {
            socket.close();
            throw new Closed();
        }
        try {
            in = new DataInputStream(socket.getInputStream());
            out = socket.getOutputStream();
            socket.setSoTimeout(5000);
            send(CNXN, VERSION, MAX, "host::vesta\0".getBytes("UTF-8"));
            boolean signed = false, offered = false;
            while (true) {
                read();
                if (cmd == CNXN) break;
                if (cmd != AUTH || arg0 != 1) continue;
                if (!signed) {
                    signed = true;
                    send(AUTH, 2, 0, sign(key, data));
                } else if (!offered) {      // ключ ещё не знаком: магнитола спросит пользователя
                    offered = true;
                    socket.setSoTimeout(waitMs);
                    send(AUTH, 3, 0, (publicKey(key) + " vesta\0").getBytes("UTF-8"));
                } else throw new Denied();
            }
            socket.setSoTimeout(15_000);
        } catch (SocketTimeoutException | EOFException e) {
            socket.close();
            throw new Denied();
        } catch (IOException | RuntimeException e) {
            socket.close();
            throw e;
        }
    }

    String shell(String command) throws IOException {
        int id = nextId++;
        send(OPEN, id, 0, ("shell:" + command + "\0").getBytes("UTF-8"));
        java.io.ByteArrayOutputStream text = new java.io.ByteArrayOutputStream();
        int remote = 0;
        while (true) {
            read();
            if (cmd == OKAY) remote = arg0;
            if (cmd == WRTE) {
                text.write(data);
                send(OKAY, id, arg0, new byte[0]);
            }
            if (cmd == CLSE) {
                if (remote != 0) send(CLSE, id, remote, new byte[0]);
                return text.toString("UTF-8").trim();
            }
        }
    }

    @Override public void close() throws IOException {
        socket.close();
    }

    private void send(int c, int a, int b, byte[] d) throws IOException {
        int sum = 0;
        for (byte x : d) sum += x & 0xff;
        ByteBuffer h = ByteBuffer.allocate(24 + d.length).order(ByteOrder.LITTLE_ENDIAN);
        h.putInt(c).putInt(a).putInt(b).putInt(d.length).putInt(sum).putInt(~c).put(d);
        out.write(h.array());
        out.flush();
    }

    private void read() throws IOException {
        byte[] h = new byte[24];
        in.readFully(h);
        ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
        cmd = b.getInt();
        arg0 = b.getInt();
        b.getInt();
        int n = b.getInt();
        if (n < 0 || n > 1 << 20) throw new IOException("adb: неверный пакет");
        data = new byte[n];
        in.readFully(data);
    }

    /** Подпись токена PKCS#1 v1.5; токен уже считается хешем SHA-1. */
    static byte[] sign(RSAPrivateKey k, byte[] token) {
        byte[] m = new byte[256];
        Arrays.fill(m, (byte) 0xff);
        m[0] = 0;
        m[1] = 1;
        int at = m.length - token.length - SHA1_PREFIX.length;
        m[at - 1] = 0;
        System.arraycopy(SHA1_PREFIX, 0, m, at, SHA1_PREFIX.length);
        System.arraycopy(token, 0, m, at + SHA1_PREFIX.length, token.length);
        return fixed(new BigInteger(1, m).modPow(k.getPrivateExponent(), k.getModulus()));
    }

    /** Открытый ключ в формате adb: длина, n0inv, модуль и R^2 с младшего слова, экспонента. */
    static String publicKey(RSAPrivateKey k) {
        BigInteger n = k.getModulus(), word = BigInteger.ONE.shiftLeft(32);
        ByteBuffer b = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64).putInt(n.modInverse(word).negate().intValue());
        b.put(reversed(fixed(n))).put(reversed(fixed(BigInteger.ONE.shiftLeft(4096).mod(n))));
        b.putInt(65537);
        return Base64.getEncoder().encodeToString(b.array());
    }

    private static byte[] fixed(BigInteger v) {
        byte[] s = v.toByteArray(), r = new byte[256];
        int n = Math.min(s.length, 256);
        System.arraycopy(s, s.length - n, r, 256 - n, n);
        return r;
    }

    private static byte[] reversed(byte[] a) {
        for (int i = 0, j = a.length - 1; i < j; i++, j--) {
            byte t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
        return a;
    }
}

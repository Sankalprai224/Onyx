package app.padlink;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.os.SystemClock;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The connection to the PC receiver. Built for latency:
 * <ul>
 *   <li>a touch is sent from the UI thread in the same call that handled it, with no queue;</li>
 *   <li>every change is repeated twice a few milliseconds later, so one lost UDP packet cannot
 *       leave a button stuck;</li>
 *   <li>the full state is sent 20 times a second even when nothing changes, which also keeps
 *       the Wi-Fi radio awake (a sleeping radio adds tens of milliseconds);</li>
 *   <li>the Wi-Fi low-latency lock is held while connected.</li>
 * </ul>
 * Packet format: see PROTOCOL.md.
 */
final class Link {
    interface Listener {
        /** Called on the main thread. {@code ms} is the smoothed round trip, or -1 when lost. */
        void onPing(int ms);
    }

    private static final int LEN = 25, MAC_OFF = 17, PORT = 7777;
    private static final int T_STATE = 1, T_PING = 2, T_PONG = 3, T_RUMBLE = 4, T_TELEM = 5;
    private static final long REPEAT1_MS = 4, REPEAT2_MS = 12, HEARTBEAT_MS = 50, PING_EVERY = 10;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object tx = new Object();
    private final byte[] out = new byte[LEN];
    private final ByteBuffer outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN);
    private DatagramPacket outPkt;

    private DatagramSocket sock;
    private Mac mac;
    private byte[] keyBytes;
    private HandlerThread thread;
    private Handler worker;
    private WifiManager.WifiLock wifiLock;
    private volatile boolean open;
    private volatile boolean playing;
    private Listener listener;
    private volatile RumbleListener rumbleListener;

    interface RumbleListener {
        /** Network thread. Motor strengths 0..255. */
        void onRumble(int large, int small);
    }

    void setRumbleListener(RumbleListener l) { rumbleListener = l; }

    private volatile TelemetryListener telemetryListener;

    interface TelemetryListener {
        /** Network thread, about 30 times a second while a racing game sends data. */
        void onTelemetry(int kerb, int slip, int shift);
    }

    void setTelemetryListener(TelemetryListener l) { telemetryListener = l; }

    // Current state, guarded by tx.
    private int buttons, lt, rt, lx, ly, rx, ry;
    private int seq, pingSeq, slot, repeats, beats, sendErrors;

    private volatile long lastPongNs;
    private volatile float smoothMs = -1;
    private int lastShown = Integer.MIN_VALUE;

    Link(Context context) { app = context.getApplicationContext(); }

    void setListener(Listener l) { listener = l; }
    boolean isOpen() { return open; }
    int pingMs() { return Math.round(smoothMs); }

    /** Opens the socket. Throws if the address is not usable. Resolving a name blocks: call off the UI thread. */
    void open(String host, String code, int slotIndex) throws Exception {
        close();
        InetAddress addr = InetAddress.getByName(host.trim());
        byte[] key = deriveKey(code);
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(key, "HmacSHA256"));
        DatagramSocket s = new DatagramSocket();
        s.connect(addr, PORT);
        try { s.setTrafficClass(0xB8); } catch (Exception ignored) { } // ask Wi-Fi for its fast queue
        synchronized (tx) {
            mac = m;
            keyBytes = key;
            sock = s;
            outPkt = new DatagramPacket(out, LEN);
            slot = slotIndex;
            buttons = lt = rt = lx = ly = rx = ry = 0;
            seq = 0;
            repeats = 2;
            beats = 0;
        }
        lastPongNs = SystemClock.elapsedRealtimeNanos();
        smoothMs = -1;
        lastShown = Integer.MIN_VALUE;
        open = true;

        WifiManager wm = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
        if (wm != null) {
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "padlink");
            wifiLock.setReferenceCounted(false);
            wifiLock.acquire();
        }
        thread = new HandlerThread("padlink-net", Process.THREAD_PRIORITY_URGENT_DISPLAY);
        thread.start();
        worker = new Handler(thread.getLooper());
        final DatagramSocket rs = s;
        Thread rxThread = new Thread(() -> receiveLoop(rs), "padlink-rx");
        rxThread.setPriority(Thread.MAX_PRIORITY);
        rxThread.start();
        worker.post(this::tick);
    }

    void close() {
        open = false;
        if (worker != null) worker.removeCallbacksAndMessages(null);
        if (thread != null) thread.quitSafely();
        thread = null;
        worker = null;
        if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        wifiLock = null;
        DatagramSocket s;
        synchronized (tx) { s = sock; sock = null; }
        if (s != null) s.close();
    }

    /** Sets the whole controller state and sends it now if it changed. Cheap enough for every touch event. */
    void update(int b, int ltv, int rtv, int lxv, int lyv, int rxv, int ryv) {
        synchronized (tx) {
            if (b == buttons && ltv == lt && rtv == rt && lxv == lx && lyv == ly && rxv == rx && ryv == ry) return;
            buttons = b; lt = ltv; rt = rtv; lx = lxv; ly = lyv; rx = rxv; ry = ryv;
            repeats = 0;
            if (playing) sendStateLocked();
        }
        Handler w = worker;
        if (w != null) {
            w.removeCallbacks(tickRunnable);
            w.postDelayed(tickRunnable, REPEAT1_MS);
        }
    }

    /** All inputs released (menu opened, app paused). */
    /** Only while playing is the state streamed, so the PC gets no controller while the app is on its home screen. */
    void setPlaying(boolean on) {
        playing = on;
        if (on) {
            synchronized (tx) { repeats = 0; }
            Handler w = worker;
            if (w != null) { w.removeCallbacks(tickRunnable); w.post(tickRunnable); }
        }
    }

    void setSlot(int s) { synchronized (tx) { slot = s; } }

    void release() { update(0, 0, 0, 0, 0, 0, 0); }

    private final Runnable tickRunnable = this::tick;

    /** Runs on the worker thread: repeat a fresh change, then keep the heartbeat going. */
    private void tick() {
        if (!open) return;
        long next;
        synchronized (tx) {
            if (sock == null) return;
            if (playing) {
                sendStateLocked();
                next = repeats == 0 ? REPEAT2_MS - REPEAT1_MS : HEARTBEAT_MS;
                if (repeats < 2) repeats++;
                if (++beats % PING_EVERY == 0) sendPingLocked();
            } else { // on the home screen: just a ping twice a second
                sendPingLocked();
                next = 500;
            }
        }
        checkLost();
        Handler w = worker;
        if (w != null) w.postDelayed(tickRunnable, next);
    }

    private void sendStateLocked() {
        outBuf.clear();
        outBuf.put((byte) 0xA7).put((byte) T_STATE).putShort((short) seq++);
        outBuf.putShort((short) buttons).put((byte) lt).put((byte) rt);
        outBuf.putShort((short) lx).putShort((short) ly).putShort((short) rx).putShort((short) ry);
        outBuf.put((byte) slot);
        sendLocked();
    }

    private void sendPingLocked() {
        outBuf.clear();
        outBuf.put((byte) 0xA7).put((byte) T_PING).putShort((short) pingSeq++);
        outBuf.putLong(SystemClock.elapsedRealtimeNanos());
        outBuf.position(16);
        outBuf.put((byte) slot);
        sendLocked();
    }

    /** Fills in the MAC and sends. The state packet is rebuilt each time, so the buffer is free to reuse. */
    private void sendLocked() {
        mac.update(out, 0, MAC_OFF);
        byte[] full = mac.doFinal();
        System.arraycopy(full, 0, out, MAC_OFF, 8);
        try {
            sock.send(outPkt);
        } catch (Exception e) {
            // Network down or unreachable: the lost-link check will report it.
            if (sendErrors++ % 100 == 0) Log.w("padlink", "send failed: " + e);
        }
    }

    /** Sends a ping right away (used while connecting, before the heartbeat has a chance to). */
    void pingNow() {
        Handler w = worker;
        if (w != null) w.post(() -> { synchronized (tx) { if (sock != null) sendPingLocked(); } });
    }

    private void receiveLoop(DatagramSocket s) {
        byte[] buf = new byte[64];
        DatagramPacket p = new DatagramPacket(buf, buf.length);
        Mac rm; // its own instance: Mac is not thread-safe, and Android's one cannot be cloned
        try {
            rm = Mac.getInstance("HmacSHA256");
            rm.init(new SecretKeySpec(keyBytes, "HmacSHA256"));
        } catch (Exception e) {
            Log.e("padlink", "cannot start receiver", e);
            return;
        }
        while (open && !s.isClosed()) {
            try {
                p.setLength(buf.length);
                s.receive(p);
            } catch (Exception e) {
                return;
            }
            if (p.getLength() != LEN || buf[0] != (byte) 0xA7 || (buf[1] != T_PONG && buf[1] != T_RUMBLE && buf[1] != T_TELEM)) continue;
            rm.update(buf, 0, MAC_OFF);
            byte[] full = rm.doFinal();
            boolean ok = true;
            for (int i = 0; i < 8; i++) ok &= full[i] == buf[MAC_OFF + i];
            if (!ok) continue;
            if (buf[1] == T_TELEM) {
                ByteBuffer t = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN);
                int speed = t.getShort(4) & 0xFFFF, gear = buf[6], shift = buf[7] & 255;
                int rpm = t.getShort(8) * 10, max = t.getShort(10) * 10;
                int kerb = buf[12] & 255, slip = buf[13] & 255;
                Telemetry.set(speed, gear, rpm, max, kerb, slip, shift);
                TelemetryListener tl = telemetryListener;
                if (tl != null) tl.onTelemetry(kerb, slip, shift);
                lastPongNs = SystemClock.elapsedRealtimeNanos();
                continue;
            }
            if (buf[1] == T_RUMBLE) {
                RumbleListener rl = rumbleListener;
                if (rl != null) rl.onRumble(buf[6] & 255, buf[7] & 255);
                lastPongNs = SystemClock.elapsedRealtimeNanos(); // the PC is clearly there
                continue;
            }
            long sent = ByteBuffer.wrap(buf, 4, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
            long now = SystemClock.elapsedRealtimeNanos();
            float ms = (now - sent) / 1e6f;
            if (ms < 0 || ms > 5000) continue;
            lastPongNs = now;
            smoothMs = smoothMs < 0 ? ms : smoothMs * 0.7f + ms * 0.3f;
            report(Math.max(1, Math.round(smoothMs)));
        }
    }

    private void checkLost() {
        if (SystemClock.elapsedRealtimeNanos() - lastPongNs > 2_500_000_000L) {
            smoothMs = -1;
            report(-1);
        }
    }

    private void report(int ms) {
        if (ms == lastShown) return;
        lastShown = ms;
        main.post(() -> { if (listener != null && open) listener.onPing(ms); });
    }

    private static byte[] deriveKey(String code) throws Exception {
        String c = code.toUpperCase(Locale.ROOT).replace("-", "").replace(" ", "");
        return MessageDigest.getInstance("SHA-256").digest(("padlink-v1:" + c).getBytes("UTF-8"));
    }
}

package app.padlink;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Finds Onyx receivers on the local network. It broadcasts a small query once a second and every
 * receiver answers directly, so no address has to be typed. The answer holds no secret: connecting
 * still needs the pairing code. See PROTOCOL.md.
 */
final class Discover {
    static final class Pc {
        String id, name, host;
        String code; // the pairing code, only while the PC has pairing open
        int busy = -1; // bit i set while player i+1 is taken on that PC; -1 when the PC does not say
        int port;
        long seen;
    }

    interface Listener {
        /** Main thread. Called whenever the list of PCs changes. */
        void onPcs(List<Pc> pcs);
    }

    private static final int PORT = 7778;
    private static final long FORGET_MS = 4500;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinkedHashMap<String, Pc> pcs = new LinkedHashMap<>();
    private volatile boolean running;
    private volatile int gen; // each start gets its own number, so a slow-to-finish old thread cannot stop a new one
    private DatagramSocket sock;
    private Listener listener;

    Discover(Context c) { app = c.getApplicationContext(); }

    synchronized void start(Listener l) {
        listener = l;
        if (running) return;
        running = true;
        final int g = ++gen;
        new Thread(() -> run(g), "padlink-discover").start();
    }

    synchronized void stop() {
        running = false;
        gen++;
        if (sock != null) sock.close();
    }

    private void run(int g) {
        DatagramSocket s;
        try {
            s = new DatagramSocket();
            s.setBroadcast(true);
            s.setSoTimeout(400);
            bindToWifi(s);
        } catch (Exception e) {
            synchronized (this) { if (gen == g) running = false; }
            return;
        }
        synchronized (this) { sock = s; }
        byte[] query = {'P', 'L', 'Q', 1};
        byte[] buf = new byte[128];
        long nextQuery = 0;
        while (running && gen == g) {
            long now = System.currentTimeMillis();
            if (now >= nextQuery) {
                nextQuery = now + 1000;
                for (InetAddress a : broadcasts()) {
                    try { s.send(new DatagramPacket(query, query.length, a, PORT)); } catch (Exception ignored) { }
                }
                if (prune(now)) publish();
            }
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                s.receive(p);
                if (parse(p)) publish();
            } catch (SocketTimeoutException ignored) {
            } catch (Exception e) {
                if (!running || gen != g) break;
            }
        }
        s.close();
        synchronized (this) { if (sock == s) sock = null; if (gen == g) running = false; }
    }

    /** Keep the query on Wi-Fi even when mobile data or a VPN is the default network. */
    private void bindToWifi(DatagramSocket s) {
        try {
            ConnectivityManager cm = app.getSystemService(ConnectivityManager.class);
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    n.bindSocket(s);
                    return;
                }
            }
        } catch (Exception ignored) {
        }
    }

    private List<InetAddress> broadcasts() {
        ArrayList<InetAddress> out = new ArrayList<>();
        try {
            out.add(InetAddress.getByName("255.255.255.255"));
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs != null && ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress b = ia.getBroadcast();
                    if (b != null && !out.contains(b)) out.add(b);
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private synchronized boolean parse(DatagramPacket p) {
        byte[] b = p.getData();
        int n = p.getLength();
        if (n < 15 || b[0] != 'P' || b[1] != 'L' || b[2] != 'A' || b[3] != 1) return false;
        int len = b[14] & 255;
        if (15 + len > n) return false;
        StringBuilder id = new StringBuilder();
        for (int i = 4; i < 12; i++) id.append(String.format("%02x", b[i]));
        Pc pc = pcs.get(id.toString());
        boolean changed = false;
        if (pc == null) {
            pc = new Pc();
            pc.id = id.toString();
            pcs.put(pc.id, pc);
            changed = true;
        }
        String name = new String(b, 15, len, StandardCharsets.UTF_8);
        String host = p.getAddress().getHostAddress();
        int port = (b[12] & 255) | ((b[13] & 255) << 8);
        String code = null;
        int busy = -1;
        for (int at = 15 + len; at + 2 <= n; ) { // optional extensions: tag, length, data
            int l = b[at + 1] & 255;
            if (at + 2 + l > n) break;
            if (b[at] == 'K' && l > 0) code = new String(b, at + 2, l, StandardCharsets.US_ASCII);
            else if (b[at] == 'O' && l == 1) busy = b[at + 2] & 15;
            at += 2 + l;
        }
        if (!name.equals(pc.name) || !host.equals(pc.host) || port != pc.port || (code == null) != (pc.code == null) || busy != pc.busy) changed = true;
        pc.busy = busy;
        pc.code = code;
        pc.name = name;
        pc.host = host;
        pc.port = port;
        pc.seen = System.currentTimeMillis();
        return changed;
    }

    private synchronized boolean prune(long now) {
        return pcs.values().removeIf(p -> now - p.seen > FORGET_MS);
    }

    private synchronized void publish() {
        final List<Pc> copy = new ArrayList<>();
        for (Pc p : pcs.values()) {
            Pc c = new Pc();
            c.id = p.id; c.name = p.name; c.host = p.host; c.port = p.port; c.seen = p.seen; c.code = p.code; c.busy = p.busy;
            copy.add(c);
        }
        Collections.sort(copy, (a, b) -> a.name.compareToIgnoreCase(b.name));
        final Listener l = listener;
        if (l != null) main.post(() -> l.onPcs(copy));
    }
}

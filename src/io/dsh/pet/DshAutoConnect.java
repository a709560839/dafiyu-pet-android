package io.dsh.pet;

import android.content.Context;

import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** 启动时静默探测已运行的 dsh-pet-sync，命中后直接保存地址，不再要求用户手动点连接。 */
public final class DshAutoConnect {
    private static volatile long lastAttempt;
    private static volatile boolean running;

    private DshAutoConnect() {}

    public static void ensure(Context context) {
        final Context ctx = context.getApplicationContext();
        SettingsStore s = SettingsStore.get(ctx);
        if (!s.dshChatEnabled || !s.dshAutoConnect) return;
        if (running || System.currentTimeMillis() - lastAttempt < 45_000) return;
        running = true;
        lastAttempt = System.currentTimeMillis();
        new Thread(() -> {
            try {
                String current = s.dshChatUrl == null ? "" : s.dshChatUrl.trim();
                String hit = probe(current);
                if (hit == null) hit = scanLocal();
                if (hit == null) hit = scanLan();
                if (hit == null) return;
                final String fh = hit;
                s.dshChatUrl = fh;
                s.save();
                DshConnection.set(true);
                PetManager m = PetManager.get();
                if (m != null) m.onDshAutoConnected(fh);
            } finally {
                running = false;
            }
        }, "dsh-auto-connect").start();
    }

    private static String scanLocal() {
        for (int port = 3921; port <= 3930; port++) {
            String hit = probe("http://127.0.0.1:" + port);
            if (hit != null) return hit;
        }
        return null;
    }

    private static String scanLan() {
        String prefix = lanPrefix();
        if (prefix == null) return null;
        ExecutorService pool = Executors.newFixedThreadPool(24);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 1; i <= 254; i++) {
                final String host = prefix + i;
                for (final int port : new int[]{3921, 3922}) {
                    futures.add(pool.submit(() -> {
                        if (!portOpen(host, port)) return null;
                        return probe("http://" + host + ":" + port);
                    }));
                }
            }
            long deadline = System.currentTimeMillis() + 7000;
            for (Future<String> f : futures) {
                long remain = deadline - System.currentTimeMillis();
                if (remain <= 0) break;
                try {
                    String hit = f.get(remain, java.util.concurrent.TimeUnit.MILLISECONDS);
                    if (hit != null) return hit;
                } catch (Throwable ignored) {}
            }
        } finally {
            pool.shutdownNow();
        }
        return null;
    }

    private static boolean portOpen(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new java.net.InetSocketAddress(host, port), 130);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String probe(String base) {
        if (base == null) return null;
        String b = base.trim();
        if (b.isEmpty()) return null;
        if (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        if (b.endsWith("/pet/chat")) b = b.substring(0, b.length() - "/pet/chat".length());
        if (b.endsWith("/pet-state")) b = b.substring(0, b.length() - "/pet-state".length());
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(b + "/health").openConnection();
            c.setConnectTimeout(700);
            c.setReadTimeout(700);
            c.setRequestMethod("GET");
            return c.getResponseCode() == 200 ? b : null;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String lanPrefix() {
        try {
            Enumeration<NetworkInterface> nets = NetworkInterface.getNetworkInterfaces();
            for (NetworkInterface n : Collections.list(nets)) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        String ip = a.getHostAddress();
                        int dot = ip.lastIndexOf('.');
                        if (dot > 0) return ip.substring(0, dot + 1);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }
}

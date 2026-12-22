package de.pyro.payloadsender;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Looks for hosts with an open TCP port in the local subnet. No Android classes. */
final class Scanner {
    private static final int THREADS = 64, TIMEOUT_MS = 800;

    interface Sockets { Socket create() throws IOException; }

    private Scanner() { }

    /** All other hosts of the subnet. Networks larger than /24 are limited to the own /24. */
    static List<InetAddress> neighbours(Inet4Address own, int prefix) throws IOException {
        byte[] b = own.getAddress();
        int ip = (b[0] & 255) << 24 | (b[1] & 255) << 16 | (b[2] & 255) << 8 | (b[3] & 255);
        int count = 1 << (32 - Math.min(32, Math.max(24, prefix)));
        int base = ip & -count;
        List<InetAddress> out = new ArrayList<>();
        for (int i = 1; i < count - 1; i++) {
            int a = base + i;
            if (a != ip) out.add(InetAddress.getByAddress(new byte[] {
                    (byte) (a >> 24), (byte) (a >> 16), (byte) (a >> 8), (byte) a}));
        }
        return out;
    }

    static List<String> find(List<InetAddress> hosts, int port, Sockets sockets) {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        List<Future<Boolean>> results = new ArrayList<>();
        for (InetAddress host : hosts) {
            results.add(pool.submit(() -> {
                try (Socket s = sockets.create()) {
                    s.connect(new InetSocketAddress(host, port), TIMEOUT_MS);
                    return true;
                } catch (IOException e) {
                    return false;
                }
            }));
        }
        pool.shutdown();
        List<String> found = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            try {
                if (results.get(i).get()) found.add(hosts.get(i).getHostAddress());
            } catch (Exception ignored) { }
        }
        return found;
    }
}

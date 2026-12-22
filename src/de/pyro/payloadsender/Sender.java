package de.pyro.payloadsender;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/** Raw TCP transfer, like "nc ip port < file". No Android classes, so it runs on a plain JVM too. */
final class Sender {
    static final int CONNECT_TIMEOUT_MS = 5000;
    static final int OUTPUT_IDLE_MS = 5000;

    interface Listener {
        void onProgress(long sent);
        void onSent(long total);
        void onOutput(String text);
    }

    private Sender() { }

    static void send(Socket s, InetSocketAddress target, InputStream in, Listener l) throws IOException {
        try {
            s.connect(target, CONNECT_TIMEOUT_MS);
            OutputStream out = s.getOutputStream();
            byte[] buf = new byte[32768];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
                l.onProgress(total);
            }
            out.flush();
            // Loaders read until end of stream.
            s.shutdownOutput();
            l.onSent(total);
            // The loader may send the payload's output back. Closing with unread data would
            // reset the connection, so drain it first.
            s.setSoTimeout(OUTPUT_IDLE_MS);
            try {
                InputStream reply = s.getInputStream();
                while ((n = reply.read(buf)) > 0) l.onOutput(new String(buf, 0, n, "UTF-8"));
            } catch (IOException ignored) {
                // Idle timeout or reset: the payload itself is already out.
            }
        } finally {
            s.close();
        }
    }

    /** Returns the normalised IPv4 address or null. Accepts ',' because some number pads lack '.'. */
    static String parseIp(String text) {
        String[] p = text.trim().replace(',', '.').split("\\.", -1);
        if (p.length != 4) return null;
        StringBuilder b = new StringBuilder();
        for (String part : p) {
            if (!part.matches("[0-9]{1,3}")) return null;
            int v = Integer.parseInt(part);
            if (v > 255) return null;
            if (b.length() > 0) b.append('.');
            b.append(v);
        }
        return b.toString();
    }

    static int parsePort(String text) {
        try {
            int v = Integer.parseInt(text.trim());
            return v >= 1 && v <= 65535 ? v : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}

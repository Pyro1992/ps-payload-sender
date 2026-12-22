package de.pyro.payloadsender;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Looks up the latest GitHub release and installs its APK. Android checks the signature. */
final class Updater {
    static final String REPO = "Pyro1992/ps-payload-sender";

    static final class Release {
        String version, notes, url;
        long size;
    }

    interface Progress { void on(long done, long total); }

    private Updater() { }

    static Release latest() throws IOException {
        HttpURLConnection c = open("https://api.github.com/repos/" + REPO + "/releases/latest");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            JSONObject o = new JSONObject(b.toString("UTF-8"));
            Release r = new Release();
            r.version = o.getString("tag_name").replaceFirst("^[vV]", "");
            r.notes = o.isNull("body") ? "" : o.getString("body").replace("**", "").replace("`", "").trim();
            JSONArray assets = o.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                String url = a.getString("browser_download_url");
                if (a.getString("name").endsWith(".apk") && url.startsWith("https://github.com/" + REPO + "/")) {
                    r.url = url;
                    r.size = a.getLong("size");
                    return r;
                }
            }
            throw new IOException("release without APK");
        } catch (JSONException e) {
            throw new IOException(e);
        } finally {
            c.disconnect();
        }
    }

    static void install(Context ctx, Release r, Progress p) throws IOException {
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(ctx.getPackageName());
        int id = pi.createSession(sp);
        boolean committed = false;
        HttpURLConnection c = null;
        try (PackageInstaller.Session s = pi.openSession(id)) {
            c = open(r.url);
            try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("update.apk", 0, r.size)) {
                byte[] buf = new byte[32768];
                long done = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    p.on(done, r.size);
                }
                if (done != r.size) throw new IOException("incomplete download");
                s.fsync(out);
            }
            // The installer adds its result as extras, so the intent has to be mutable.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            s.commit(PendingIntent.getBroadcast(ctx, id, new Intent(ctx, InstallReceiver.class), flags).getIntentSender());
            committed = true;
        } finally {
            if (c != null) c.disconnect();
            if (!committed) {
                try { pi.abandonSession(id); } catch (RuntimeException ignored) { }
            }
        }
    }

    static String currentVersion(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        // The default would reveal the phone model.
        c.setRequestProperty("User-Agent", "ps-payload-sender");
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw new IOException("HTTP " + code);
        }
        return c;
    }
}

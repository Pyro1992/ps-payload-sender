package de.pyro.payloadsender;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.RouteInfo;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.text.method.DigitsKeyListener;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int PICK = 1, PICK_FOLDER = 2;
    private static final int SLOTS = 3, NO_SLOT = -1, MAX_DEPTH = 4;
    private static final int BLUE = 0xFF3D73C4, GREEN = 0xFF66BB6A, RED = 0xFFEF5350, GREY = 0xFFBDBDBD, DARK = 0xFF424242;
    private static final int MAX_LOG = 20000;

    private SharedPreferences prefs;
    private EditText ip, port;
    private Button choose, send;
    private TextView status, log;
    private final Button[] slots = new Button[SLOTS];
    private Uri file;
    /** Slot the running file selection is for, or NO_SLOT for a one-off choice. */
    private int pickFor = NO_SLOT;
    /** Only the newest transfer may write to the screen; older ones can still be draining. */
    private int transfer;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getPreferences(MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(20));

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(22);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, 0, 0, dp(16));
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button gear = button(DARK);
        gear.setText("\u2699\uFE0E");
        gear.setContentDescription(getString(R.string.settings));
        gear.setTextSize(22);
        head.addView(gear, new LinearLayout.LayoutParams(dp(60), dp(56)));
        root.addView(head);

        LinearLayout row = new LinearLayout(this);
        ip = field(R.string.ip, "0123456789.,", prefs.getString("ip", ""));
        port = field(R.string.port, "0123456789", prefs.getString("port", "9021"));
        row.addView(ip, new LinearLayout.LayoutParams(0, dp(56), 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(96), dp(56));
        lp.leftMargin = dp(12);
        row.addView(port, lp);
        root.addView(row);

        choose = button(DARK);
        send = button(BLUE);
        send.setText(R.string.send);
        root.addView(choose, buttonParams());

        LinearLayout slotRow = new LinearLayout(this);
        for (int i = 0; i < SLOTS; i++) {
            final int slot = i;
            Button bt = button(DARK);
            bt.setTextSize(13);
            bt.setMaxLines(3);
            bt.setEllipsize(TextUtils.TruncateAt.END);
            bt.setPadding(dp(6), dp(4), dp(6), dp(4));
            bt.setOnClickListener(v -> useSlot(slot));
            bt.setOnLongClickListener(v -> { editSlot(slot); return true; });
            slots[i] = bt;
            slotRow.addView(bt, new LinearLayout.LayoutParams(0, dp(84), 1f));
        }
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(10);
        root.addView(slotRow, sp);
        TextView hint = new TextView(this);
        hint.setText(R.string.slot_hint);
        hint.setTextSize(12);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint);

        root.addView(send, buttonParams());

        status = new TextView(this);
        status.setTextSize(18);
        status.setGravity(Gravity.CENTER);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        status.setPadding(0, dp(20), 0, dp(12));
        root.addView(status);

        log = new TextView(this);
        log.setTextSize(13);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        root.addView(log);

        // Everything scrolls (landscape, open keyboard); only the footer stays put.
        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView footer = new TextView(this);
        footer.setText("by Pyro1992");
        footer.setTextSize(13);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(8), 0, dp(12));
        page.addView(footer);
        setContentView(page);

        if (b != null) pickFor = b.getInt("pickFor", NO_SLOT);

        String saved = prefs.getString("file", null);
        if (saved != null) file = Uri.parse(saved);
        showFile(prefs.getString("name", null));

        gear.setOnClickListener(v -> settings());
        choose.setOnClickListener(v -> choose(NO_SLOT));
        send.setOnClickListener(v -> send());
    }

    private EditText field(int hint, String digits, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setKeyListener(DigitsKeyListener.getInstance(digits));
        e.setSingleLine(true);
        e.setTextSize(20);
        e.setText(value);
        return e;
    }

    private Button button(int color) {
        Button bt = new Button(this);
        bt.setAllCaps(false);
        bt.setTextSize(18);
        bt.setTextColor(0xFFFFFFFF);
        bt.setBackgroundTintList(new ColorStateList(
                new int[][] {{-android.R.attr.state_enabled}, {}}, new int[] {0xFF303030, color}));
        return bt;
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
        lp.topMargin = dp(10);
        return lp;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void status(int color, String text) {
        status.setTextColor(color);
        status.setText(text);
    }

    private void showFile(String name) {
        if (file == null || name == null) choose.setText(R.string.choose);
        else choose.setText(name);
        for (int i = 0; i < SLOTS; i++) {
            String uri = prefs.getString("slot" + i, null);
            boolean active = uri != null && file != null && uri.equals(file.toString());
            slots[i].setText(uri == null ? getString(R.string.slot_empty, i + 1) : prefs.getString("slotName" + i, ""));
            slots[i].setBackgroundTintList(ColorStateList.valueOf(active ? BLUE : DARK));
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("pickFor", pickFor);
    }

    private void useSlot(int slot) {
        String uri = prefs.getString("slot" + slot, null);
        if (uri == null) choose(slot);
        else select(Uri.parse(uri), prefs.getString("slotName" + slot, ""), NO_SLOT, true);
    }

    private void editSlot(int slot) {
        if (prefs.getString("slot" + slot, null) == null) { choose(slot); return; }
        String[] items = {getString(R.string.slot_replace), getString(R.string.slot_clear)};
        new AlertDialog.Builder(this)
                .setTitle(prefs.getString("slotName" + slot, ""))
                .setItems(items, (d, which) -> {
                    if (which == 0) { choose(slot); return; }
                    prefs.edit().remove("slot" + slot).remove("slotName" + slot).apply();
                    showFile(file == null ? null : choose.getText().toString());
                })
                .show();
    }

    /** Makes a file the current payload and, if a slot is given, stores it there. */
    private void select(Uri uri, String name, int slot, boolean persistent) {
        file = uri;
        SharedPreferences.Editor e = prefs.edit();
        if (persistent) {
            e.putString("file", uri.toString()).putString("name", name);
            if (slot != NO_SLOT) e.putString("slot" + slot, uri.toString()).putString("slotName" + slot, name);
        } else {
            // Usable now, but not after a restart, so do not remember it.
            e.remove("file").remove("name");
        }
        e.apply();
        showFile(name);
        if (!persistent && slot != NO_SLOT) status(RED, getString(R.string.slot_not_saved));
        else if (send.isEnabled()) status.setText("");
    }

    private void settings() {
        String folder = prefs.getString("folder", null);
        AlertDialog.Builder d = new AlertDialog.Builder(this)
                .setTitle(R.string.folder)
                .setMessage(getString(R.string.folder_info,
                        folder == null ? getString(R.string.folder_none) : folderName(Uri.parse(folder))))
                .setPositiveButton(R.string.folder_choose, (x, w) -> start(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_FOLDER))
                .setNegativeButton(R.string.close, null);
        // The access right is kept on purpose: slots may still point into the old folder.
        if (folder != null) d.setNeutralButton(R.string.folder_remove, (x, w) -> prefs.edit().remove("folder").apply());
        d.show();
    }

    private static String folderName(Uri tree) {
        String id = DocumentsContract.getTreeDocumentId(tree);
        String path = id.substring(id.indexOf(':') + 1);
        return path.isEmpty() ? id : path;
    }

    private static final class Entry {
        final String name, path;
        final Uri uri;
        Entry(String name, String path, Uri uri) { this.name = name; this.path = path; this.uri = uri; }
    }

    /** Shows the payload folder as a list, or the system file picker if no folder is set. */
    private void choose(int slot) {
        String folder = prefs.getString("folder", null);
        if (folder == null) { pick(slot); return; }
        final Uri tree = Uri.parse(folder);
        final AlertDialog wait = new AlertDialog.Builder(this).setMessage(R.string.loading).show();
        new Thread(() -> {
            final List<Entry> found = new ArrayList<>();
            boolean ok = true;
            try {
                scan(tree, DocumentsContract.getTreeDocumentId(tree), "", 0, found);
                Collections.sort(found, (a, c) -> a.path.compareToIgnoreCase(c.path));
            } catch (RuntimeException e) {
                ok = false;
            }
            final boolean readable = ok;
            runOnUiThread(() -> {
                // Dismissed with "back" means cancelled.
                if (isFinishing() || isDestroyed() || !wait.isShowing()) return;
                wait.dismiss();
                showList(slot, found, readable);
            });
        }).start();
    }

    private void showList(int slot, List<Entry> found, boolean readable) {
        AlertDialog.Builder d = new AlertDialog.Builder(this)
                .setTitle(R.string.pick_title)
                .setPositiveButton(R.string.other_file, (x, w) -> pick(slot))
                .setNegativeButton(R.string.close, null);
        if (found.isEmpty() || !readable) {
            d.setMessage(readable ? R.string.folder_empty : R.string.folder_error);
        } else {
            String[] names = new String[found.size()];
            for (int i = 0; i < names.length; i++) names[i] = found.get(i).path;
            d.setItems(names, (x, w) -> select(found.get(w).uri, found.get(w).name, slot, true));
        }
        d.show();
    }

    private void scan(Uri tree, String dir, String prefix, int depth, List<Entry> found) {
        String[] cols = {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE};
        try (Cursor c = getContentResolver().query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir), cols, null, null, null)) {
            if (c == null) throw new IllegalStateException("no cursor");
            while (c.moveToNext()) {
                String id = c.getString(0), name = c.getString(1);
                if (id == null || name == null) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                    if (depth < MAX_DEPTH) scan(tree, id, prefix + name + "/", depth + 1, found);
                    continue;
                }
                String low = name.toLowerCase(Locale.ROOT);
                if (low.endsWith(".elf") || low.endsWith(".bin")) {
                    found.add(new Entry(name, prefix + name, DocumentsContract.buildDocumentUriUsingTree(tree, id)));
                }
            }
        }
    }

    private void pick(int slot) {
        pickFor = slot;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        start(i, PICK);
    }

    private void start(Intent i, int request) {
        try {
            startActivityForResult(i, request);
        } catch (ActivityNotFoundException e) {
            status(RED, getString(R.string.no_picker));
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        boolean persistent = true;
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException e) {
            persistent = false;
        }
        if (request == PICK_FOLDER) {
            if (persistent) prefs.edit().putString("folder", uri.toString()).apply();
            else status(RED, getString(R.string.folder_error));
        } else if (request == PICK) {
            select(uri, displayName(uri), pickFor, persistent);
        }
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (RuntimeException ignored) { }
        String last = uri.getLastPathSegment();
        return last != null ? last : uri.toString();
    }

    private void send() {
        final String host = Sender.parseIp(ip.getText().toString());
        final int p = Sender.parsePort(port.getText().toString());
        if (host == null) { status(RED, getString(R.string.need_ip)); return; }
        if (p < 0) { status(RED, getString(R.string.need_port)); return; }
        if (file == null) { status(RED, getString(R.string.need_file)); return; }
        prefs.edit().putString("ip", host).putString("port", String.valueOf(p)).apply();
        ip.setText(host);

        final int id = ++transfer;
        final Uri uri = file;
        send.setEnabled(false);
        log.setText("");
        status(GREY, getString(R.string.connecting));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> transfer(id, uri, host, p)).start();
    }

    private void transfer(final int id, Uri uri, String host, int p) {
        InputStream in;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) throw new IOException();
        } catch (IOException | RuntimeException e) {
            finish(id, RED, getString(R.string.err_file));
            return;
        }
        try (InputStream src = in) {
            // Check before connecting, so an empty file never reaches the loader.
            java.io.PushbackInputStream data = new java.io.PushbackInputStream(src);
            int first = data.read();
            if (first < 0) {
                finish(id, RED, getString(R.string.err_empty));
                return;
            }
            data.unread(first);

            InetAddress addr = InetAddress.getByName(host);
            Sender.send(socketFor(addr), new InetSocketAddress(addr, p), data, new Sender.Listener() {
                private long shown;
                @Override public void onProgress(long sent) {
                    long now = System.currentTimeMillis();
                    if (now - shown < 100) return;
                    shown = now;
                    ui(id, () -> status(GREY, getString(R.string.sending, size(sent))));
                }
                @Override public void onSent(long total) {
                    finish(id, GREEN, getString(R.string.done, size(total)));
                }
                @Override public void onOutput(String text) {
                    ui(id, () -> { if (log.length() < MAX_LOG) log.append(text); });
                }
            });
        } catch (SocketTimeoutException | NoRouteToHostException e) {
            finish(id, RED, getString(R.string.err_timeout));
        } catch (ConnectException e) {
            String m = String.valueOf(e.getMessage());
            if (m.contains("ECONNREFUSED")) finish(id, RED, getString(R.string.err_refused));
            else finish(id, RED, getString(R.string.err_timeout));
        } catch (IOException | RuntimeException e) {
            finish(id, RED, getString(R.string.err_other, e.getMessage() != null ? e.getMessage() : e.toString()));
        }
    }

    /**
     * Android sends traffic over mobile data when the Wi-Fi has no internet, and the console is
     * then unreachable. Use the network that is directly attached to the target's subnet.
     */
    private Socket socketFor(InetAddress addr) {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        for (Network n : cm.getAllNetworks()) {
            LinkProperties lp = cm.getLinkProperties(n);
            if (lp == null) continue;
            for (RouteInfo r : lp.getRoutes()) {
                if (r.isDefaultRoute() || !r.matches(addr)) continue;
                Socket s = new Socket();
                try {
                    n.bindSocket(s);
                    return s;
                } catch (IOException e) {
                    try { s.close(); } catch (IOException ignored) { }
                }
            }
        }
        return new Socket();
    }

    private String size(long bytes) { return Formatter.formatFileSize(this, bytes); }

    private void ui(int id, Runnable r) {
        runOnUiThread(() -> { if (id == transfer && !isDestroyed()) r.run(); });
    }

    private void finish(int id, int color, String text) {
        ui(id, () -> {
            status(color, text);
            send.setEnabled(true);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
    }
}

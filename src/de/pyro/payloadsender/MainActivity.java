package de.pyro.payloadsender;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Environment;
import android.os.Looper;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.text.method.DigitsKeyListener;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int PICK = 1, PICK_FOLDER = 2;
    private static final int SLOTS = 6, SLOTS_PER_ROW = 3, NO_SLOT = -1, MAX_DEPTH = 4;
    private static final int GREEN = 0xFF66BB6A, RED = 0xFFEF5350, GREY = 0xFFBDBDBD;
    private static final String REPO = "github.com/" + Updater.REPO;
    private static final long UPDATE_INTERVAL_MS = 24 * 60 * 60 * 1000L;
    private static final int MAX_LOG = 20000;

    private SharedPreferences prefs;
    private EditText ip, port;
    private Ui ui;
    private View main, send;
    private boolean inSettings;
    private TextView chosen, status, log;
    private String currentName;
    private final TextView[] slots = new TextView[SLOTS];
    private Uri file;
    /** Remembered files that cannot be read right now, e.g. because the SD card is not inserted. */
    private Set<String> unreachable = new HashSet<>();
    /** Slot the running file selection is for, or NO_SLOT for a one-off choice. */
    private int pickFor = NO_SLOT;
    /** Only the newest transfer may write to the screen; older ones can still be draining. */
    private int transfer;

    private static final int[] PAUSES = {2, 5, 10, 15, 30, 60};
    private static final int DEFAULT_PAUSE = 5;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView all;
    /** Slots still to be sent one after another; null if no such run is active. */
    private List<Integer> queue;
    private int queuePos;
    private String queueHost;
    private int queuePort;
    private boolean counting;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getPreferences(MODE_PRIVATE);

        ui = new Ui(this);
        main = mainPage();
        setContentView(main);

        if (b != null) pickFor = b.getInt("pickFor", NO_SLOT);

        String saved = prefs.getString("file", null);
        if (saved != null) file = Uri.parse(saved);
        showFile(prefs.getString("name", null));
        if (b != null && b.getBoolean("settings")) settings();

        long since = System.currentTimeMillis() - prefs.getLong("updateCheck", 0);
        if (b == null && (since < 0 || since > UPDATE_INTERVAL_MS)) checkUpdate(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkFiles();
    }

    private View mainPage() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(ui.dp(8), 0, 0, ui.dp(16));
        head.addView(ui.heading(R.string.app_name, 21), new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
        View gear = ui.roundButton(R.drawable.ic_settings, R.string.settings);
        gear.setOnClickListener(v -> settings());
        head.addView(gear, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        root.addView(head);

        LinearLayout row = new LinearLayout(this);
        ip = edit("0123456789.,", prefs.getString("ip", ""));
        ip.setHint("192.168.x.x");
        port = edit("0123456789", prefs.getString("port", "9021"));
        View search = ui.icon(R.drawable.ic_search, ui.accentLight);
        search.setBackground(ui.touchable(0x333D7EFF, 0, 22));
        search.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        search.setContentDescription(getString(R.string.search));
        search.setOnClickListener(v -> search());
        LinearLayout ipBox = field(R.string.ip, ip);
        LinearLayout ipCard = new LinearLayout(this);
        ipCard.setGravity(Gravity.CENTER_VERTICAL);
        ipCard.setPadding(0, 0, ui.dp(8), 0);
        ipCard.setBackground(ipBox.getBackground());
        ipBox.setBackground(null);
        ipBox.setPadding(ui.dp(18), ui.dp(12), ui.dp(4), ui.dp(12));
        ipCard.addView(ipBox, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
        ipCard.addView(search, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        row.addView(ipCard, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(92), Ui.WRAP);
        lp.leftMargin = ui.dp(10);
        row.addView(field(R.string.port, port), lp);
        root.addView(row);

        chosen = ui.label("", 17, ui.text);
        chosen.setMaxLines(2);
        chosen.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        View card = ui.item(R.drawable.ic_file, ui.label(getString(R.string.payload), 13, ui.dim), chosen,
                v -> choose(NO_SLOT));
        card.setOnLongClickListener(v -> {
            if (file == null || busy()) return false;
            confirmDelete(file, currentName, null);
            return true;
        });
        root.addView(card, ui.below(10));

        root.addView(ui.section(R.string.favourites));
        LinearLayout slotRow = null;
        for (int i = 0; i < SLOTS; i++) {
            final int slot = i;
            if (i % SLOTS_PER_ROW == 0) {
                slotRow = new LinearLayout(this);
                slotRow.setBaselineAligned(false);
                root.addView(slotRow, ui.below(i == 0 ? 0 : 10));
            }
            TextView bt = ui.label("", 13, ui.text);
            bt.setGravity(Gravity.CENTER);
            bt.setMaxLines(4);
            bt.setEllipsize(TextUtils.TruncateAt.END);
            bt.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
            bt.setOnClickListener(v -> useSlot(slot));
            bt.setOnLongClickListener(v -> { editSlot(slot); return true; });
            slots[i] = bt;
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, ui.dp(92), 1f);
            if (i % SLOTS_PER_ROW > 0) sp.leftMargin = ui.dp(10);
            slotRow.addView(bt, sp);
        }
        TextView hint = ui.label(getString(R.string.slot_hint), 12, ui.dim);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint, ui.below(8));

        LinearLayout button = new LinearLayout(this);
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(ui.dp(60));
        button.setBackground(ui.touchable(ui.accent, 0, 30));
        button.addView(ui.icon(R.drawable.ic_send, 0xFFFFFFFF), new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        TextView caption = ui.heading(R.string.send, 18);
        caption.setPadding(ui.dp(12), 0, 0, 0);
        button.addView(caption);
        button.setOnClickListener(v -> send());
        send = button;
        root.addView(send, ui.below(18));

        all = ui.heading(R.string.send_all, 16);
        all.setGravity(Gravity.CENTER);
        all.setMinHeight(ui.dp(52));
        all.setBackground(ui.touchable(ui.card, ui.accent, 26));
        all.setOnClickListener(v -> { if (queue == null) sendAll(); else cancelQueue(); });
        root.addView(all, ui.below(10));

        status = ui.label("", 16, ui.text);
        status.setGravity(Gravity.CENTER);
        status.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        status.setVisibility(View.GONE);
        root.addView(status, ui.below(12));

        log = ui.label("", 13, ui.text);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        log.setBackground(ui.shape(ui.card, ui.line, 20));
        log.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        log.setVisibility(View.GONE);
        root.addView(log, ui.below(12));

        TextView footer = ui.label("by Pyro1992\n" + REPO, 12, ui.dim);
        footer.setOnClickListener(v -> openRepo());
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, ui.dp(8), 0, ui.dp(12));
        TextView version = ui.label("v" + Updater.currentVersion(this), 12, ui.dim);
        version.setPadding(ui.dp(16), ui.dp(8), ui.dp(20), ui.dp(12));
        FrameLayout bottom = new FrameLayout(this);
        bottom.addView(footer);
        bottom.addView(version, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.END));
        return page(root, bottom);
    }

    /** Everything scrolls (landscape, open keyboard); only the footer stays put. */
    private View page(View content, View footer) {
        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(sv, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        if (footer != null) page.addView(footer);
        return page;
    }

    private void settings() {
        inSettings = true;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(24));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        View back = ui.roundButton(R.drawable.ic_back, R.string.back);
        back.setOnClickListener(v -> closeSettings());
        head.addView(back, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        TextView title = ui.heading(R.string.settings, 24);
        title.setPadding(ui.dp(16), 0, 0, 0);
        head.addView(title);
        root.addView(head);

        String folder = prefs.getString("folder", null);
        root.addView(ui.section(R.string.payload));
        root.addView(entry(R.drawable.ic_folder, R.string.folder,
                folder == null ? getString(R.string.folder_none) : folderName(Uri.parse(folder)),
                v -> start(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_FOLDER)));
        if (folder != null) {
            // The access right is kept on purpose: slots may still point into the old folder.
            root.addView(entry(R.drawable.ic_close, R.string.folder_remove, null, v -> {
                prefs.edit().remove("folder").apply();
                settings();
            }), ui.below(10));
        }
        TextView info = ui.label(getString(R.string.folder_info), 13, ui.dim);
        info.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), 0);
        root.addView(info);

        root.addView(ui.section(R.string.sending_section));
        root.addView(entry(R.drawable.ic_timer, R.string.pause, getString(R.string.seconds, pause()), v -> choosePause()));

        root.addView(ui.section(R.string.updates));
        root.addView(entry(R.drawable.ic_download, R.string.update_check,
                "Version " + Updater.currentVersion(this), v -> checkUpdate(true)));
        root.addView(entry(R.drawable.ic_open, R.string.project_page, REPO, v -> openRepo()), ui.below(10));
        setContentView(page(root, null));
    }

    private View entry(int icon, int title, String sub, View.OnClickListener l) {
        TextView second = ui.label(sub, 14, ui.dim);
        if (sub == null) second.setVisibility(View.GONE);
        return ui.item(icon, ui.label(getString(title), 17, ui.text), second, l);
    }

    private int pause() { return prefs.getInt("pause", DEFAULT_PAUSE); }

    private void choosePause() {
        String[] names = new String[PAUSES.length];
        int selected = -1;
        for (int i = 0; i < names.length; i++) {
            names[i] = getString(R.string.seconds, PAUSES[i]);
            if (PAUSES[i] == pause()) selected = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.pause)
                .setSingleChoiceItems(names, selected, (d, which) -> {
                    prefs.edit().putInt("pause", PAUSES[which]).apply();
                    d.dismiss();
                    settings();
                })
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private void closeSettings() {
        inSettings = false;
        setContentView(main);
    }

    @Override
    public void onBackPressed() {
        if (inSettings) closeSettings();
        else super.onBackPressed();
    }

    /** The automatic check stays silent unless there is something new. */
    private void checkUpdate(boolean manual) {
        final AlertDialog wait = manual
                ? new AlertDialog.Builder(this).setMessage(R.string.update_checking).show() : null;
        new Thread(() -> {
            Updater.Release found = null;
            String error = null;
            try {
                found = Updater.latest();
                prefs.edit().putLong("updateCheck", System.currentTimeMillis()).apply();
            } catch (IOException | RuntimeException e) {
                error = String.valueOf(e.getMessage());
            }
            final Updater.Release r = found;
            final String err = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || (wait != null && !wait.isShowing())) return;
                if (wait != null) wait.dismiss();
                String current = Updater.currentVersion(this);
                if (r != null && Version.isNewer(r.version, current)) offerUpdate(r);
                else if (manual) message(r == null
                        ? getString(R.string.update_failed, err) : getString(R.string.update_none, current));
            });
        }).start();
    }

    private void message(String text) {
        new AlertDialog.Builder(this).setMessage(text).setPositiveButton(R.string.close, null).show();
    }

    private void offerUpdate(Updater.Release r) {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.update_title, r.version))
                .setMessage(r.notes)
                .setPositiveButton(R.string.update_now, (d, w) -> installUpdate(r))
                .setNegativeButton(R.string.update_later, null)
                .show();
    }

    private void installUpdate(Updater.Release r) {
        final AlertDialog d = new AlertDialog.Builder(this)
                .setMessage(getString(R.string.update_loading, size(0), size(r.size)))
                .setCancelable(false).show();
        new Thread(() -> {
            String error = null;
            try {
                Updater.install(getApplicationContext(), r, (done, total) -> runOnUiThread(() ->
                        d.setMessage(getString(R.string.update_loading, size(done), size(total)))));
            } catch (IOException | RuntimeException e) {
                error = String.valueOf(e.getMessage());
            }
            final String err = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                d.dismiss();
                if (err != null) message(getString(R.string.update_failed, err));
            });
        }).start();
    }

    private void openRepo() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://" + REPO)));
        } catch (ActivityNotFoundException ignored) {
            // No browser: the address is readable in the footer anyway.
        }
    }

    private EditText edit(String digits, String value) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setKeyListener(DigitsKeyListener.getInstance(digits));
        e.setSingleLine(true);
        e.setTextSize(19);
        e.setTextColor(ui.text);
        e.setHintTextColor(0xFF5D6877);
        e.setBackground(null);
        e.setPadding(0, ui.dp(2), 0, 0);
        e.setText(value);
        return e;
    }

    private LinearLayout field(int label, EditText e) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(18), ui.dp(12), ui.dp(12), ui.dp(12));
        box.setBackground(ui.shape(ui.card, ui.line, 26));
        TextView l = ui.label(getString(label), 13, ui.dim);
        if (e.getId() == View.NO_ID) e.setId(View.generateViewId());
        l.setLabelFor(e.getId());
        box.addView(l);
        box.addView(e, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        box.setOnClickListener(v -> {
            e.requestFocus();
            getSystemService(InputMethodManager.class).showSoftInput(e, 0);
        });
        return box;
    }

    private void status(int color, String text) {
        status.setTextColor(color);
        status.setText(text);
        status.setBackground(ui.shape(color & 0x26FFFFFF, color & 0x66FFFFFF, 22));
        status.setVisibility(View.VISIBLE);
    }

    private void showFile(String name) {
        currentName = name;
        chosen.setText(file == null || name == null ? getString(R.string.choose) : name);
        if (queue == null) all.setVisibility(filledSlots().size() > 1 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < SLOTS; i++) {
            String uri = prefs.getString("slot" + i, null);
            boolean active = uri != null && file != null && uri.equals(file.toString());
            boolean missing = uri != null && unreachable.contains(uri);
            slots[i].setText(uri == null ? "+\n" + getString(R.string.slot_empty, i + 1)
                    : shortName(prefs.getString("slotName" + i, "")) + (missing ? "\n" + getString(R.string.unreachable) : ""));
            slots[i].setTextColor(uri == null || missing ? ui.dim : ui.text);
            slots[i].setBackground(ui.touchable(active ? 0xFF234A94 : ui.card, active ? ui.accentLight : ui.line, 24));
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("pickFor", pickFor);
        out.putBoolean("settings", inSettings);
    }

    /** Drops the extension and allows line breaks after separators. */
    private static String shortName(String name) {
        return name.replaceFirst("(?i)\\.(elf|bin)$", "").replaceAll("([_-])", "$1\u200B");
    }

    private void useSlot(int slot) {
        String uri = prefs.getString("slot" + slot, null);
        if (uri == null) choose(slot);
        else {
            select(Uri.parse(uri), prefs.getString("slotName" + slot, ""), NO_SLOT, true);
            checkFiles();
        }
    }

    private void editSlot(int slot) {
        if (prefs.getString("slot" + slot, null) == null) { choose(slot); return; }
        List<String> items = new ArrayList<>();
        items.add(getString(R.string.slot_replace));
        items.add(getString(R.string.slot_clear));
        if (!busy()) items.add(getString(R.string.delete_file));
        new AlertDialog.Builder(this)
                .setTitle(prefs.getString("slotName" + slot, ""))
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    if (which == 0) { choose(slot); return; }
                    if (which == 2) {
                        confirmDelete(Uri.parse(prefs.getString("slot" + slot, "")), prefs.getString("slotName" + slot, ""), null);
                        return;
                    }
                    prefs.edit().remove("slot" + slot).remove("slotName" + slot).apply();
                    showFile(currentName);
                })
                .show();
    }

    private boolean busy() {
        return queue != null || !send.isEnabled();
    }

    /** Asks, then deletes the file itself from the storage. */
    private void confirmDelete(Uri uri, String name, Runnable deleted) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_title)
                .setMessage(getString(R.string.delete_text, name))
                .setPositiveButton(R.string.delete, (d, w) -> { if (delete(uri, name) && deleted != null) deleted.run(); })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private boolean delete(Uri uri, String name) {
        boolean ok;
        try {
            ok = DocumentsContract.deleteDocument(getContentResolver(), uri);
        } catch (SecurityException e) {
            // Folders chosen before version 1.6 were stored with read access only.
            AlertDialog.Builder d = new AlertDialog.Builder(this).setNegativeButton(R.string.close, null);
            if (DocumentsContract.isTreeUri(uri)) {
                d.setMessage(R.string.delete_denied_folder).setPositiveButton(R.string.folder_select,
                        (x, w) -> start(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_FOLDER));
            } else {
                d.setMessage(R.string.delete_denied_file);
            }
            d.show();
            return false;
        } catch (Exception e) {
            ok = false;
        }
        if (!ok) { message(getString(R.string.delete_failed, name)); return false; }

        forget(uri);
        showFile(currentName);
        status(GREEN, getString(R.string.deleted, name));
        return true;
    }

    /** Clears all slots with this file and the selection, if it is the selected one. */
    private void forget(Uri uri) {
        SharedPreferences.Editor e = prefs.edit();
        for (int i = 0; i < SLOTS; i++) {
            String s = prefs.getString("slot" + i, null);
            if (s != null && sameFile(Uri.parse(s), uri)) e.remove("slot" + i).remove("slotName" + i);
        }
        if (file != null && sameFile(file, uri)) {
            file = null;
            currentName = null;
            e.remove("file").remove("name");
        }
        e.apply();
    }

    /** Looks in the background whether the remembered files still exist and forgets deleted ones. */
    private void checkFiles() {
        final Set<String> uris = new HashSet<>();
        for (int i : filledSlots()) uris.add(prefs.getString("slot" + i, null));
        if (file != null) uris.add(file.toString());
        if (uris.isEmpty()) return;
        new Thread(() -> {
            final Set<String> gone = new HashSet<>(), unknown = new HashSet<>();
            for (String s : uris) {
                Uri uri = Uri.parse(s);
                if (canQuery(uri)) continue;
                (isGone(uri) ? gone : unknown).add(s);
            }
            runOnUiThread(() -> {
                if (isDestroyed() || busy()) return;
                Set<String> names = new HashSet<>();
                for (int i : filledSlots()) {
                    if (gone.contains(prefs.getString("slot" + i, null))) names.add(prefs.getString("slotName" + i, ""));
                }
                if (file != null && gone.contains(file.toString()) && currentName != null) names.add(currentName);
                for (String s : gone) forget(Uri.parse(s));
                unreachable = unknown;
                showFile(currentName);
                if (!names.isEmpty()) status(GREY, getString(R.string.files_gone, TextUtils.join(", ", names)));
            });
        }).start();
    }

    private boolean canQuery(Uri uri) {
        String[] cols = {DocumentsContract.Document.COLUMN_DOCUMENT_ID};
        try (Cursor c = getContentResolver().query(uri, cols, null, null, null)) {
            return c != null && c.moveToFirst();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * An unreadable file only counts as deleted if nothing else explains it: its storage is mounted
     * and the app still has access. Otherwise removing the SD card would empty the slots.
     */
    private boolean isGone(Uri uri) {
        if (!"com.android.externalstorage.documents".equals(uri.getAuthority())) return false;
        try {
            Uri granted = uri;
            if (DocumentsContract.isTreeUri(uri)) {
                String id = DocumentsContract.getTreeDocumentId(uri);
                granted = DocumentsContract.buildTreeDocumentUri(uri.getAuthority(), id);
                if (!canQuery(DocumentsContract.buildDocumentUriUsingTree(granted, id))) return false;
            }
            boolean access = false;
            for (UriPermission p : getContentResolver().getPersistedUriPermissions()) {
                access |= p.isReadPermission() && p.getUri().equals(granted);
            }
            return access && isMounted(DocumentsContract.getDocumentId(uri).split(":")[0]);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean isMounted(String volume) {
        for (StorageVolume v : getSystemService(StorageManager.class).getStorageVolumes()) {
            boolean same = v.isPrimary() ? volume.equals("primary") : volume.equalsIgnoreCase(v.getUuid());
            if (same) return Environment.MEDIA_MOUNTED.equals(v.getState());
        }
        return false;
    }

    /** The same file has different addresses when chosen through the folder and through the file picker. */
    private static boolean sameFile(Uri a, Uri b) {
        if (a.equals(b)) return true;
        try {
            return a.getAuthority().equals(b.getAuthority())
                    && DocumentsContract.getDocumentId(a).equals(DocumentsContract.getDocumentId(b));
        } catch (RuntimeException e) {
            return false;
        }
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
        else if (send.isEnabled()) status.setVisibility(View.GONE);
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
        AlertDialog list = d.show();
        if (found.isEmpty() || !readable || busy()) return;
        list.setTitle(R.string.pick_title_delete);
        list.getListView().setOnItemLongClickListener((parent, view, pos, id) -> {
            Entry e = found.get(pos);
            confirmDelete(e.uri, e.path, () -> { list.dismiss(); choose(slot); });
            return true;
        });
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
            message(getString(R.string.no_picker));
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        boolean persistent = true;
        int read = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        try {
            // Write access is only needed to delete files; not every storage offers it.
            getContentResolver().takePersistableUriPermission(uri, read | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException e) {
            try {
                getContentResolver().takePersistableUriPermission(uri, read);
            } catch (SecurityException e2) {
                persistent = false;
            }
        }
        if (request == PICK_FOLDER) {
            if (persistent) prefs.edit().putString("folder", uri.toString()).apply();
            else message(getString(R.string.folder_error));
            if (inSettings) settings();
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
        if (!checkTarget(host, p)) return;
        if (file == null) { status(RED, getString(R.string.need_file)); return; }
        log.setText("");
        log.setVisibility(View.GONE);
        startTransfer(file, host, p, "");
    }

    /** Reports invalid input, otherwise remembers the target. */
    private boolean checkTarget(String host, int p) {
        if (host == null) { status(RED, getString(R.string.need_ip)); return false; }
        if (p < 0) { status(RED, getString(R.string.need_port)); return false; }
        prefs.edit().putString("ip", host).putString("port", String.valueOf(p)).apply();
        ip.setText(host);
        return true;
    }

    private List<Integer> filledSlots() {
        List<Integer> filled = new ArrayList<>();
        for (int i = 0; i < SLOTS; i++) if (prefs.getString("slot" + i, null) != null) filled.add(i);
        return filled;
    }

    private void sendAll() {
        String host = Sender.parseIp(ip.getText().toString());
        int p = Sender.parsePort(port.getText().toString());
        if (!checkTarget(host, p)) return;
        List<Integer> filled = filledSlots();
        if (filled.isEmpty()) return;
        queue = filled;
        queuePos = 0;
        queueHost = host;
        queuePort = p;
        log.setText("");
        log.setVisibility(View.GONE);
        all.setText(R.string.cancel);
        sendQueued();
    }

    private void sendQueued() {
        int slot = queue.get(queuePos);
        String uri = prefs.getString("slot" + slot, null);
        if (uri == null) { // Cleared in the meantime.
            queueNext(getString(R.string.all_done, queue.size()));
            return;
        }
        startTransfer(Uri.parse(uri), queueHost, queuePort,
                (queuePos + 1) + "/" + queue.size() + " \u00B7 " + prefs.getString("slotName" + slot, "") + "\n");
    }

    private void queueNext(String doneText) {
        if (++queuePos < queue.size()) countdown(pause());
        else {
            status(GREEN, doneText);
            idle();
        }
    }

    private void countdown(int seconds) {
        counting = seconds > 0;
        if (!counting) { sendQueued(); return; }
        status(GREY, queuePos + "/" + queue.size() + " \u2713\n" + getString(R.string.next_in, seconds));
        handler.postDelayed(() -> countdown(seconds - 1), 1000);
    }

    /** A running transfer is completed, because half a payload could crash the loader. */
    private void cancelQueue() {
        boolean waiting = counting;
        counting = false;
        handler.removeCallbacksAndMessages(null);
        queue = null;
        all.setEnabled(false);
        all.setAlpha(0.45f);
        if (waiting) {
            status(GREY, getString(R.string.cancelled));
            idle();
        }
    }

    private void idle() {
        queue = null;
        send.setEnabled(true);
        send.setAlpha(1f);
        all.setText(R.string.send_all);
        all.setEnabled(true);
        all.setAlpha(1f);
        all.setVisibility(filledSlots().size() > 1 ? View.VISIBLE : View.GONE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** Fills in the address of the device that has the loader port open. */
    private void search() {
        if (!send.isEnabled()) return;
        final int p = Sender.parsePort(port.getText().toString());
        if (p < 0) { status(RED, getString(R.string.need_port)); return; }
        final ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        final AlertDialog wait = new AlertDialog.Builder(this)
                .setMessage(getString(R.string.search_running, p)).show();
        new Thread(() -> {
            boolean lan = false;
            final List<String> found = new ArrayList<>();
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities c = cm.getNetworkCapabilities(n);
                LinkProperties lp = cm.getLinkProperties(n);
                if (c == null || lp == null || c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                        || !(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
                for (LinkAddress a : lp.getLinkAddresses()) {
                    if (!(a.getAddress() instanceof Inet4Address)) continue;
                    lan = true;
                    try {
                        for (String host : Scanner.find(
                                Scanner.neighbours((Inet4Address) a.getAddress(), a.getPrefixLength()), p, () -> {
                                    Socket s = new Socket();
                                    n.bindSocket(s);
                                    return s;
                                })) if (!found.contains(host)) found.add(host);
                    } catch (IOException ignored) { }
                }
            }
            final boolean connected = lan;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !wait.isShowing()) return;
                wait.dismiss();
                showFound(found, connected, p);
            });
        }).start();
    }

    private void showFound(List<String> found, boolean connected, int p) {
        if (!connected) status(RED, getString(R.string.search_no_wifi));
        else if (found.isEmpty()) status(RED, getString(R.string.search_none, p));
        else if (found.size() == 1) useHost(found.get(0));
        else new AlertDialog.Builder(this)
                    .setTitle(R.string.search_pick)
                    .setItems(found.toArray(new String[0]), (d, which) -> useHost(found.get(which)))
                    .setNegativeButton(R.string.close, null)
                    .show();
    }

    private void useHost(String host) {
        ip.setText(host);
        prefs.edit().putString("ip", host).apply();
        status(GREEN, getString(R.string.search_found, host));
    }

    private void startTransfer(Uri uri, String host, int p, String prefix) {
        final int id = ++transfer;
        send.setEnabled(false);
        send.setAlpha(0.45f);
        if (queue == null) {
            all.setEnabled(false);
            all.setAlpha(0.45f);
        }
        status(GREY, prefix + getString(R.string.connecting));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> transfer(id, uri, host, p, prefix)).start();
    }

    private void transfer(final int id, Uri uri, String host, int p, String prefix) {
        InputStream in;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) throw new IOException();
        } catch (IOException | RuntimeException e) {
            finish(id, RED, getString(R.string.err_file));
            runOnUiThread(this::checkFiles);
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
                    onUi(id, () -> status(GREY, prefix + getString(R.string.sending, size(sent))));
                }
                @Override public void onSent(long total) {
                    finish(id, GREEN, getString(R.string.done, size(total)));
                }
                @Override public void onOutput(String text) {
                    onUi(id, () -> { 
                        if (log.length() < MAX_LOG) log.append(text);
                        log.setVisibility(View.VISIBLE);
                    });
                }
            });
        } catch (SocketTimeoutException | NoRouteToHostException e) {
            finish(id, RED, getString(R.string.err_timeout));
        } catch (ConnectException e) {
            String m = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
            if (m.contains("refused")) finish(id, RED, getString(R.string.err_refused));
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

    private void onUi(int id, Runnable r) {
        runOnUiThread(() -> { if (id == transfer && !isDestroyed()) r.run(); });
    }

    private void finish(int id, int color, String text) {
        onUi(id, () -> {
            if (queue != null && color == GREEN) {
                queueNext(getString(R.string.all_done, queue.size()));
                return;
            }
            // In a run, say which payload failed; the rest is not sent.
            status(color, queue == null ? text
                    : (queuePos + 1) + "/" + queue.size() + " \u00B7 "
                    + prefs.getString("slotName" + queue.get(queuePos), "") + "\n" + text);
            idle();
        });
    }
}

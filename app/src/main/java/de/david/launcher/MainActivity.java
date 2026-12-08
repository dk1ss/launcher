package de.david.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Android TV launcher in the style of Apple TV:
 * a large grid of your apps, with the blurred banner of the selected app as the background.
 * No ads, no recommendations.
 *
 * Remote control:
 *  - OK            -> launch app
 *  - OK (long)     -> menu (move / hide / app info)
 *  - Menu key      -> same menu
 *  - "Settings" tile (last) -> system settings / hidden apps
 */
public class MainActivity extends Activity {

    private static final String PREFS = "launcher";
    private static final String KEY_ORDER = "order";
    private static final String KEY_HIDDEN = "hidden";
    private static final String KEY_DEFAULTS = "defaults_v2";
    private static final String KEY_DEFAULTS_HDMI = "defaults_v4_hdmi";
    private static final String KEY_DEFAULTS_PORTS = "defaults_v5_ports";
    private static final String HDMI_PREFIX = "hdmi:";
    private static final String SETTINGS_ID = "__settings__";
    private static final int COLUMNS = 5;

    /** Sony bloatware that is hidden by default (can be shown again from the settings tile). */
    private static final List<String> DEFAULT_HIDDEN = Arrays.asList(
            "com.sony.dtv.smarthelp", "com.sony.dtv.imanual", "com.vewd.core.integration.dia",
            "com.sony.dtv.browser.ceb", "com.sony.dtv.tvxlauncher.titlelist",
            "com.sony.dtv.tvxlauncher.programguide", "com.sony.dtv.timers", "com.sonyericsson.dlna",
            "com.sony.dtv.osat.music", "com.sony.dtv.osat.video", "com.sony.dtv.osat.photo",
            "com.sony.dtv.networkapp.wifidirect", "com.sony.dtv.smarthomesettings",
            "com.sony.dtv.sonyselect", "com.sony.dtv.discovery", "com.sony.dtv.customersupport",
            "com.google.android.music", "com.google.android.videos", "com.google.android.play.games"
    );

    /** Order on first launch. Everything else follows alphabetically. */
    private static final List<String> DEFAULT_ORDER = Arrays.asList(
            "com.netflix.ninja", "com.google.android.youtube.tv", "com.amazon.amazonvideo.livingroom",
            "com.disney.disneyplus", "com.apple.atve.androidtv.appletv", "com.dazn",
            "com.sony.dtv.tvx", "com.google.android.youtube.tvmusic", "com.android.vending"
    );

    private android.widget.GridLayout grid;
    private GridScrollView scroller;
    private View shelf;
    private SharedPreferences prefs;

    // Background: two image layers for smooth cross-fading
    private ImageView bgA, bgB;
    private boolean bgAOnTop = false;
    private String backdropId;
    private final Map<String, Bitmap> backdropCache = new HashMap<>();

    private final List<Tile> tiles = new ArrayList<>();
    private final List<Tile> hiddenTiles = new ArrayList<>();
    private String shownSignature = "";
    private int focusIndex = 0;

    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { loadApps(false); }
    };

    static class Tile {
        final String id;
        final String label;
        final Drawable banner;
        final Drawable icon;
        final Intent intent;
        String sub;       // e.g. "HDMI 1" when a device reports its name
        boolean isInput;  // HDMI input instead of an app

        Tile(String id, String label, Drawable banner, Drawable icon, Intent intent) {
            this.id = id; this.label = label; this.banner = banner; this.icon = icon; this.intent = intent;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setFormat(android.graphics.PixelFormat.RGBA_8888); // full color depth, less banding
        setContentView(R.layout.activity_main);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        applyDefaultsOnce();
        applyHdmiDefaultsOnce();

        grid = findViewById(R.id.grid);
        scroller = findViewById(R.id.scroller);
        shelf = findViewById(R.id.shelf);
        bgA = findViewById(R.id.bg_a);
        bgB = findViewById(R.id.bg_b);
        // Very subtle noise: prevents visible color banding in the background
        findViewById(R.id.grain).setBackground(makeGrain());

        // Upper area ("top shelf") takes up just under half of the screen
        int screenH = getResources().getDisplayMetrics().heightPixels;
        shelf.getLayoutParams().height = Math.round(screenH * 0.44f);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(packageReceiver, f);

        loadApps(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadApps(false);
        focusTile(focusIndex);
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(packageReceiver);
        super.onDestroy();
    }

    /** Home or Apps button while the launcher is already open: jump back to the first tile. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (panelOpen) closePanel();
        focusIndex = 0;
        focusTile(0);
        if (scroller != null) scroller.smoothScrollTo(0, 0);
    }

    @Override
    public void onBackPressed() {
        if (panelOpen) closePanel();
        else focusTile(0);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_ALL_APPS) {
            onNewIntent(new Intent(Intent.ACTION_ALL_APPS));
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (panelOpen) { closePanel(); return true; }
            View f = getCurrentFocus();
            if (f != null && f.getTag() instanceof Integer) showMenu((Integer) f.getTag());
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ------------------------------------------------------------------ Defaults

    private void applyDefaultsOnce() {
        if (prefs.getBoolean(KEY_DEFAULTS, false)) return;
        Set<String> hidden = getHidden();
        hidden.addAll(DEFAULT_HIDDEN);
        prefs.edit()
                .putStringSet(KEY_HIDDEN, hidden)
                .putString(KEY_ORDER, String.join(",", DEFAULT_ORDER))
                .putBoolean(KEY_DEFAULTS, true)
                .apply();
    }

    /** Version 4: hide "TV", because live TV now runs through the HDMI tile. */
    private void applyHdmiDefaultsOnce() {
        if (prefs.getBoolean(KEY_DEFAULTS_HDMI, false)) return;
        Set<String> hidden = getHidden();
        hidden.add("com.sony.dtv.tvx");
        prefs.edit().putStringSet(KEY_HIDDEN, hidden).putBoolean(KEY_DEFAULTS_HDMI, true).apply();
    }

    // ------------------------------------------------------------------ Loading apps

    private void loadApps(boolean force) {
        PackageManager pm = getPackageManager();
        Map<String, Tile> found = new LinkedHashMap<>();
        addFromCategory(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, found);
        addFromCategory(pm, Intent.CATEGORY_LAUNCHER, found);
        found.remove(getPackageName());
        addHdmiInputs(found);

        Set<String> hidden = getHidden();

        // Remember hidden apps (only real apps with a launcher entry)
        hiddenTiles.clear();
        for (Tile t : found.values()) if (hidden.contains(t.id)) hiddenTiles.add(t);
        Collections.sort(hiddenTiles, (a, b) -> a.label.compareToIgnoreCase(b.label));

        List<Tile> result = new ArrayList<>();
        for (String pkg : getOrder()) {
            Tile t = found.remove(pkg);
            if (t != null && !hidden.contains(pkg)) result.add(t);
        }
        List<Tile> rest = new ArrayList<>();
        for (Tile t : found.values()) if (!hidden.contains(t.id)) rest.add(t);
        Collections.sort(rest, (a, b) -> a.label.compareToIgnoreCase(b.label));
        // Put new HDMI inputs before the Play Store, append everything else at the end
        int storePos = -1;
        for (int i = 0; i < result.size(); i++) {
            if ("com.android.vending".equals(result.get(i).id)) storePos = i;
        }
        for (Tile t : rest) {
            if (t.isInput && storePos >= 0) result.add(storePos++, t);
            else result.add(t);
        }

        StringBuilder sig = new StringBuilder();
        for (Tile t : result) sig.append(t.id).append(',');
        if (!force && sig.toString().equals(shownSignature)) return;

        tiles.clear();
        tiles.addAll(result);
        shownSignature = sig.toString();
        saveOrder();
        buildGrid();
    }

    private void addFromCategory(PackageManager pm, String category, Map<String, Tile> out) {
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(category);
        for (ResolveInfo ri : pm.queryIntentActivities(query, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (out.containsKey(pkg)) continue;

            Intent launch = new Intent(Intent.ACTION_MAIN)
                    .addCategory(category)
                    .setClassName(pkg, ri.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);

            // Load banner and icon in high resolution so they stay sharp when scaled up
            int bannerRes = ri.activityInfo.banner != 0 ? ri.activityInfo.banner
                    : ri.activityInfo.applicationInfo.banner;
            Drawable banner = loadSharp(pm, ri, bannerRes);
            if (banner == null) {
                try { banner = ri.activityInfo.loadBanner(pm); } catch (Exception ignored) { }
            }
            if (banner == null) {
                try { banner = pm.getApplicationBanner(pkg); } catch (Exception ignored) { }
            }
            Drawable icon = loadSharp(pm, ri, ri.getIconResource());
            if (icon == null) icon = ri.loadIcon(pm);
            out.put(pkg, new Tile(pkg, String.valueOf(ri.loadLabel(pm)), banner, icon, launch));
        }
    }

    /** Load an app's graphic in the highest resolution it ships (instead of the default size). */
    private Drawable loadSharp(PackageManager pm, ResolveInfo ri, int resId) {
        if (resId == 0) return null;
        try {
            android.content.res.Resources r = pm.getResourcesForApplication(ri.activityInfo.applicationInfo);
            int density = Math.max(android.util.DisplayMetrics.DENSITY_XXHIGH,
                    getResources().getDisplayMetrics().densityDpi);
            return r.getDrawableForDensity(resId, density, null);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ HDMI inputs

    private void addHdmiInputs(Map<String, Tile> out) {
        List<TvInputInfo> all;
        TvInputManager tim;
        try {
            tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
            if (tim == null) return;
            all = tim.getTvInputList();
        } catch (Exception e) {
            return;
        }

        // Devices that report their name via HDMI-CEC (e.g. "PlayStation 5")
        Map<String, String> deviceNames = new HashMap<>();
        for (TvInputInfo in : all) {
            if (in.getParentId() == null) continue;
            String n = inputLabel(in);
            if (n != null) deviceNames.put(in.getParentId(), n);
        }

        List<Tile> found = new ArrayList<>();
        for (TvInputInfo in : all) {
            if (in.getType() != TvInputInfo.TYPE_HDMI || in.getParentId() != null) continue;
            try { if (in.isHidden(this)) continue; } catch (Exception ignored) { }
            try {
                if (tim.getInputState(in.getId()) == TvInputManager.INPUT_STATE_DISCONNECTED) continue;
            } catch (Exception ignored) { }

            String port = inputLabel(in);
            if (port == null) port = "HDMI";
            String device = deviceNames.get(in.getId());
            // Live TV is connected to HDMI 1 -> show it as "TV"
            if (device == null && isPortOne(port)) device = "TV";

            Intent open = new Intent(Intent.ACTION_VIEW,
                    TvContract.buildChannelUriForPassthroughInput(in.getId()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Tile t = new Tile(HDMI_PREFIX + in.getId(), device != null ? device : port,
                    null, getDrawable(R.drawable.ic_input), open);
            t.sub = device != null ? port : null;
            t.isInput = true;
            found.add(t);
        }
        Collections.sort(found, (a, b) -> String.valueOf(a.sub != null ? a.sub : a.label)
                .compareToIgnoreCase(String.valueOf(b.sub != null ? b.sub : b.label)));
        for (Tile t : found) out.put(t.id, t);

        // One-time: Sony reports every HDMI port as "connected", even without a cable.
        // So only HDMI 1 is shown; the others can be unhidden from the settings tile.
        if (!found.isEmpty() && !prefs.getBoolean(KEY_DEFAULTS_PORTS, false)) {
            Set<String> hidden = getHidden();
            for (Tile t : found) {
                String port = t.sub != null ? t.sub : t.label;
                if (!isPortOne(port)) hidden.add(t.id);
            }
            prefs.edit().putStringSet(KEY_HIDDEN, hidden).putBoolean(KEY_DEFAULTS_PORTS, true).apply();
        }
    }

    private static boolean isPortOne(String label) {
        String l = label.replace(" ", "").toUpperCase();
        return l.equals("HDMI1") || (l.startsWith("HDMI1") && !Character.isDigit(l.charAt(5)));
    }

    private String inputLabel(TvInputInfo in) {
        try {
            CharSequence c = in.loadCustomLabel(this);
            if (c != null && c.length() > 0) return c.toString();
        } catch (Exception ignored) { }
        CharSequence l = in.loadLabel(this);
        return l != null && l.length() > 0 ? l.toString() : null;
    }

    // ------------------------------------------------------------------ Building the grid

    private void buildGrid() {
        grid.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(this);

        // Compute column width from the screen width (5 apps per row)
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int side = dp(56), gap = dp(26);
        int colW = (screenW - 2 * side - (COLUMNS - 1) * gap) / COLUMNS;
        int cardH = Math.round(colW * 9f / 16f);
        grid.setPadding(side, 0, side, dp(90));

        List<Tile> all = new ArrayList<>(tiles);
        all.add(settingsTile());
        int total = all.size();

        for (int i = 0; i < total; i++) {
            Tile t = all.get(i);
            View v = inf.inflate(R.layout.tile, grid, false);
            if (i < tiles.size()) v.setTag(i); // only real apps have a menu

            View card = v.findViewById(R.id.card);
            ImageView banner = v.findViewById(R.id.banner);
            View fallback = v.findViewById(R.id.fallback);
            ImageView icon = v.findViewById(R.id.icon);
            TextView name = v.findViewById(R.id.name);
            TextView label = v.findViewById(R.id.label);
            View glare = v.findViewById(R.id.glare);

            card.getLayoutParams().height = cardH;
            card.setClipToOutline(true);

            if (t.banner != null) {
                smooth(t.banner);
                banner.setImageDrawable(t.banner);
                banner.setVisibility(View.VISIBLE);
                fallback.setVisibility(View.GONE);
            } else {
                smooth(t.icon);
                icon.setImageDrawable(t.icon);
                name.setText(t.label);
                banner.setVisibility(View.GONE);
                fallback.setVisibility(View.VISIBLE);
            }
            label.setText(t.sub != null ? t.label + "  ·  " + t.sub : t.label);
            if (t.isInput) card.setBackgroundResource(R.drawable.tile_input);
            if (SETTINGS_ID.equals(t.id)) {
                card.setBackgroundResource(R.drawable.tile_settings);
                name.setVisibility(View.GONE);
                icon.getLayoutParams().width = dp(44);
                icon.getLayoutParams().height = dp(44);
            }

            android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
            lp.width = colW;
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.rightMargin = (i % COLUMNS == COLUMNS - 1) ? 0 : gap;
            lp.bottomMargin = dp(18);
            v.setLayoutParams(lp);

            final int pos = i;
            final int rowIdx = i / COLUMNS, lastRow = (total - 1) / COLUMNS;
            final boolean firstCol = i % COLUMNS == 0;
            final boolean lastCol = i % COLUMNS == COLUMNS - 1 || i == total - 1;

            if (SETTINGS_ID.equals(t.id)) {
                v.setOnClickListener(x -> showSettingsMenu());
            } else {
                v.setOnClickListener(x -> safeStart(t.intent, t.label));
                v.setOnLongClickListener(x -> { showMenu(pos); return true; });
            }

            // At the edge: don't move, just "bump" briefly (like Apple TV)
            v.setOnKeyListener((view, keyCode, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                int dx = 0, dy = 0;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && firstCol) dx = -1;
                else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && lastCol) dx = 1;
                else if (keyCode == KeyEvent.KEYCODE_DPAD_UP && rowIdx == 0) dy = -1;
                else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && rowIdx == lastRow) dy = 1;
                if (dx == 0 && dy == 0) return false;
                if (ev.getRepeatCount() == 0) bump(view, dx, dy);
                return true;
            });

            v.setOnFocusChangeListener((view, has) -> {
                lift(view, card, glare, label, has);
                if (has) {
                    focusIndex = pos;
                    scrollToRow(rowIdx, view);
                    setBackdrop(t);
                }
            });
            grid.addView(v);
        }
        focusTile(Math.min(focusIndex, total - 1));
    }

    private Tile settingsTile() {
        return new Tile(SETTINGS_ID, getString(R.string.settings), null, getDrawable(R.drawable.ic_settings), null);
    }

    /** First row: at the very top (top shelf visible). Further rows: shift the grid up. */
    private void scrollToRow(int rowIdx, View tile) {
        if (rowIdx == 0) {
            scroller.smoothScrollTo(0, 0);
        } else {
            int y = grid.getTop() + tile.getTop() - dp(120);
            scroller.smoothScrollTo(0, Math.max(0, y));
        }
    }

    private void focusTile(int index) {
        if (grid.getChildCount() == 0) return;
        View v = grid.getChildAt(Math.max(0, Math.min(index, grid.getChildCount() - 1)));
        v.post(v::requestFocus);
    }

    /**
     * Add mipmaps to images: precomputed, cleanly downscaled levels.
     * This keeps logos sharp instead of pixelated when scaled.
     */
    private static void smooth(Drawable d) {
        if (d instanceof android.graphics.drawable.BitmapDrawable) {
            android.graphics.drawable.BitmapDrawable bd = (android.graphics.drawable.BitmapDrawable) d;
            bd.setFilterBitmap(true);
            bd.setAntiAlias(true);
            Bitmap b = bd.getBitmap();
            if (b != null && !b.isRecycled()) b.setHasMipMap(true);
        }
    }

    /** Lift the selected tile: larger, with a shadow and a subtle glare. */
    private void lift(View tile, View card, View glare, View label, boolean has) {
        android.view.animation.Interpolator ease = new android.view.animation.DecelerateInterpolator(1.6f);
        float s = has ? 1.12f : 1f;
        tile.animate().scaleX(s).scaleY(s).setDuration(180).setInterpolator(ease).start();
        card.animate().translationZ(has ? dp(20) : 0).setDuration(180).setInterpolator(ease).start();
        glare.animate().alpha(has ? 1f : 0f).setDuration(180).start();
        label.animate().alpha(has ? 1f : 0f).setDuration(has ? 220 : 120).start();
    }

    private void bump(View v, int dx, int dy) {
        float d = dp(8);
        v.animate().cancel();
        v.animate().translationX(dx * d).translationY(dy * d).setDuration(70)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> v.animate().translationX(0).translationY(0).setDuration(150)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start())
                .start();
        // Keep the size (cancel() may have interrupted the focus animation)
        v.setScaleX(1.12f);
        v.setScaleY(1.12f);
    }

    // ------------------------------------------------------------------ Background

    /** Blurred banner of the selected app as the background, smoothly cross-faded. */
    private void setBackdrop(Tile t) {
        if (t.id.equals(backdropId)) return;
        backdropId = t.id;
        Bitmap b = backdropCache.get(t.id);
        if (b == null) {
            b = makeBackdrop(t);
            if (b != null) backdropCache.put(t.id, b);
        }
        if (b == null) return;

        ImageView incoming = bgAOnTop ? bgB : bgA;
        ImageView outgoing = bgAOnTop ? bgA : bgB;
        bgAOnTop = !bgAOnTop;

        incoming.animate().cancel();
        incoming.setImageBitmap(b);
        incoming.bringToFront();
        incoming.setAlpha(0f);
        incoming.animate().alpha(1f).setDuration(450)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> outgoing.setAlpha(0f)).start();
    }

    private Bitmap makeBackdrop(Tile t) {
        try {
            int w = 192, h = 108;
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.drawColor(0xFF0C0E16);

            Drawable src;
            if (t.isInput) src = getDrawable(R.drawable.tile_input);
            else if (SETTINGS_ID.equals(t.id)) src = getDrawable(R.drawable.tile_settings);
            else src = t.banner != null ? t.banner : t.icon;
            if (src == null) return bmp;

            Drawable d = src.getConstantState() != null ? src.getConstantState().newDrawable().mutate() : src;
            // more saturated colors, slightly darker
            android.graphics.ColorMatrix cm = new android.graphics.ColorMatrix();
            cm.setSaturation(1.35f);
            android.graphics.ColorMatrix dim = new android.graphics.ColorMatrix();
            dim.setScale(0.85f, 0.85f, 0.85f, 1f);
            cm.postConcat(dim);
            d.setColorFilter(new android.graphics.ColorMatrixColorFilter(cm));

            if (t.banner != null || t.isInput || SETTINGS_ID.equals(t.id)) {
                d.setBounds(-w / 8, -h / 8, w + w / 8, h + h / 8); // slightly zoomed in
            } else {
                int s = h; // icon only: large, centered
                d.setBounds((w - s) / 2, 0, (w + s) / 2, s);
            }
            d.draw(c);

            boxBlur(bmp, 9, 3);
            return bmp;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** Fast blur (repeated box blur ≈ Gaussian). */
    private static void boxBlur(Bitmap bmp, int radius, int passes) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] a = new int[w * h], b = new int[w * h];
        bmp.getPixels(a, 0, w, 0, 0, w, h);
        for (int p = 0; p < passes; p++) {
            blurLine(a, b, w, h, radius, true);
            blurLine(b, a, w, h, radius, false);
        }
        bmp.setPixels(a, 0, w, 0, 0, w, h);
    }

    private static void blurLine(int[] in, int[] out, int w, int h, int r, boolean horizontal) {
        int len = horizontal ? w : h, lines = horizontal ? h : w;
        int div = 2 * r + 1;
        for (int line = 0; line < lines; line++) {
            int sr = 0, sg = 0, sb = 0;
            for (int k = -r; k <= r; k++) {
                int px = in[idx(line, Math.max(0, Math.min(len - 1, k)), w, horizontal)];
                sr += (px >> 16) & 0xFF; sg += (px >> 8) & 0xFF; sb += px & 0xFF;
            }
            for (int i = 0; i < len; i++) {
                out[idx(line, i, w, horizontal)] = 0xFF000000 | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int add = in[idx(line, Math.min(len - 1, i + r + 1), w, horizontal)];
                int rem = in[idx(line, Math.max(0, i - r), w, horizontal)];
                sr += ((add >> 16) & 0xFF) - ((rem >> 16) & 0xFF);
                sg += ((add >> 8) & 0xFF) - ((rem >> 8) & 0xFF);
                sb += (add & 0xFF) - (rem & 0xFF);
            }
        }
    }

    private static int idx(int line, int i, int w, boolean horizontal) {
        return horizontal ? line * w + i : i * w + line;
    }

    /** Small tile with very fine noise (barely visible), laid over the background. */
    private Drawable makeGrain() {
        int size = 128;
        int[] px = new int[size * size];
        java.util.Random rnd = new java.util.Random(42);
        for (int i = 0; i < px.length; i++) {
            int v = rnd.nextInt(256);
            px[i] = Color.argb(6, v, v, v);
        }
        Bitmap bmp = Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888);
        android.graphics.drawable.BitmapDrawable d =
                new android.graphics.drawable.BitmapDrawable(getResources(), bmp);
        d.setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT);
        d.setFilterBitmap(false);
        return d;
    }

    // ------------------------------------------------------------------ Actions

    private void safeStart(Intent intent, String label) {
        try {
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.cannot_open, label), Toast.LENGTH_SHORT).show();
        }
    }

    private void showMenu(int pos) {
        if (pos < 0 || pos >= tiles.size()) return;
        Tile t = tiles.get(pos);
        List<Item> options = new ArrayList<>();
        if (pos > 0) options.add(new Item(getString(R.string.move_left), R.drawable.ic_left, () -> move(pos, pos - 1)));
        if (pos < tiles.size() - 1) options.add(new Item(getString(R.string.move_right), R.drawable.ic_right, () -> move(pos, pos + 1)));
        if (pos > 0) options.add(new Item(getString(R.string.move_to_front), R.drawable.ic_first, () -> move(pos, 0)));
        options.add(new Item(getString(R.string.hide), R.drawable.ic_hidden, () -> hide(t.id)));
        if (!t.isInput) options.add(new Item(getString(R.string.app_info), R.drawable.ic_info, () ->
                safeStart(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + t.id)), getString(R.string.app_info))));

        showPanel(t.label, t.sub, t, options);
    }

    private void move(int from, int to) {
        if (to < 0 || to >= tiles.size() || from == to) return;
        tiles.add(to, tiles.remove(from));
        saveOrder();
        focusIndex = to;
        loadApps(true);
    }

    private void hide(String pkg) {
        Set<String> hidden = getHidden();
        hidden.add(pkg);
        prefs.edit().putStringSet(KEY_HIDDEN, hidden).apply();
        loadApps(false);
    }

    private void showSettingsMenu() {
        List<Item> items = new ArrayList<>();
        items.add(new Item(getString(R.string.system_settings), R.drawable.ic_settings,
                () -> safeStart(new Intent(Settings.ACTION_SETTINGS), getString(R.string.settings))));
        if (!hiddenTiles.isEmpty()) {
            items.add(new Item(getString(R.string.hidden_apps_count, hiddenTiles.size()), R.drawable.ic_hidden,
                    this::showHiddenDialog));
        }
        showPanel(getString(R.string.settings), null, null, items);
    }

    private void showHiddenDialog() {
        if (hiddenTiles.isEmpty()) return;
        List<Item> items = new ArrayList<>();
        for (Tile t : hiddenTiles) {
            String name = t.sub != null ? t.label + "  ·  " + t.sub : t.label;
            items.add(new Item(name, t.icon, () -> {
                Set<String> h = getHidden();
                h.remove(t.id);
                prefs.edit().putStringSet(KEY_HIDDEN, h).apply();
                loadApps(false);
            }));
        }
        showPanel(getString(R.string.hidden), getString(R.string.hidden_hint), null, items);
    }

    // ------------------------------------------------------------------ Side panel (like Google TV)

    static class Item {
        final String label;
        final int iconRes;       // own symbol (gets tinted)
        final Drawable appIcon;  // or app icon (keeps its colors)
        final Runnable action;

        Item(String label, int iconRes, Runnable action) {
            this.label = label; this.iconRes = iconRes; this.appIcon = null; this.action = action;
        }
        Item(String label, Drawable appIcon, Runnable action) {
            this.label = label; this.iconRes = 0; this.appIcon = appIcon; this.action = action;
        }
    }

    private boolean panelOpen = false;

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void showPanel(String title, String subtitle, Tile preview, List<Item> items) {
        View overlay = findViewById(R.id.overlay);
        View dim = findViewById(R.id.overlay_dim);
        View panel = findViewById(R.id.panel);
        ImageView banner = findViewById(R.id.panel_banner);
        TextView head = findViewById(R.id.panel_title);
        TextView sub = findViewById(R.id.panel_sub);
        LinearLayout list = findViewById(R.id.panel_list);

        head.setText(title);
        sub.setText(subtitle);
        sub.setVisibility(subtitle != null ? View.VISIBLE : View.GONE);

        if (preview != null) {
            View card = findViewById(R.id.panel_card);
            card.setClipToOutline(true);
            card.setVisibility(View.VISIBLE);
            if (preview.banner != null) {
                banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
                banner.setImageDrawable(preview.banner);
                card.setBackgroundResource(R.drawable.tile_frame);
            } else {
                banner.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                banner.setImageDrawable(preview.icon);
                card.setBackgroundResource(preview.isInput ? R.drawable.tile_input : R.drawable.tile_frame);
            }
        } else {
            findViewById(R.id.panel_card).setVisibility(View.GONE);
        }

        list.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(this);
        for (Item it : items) {
            View row = inf.inflate(R.layout.panel_item, list, false); // one row in the panel
            ImageView icon = row.findViewById(R.id.item_icon);
            TextView text = row.findViewById(R.id.item_text);
            text.setText(it.label);
            if (it.appIcon != null) {
                icon.setImageTintList(null);
                icon.setImageDrawable(it.appIcon);
            } else {
                icon.setImageResource(it.iconRes);
            }
            row.setOnClickListener(v -> {
                closePanel();
                it.action.run();
            });
            list.addView(row);
        }

        // Lock the tiles behind so focus stays in the panel
        grid.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

        panelOpen = true;
        dim.animate().cancel();
        panel.animate().cancel();
        overlay.setVisibility(View.VISIBLE);
        dim.setAlpha(0f);
        dim.animate().alpha(1f).setDuration(200).start();
        panel.setTranslationX(dp(440));
        panel.animate().translationX(0).setDuration(240)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        ((ScrollView) findViewById(R.id.panel_scroll)).scrollTo(0, 0);
        if (list.getChildCount() > 0) list.getChildAt(0).requestFocus();
    }

    private void closePanel() {
        if (!panelOpen) return;
        panelOpen = false;
        View overlay = findViewById(R.id.overlay);
        findViewById(R.id.overlay_dim).animate().alpha(0f).setDuration(160).start();
        findViewById(R.id.panel).animate().translationX(dp(440)).setDuration(180)
                .withEndAction(() -> overlay.setVisibility(View.GONE)).start();

        grid.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        focusTile(focusIndex);
    }

    // ------------------------------------------------------------------ Persistence

    private Set<String> getHidden() {
        return new HashSet<>(prefs.getStringSet(KEY_HIDDEN, new HashSet<>()));
    }

    private List<String> getOrder() {
        String s = prefs.getString(KEY_ORDER, "");
        if (s.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(s.split(",")));
    }

    private void saveOrder() {
        List<String> ids = new ArrayList<>();
        for (Tile t : tiles) ids.add(t.id);
        prefs.edit().putString(KEY_ORDER, String.join(",", ids)).apply();
    }
}

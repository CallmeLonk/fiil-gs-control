package com.gscontrol.app.ui;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.gscontrol.app.R;
import com.gscontrol.app.link.GsLink;
import com.gscontrol.app.proto.GsState;
import java.util.Locale;

public final class MainActivity extends Activity implements GsLink.Listener {
    private static final int[] EQ_NAMES = {0, R.string.eq1, R.string.eq2, R.string.eq3, R.string.eq4, R.string.eq5,
        R.string.eq6, R.string.eq7, R.string.eq8, R.string.eq9, R.string.eq10, R.string.eq11, R.string.eq12,
        R.string.eq13, R.string.eq14, R.string.eq15};
    private static final int[] KEY_NAMES = {R.string.k0, R.string.k1, R.string.k2, R.string.k3, R.string.k4,
        R.string.k5, R.string.k6, R.string.k7};
    private static final int[] KEY_ICONS = {R.drawable.ic_none, R.drawable.ic_vol_up, R.drawable.ic_vol_down, R.drawable.ic_next,
        R.drawable.ic_prev, R.drawable.ic_play, R.drawable.ic_assistant, R.drawable.ic_gamepad};
    private static final int[] GESTURES = {R.string.g_single, R.string.g_double, R.string.g_triple, R.string.g_hold};
    /** Position of each gesture in the headset's key map; add 5 for the right earbud. */
    private static final int[] GESTURE_BYTES = {0, 1, 2, 4};
    private static final int[] PROMPTS = {R.string.p0, R.string.p1, R.string.p2, R.string.p3};
    private static final int[] TABS = {R.string.tab_home, R.string.tab_sound, R.string.tab_control};
    private static final int[] TAB_ICONS = {R.drawable.ic_tab_home, R.drawable.ic_tab_sound, R.drawable.ic_tab_control};
    private static final int[] EQ_ICONS = {R.drawable.ic_tab_sound, R.drawable.ic_eq1, R.drawable.ic_eq2, R.drawable.ic_eq3,
        R.drawable.ic_eq4, R.drawable.ic_eq5, R.drawable.ic_eq6, R.drawable.ic_eq7, R.drawable.ic_eq8, R.drawable.ic_eq9,
        R.drawable.ic_eq10, R.drawable.ic_eq11, R.drawable.ic_eq12, R.drawable.ic_eq13, R.drawable.ic_eq14, R.drawable.ic_eq15};
    private static final int[] GESTURE_ICONS = {R.drawable.ic_tap1, R.drawable.ic_tap2, R.drawable.ic_tap3, R.drawable.ic_hold};
    private static final long BATTERY_POLL_MS = 60000;

    private Ui ui;
    private GsLink link;
    private AudioManager audio;
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int tab;
    private int bud;

    private final View[] pages = new View[3];
    private final LinearLayout[] tabViews = new LinearLayout[3];
    private TextView title, hint;
    private ImageView linkIcon;
    private LinearLayout action;
    private ProgressBar progress;
    private final TextView[] battery = new TextView[3];
    private final RingView[] rings = new RingView[2];
    private ProgressBar caseBar;
    private ImageView eqIcon;
    private TextView eqName;
    private MiniCurve curve;
    private Ui.Tile multipointTile, latencyTile;
    private TextView firmware, codec, ldac;
    private final Ui.Tile[] eqTiles = new Ui.Tile[16];
    private EqView eq;
    private TextView customState, bandLabel;
    private View apply, save;
    private final Ui.Tile[] budTiles = new Ui.Tile[2];
    private final TextView[] keyValues = new TextView[4];
    private Ui.Toggle multipoint, latency;
    private final TextView[] promptChips = new TextView[4];

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            link.refresh();
            handler.postDelayed(this, BATTERY_POLL_MS);
        }
    };

    private final AudioDeviceCallback devices = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
            GsLink l = link;
            if (l == null || l.status() == GsLink.Status.READY || l.status() == GsLink.Status.CONNECTING) return;
            for (AudioDeviceInfo i : added)
                if (i.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) l.connect();
        }
    };

    @Override protected void attachBaseContext(Context base) {
        String lang = base.getSharedPreferences("app", MODE_PRIVATE).getString("lang", "");
        if (!lang.isEmpty()) {
            Configuration conf = new Configuration(base.getResources().getConfiguration());
            conf.setLocale(new Locale(lang));
            base = base.createConfigurationContext(conf);
        }
        super.attachBaseContext(base);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = new Ui(this);
        prefs = getSharedPreferences("app", MODE_PRIVATE);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        if (saved != null) {
            tab = saved.getInt("tab");
            bud = saved.getInt("bud");
        }
        setContentView(build());
        showTab(tab);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        out.putInt("bud", bud);
    }

    // The channel is held only while the app is on screen, so fiil+ can use it otherwise.
    @Override protected void onStart() {
        super.onStart();
        link = new GsLink(this, this);
        onState(link.state());
        applyBusy(false);
        link.connect();
        audio.registerAudioDeviceCallback(devices, handler);
        handler.postDelayed(poll, BATTERY_POLL_MS);
    }

    @Override protected void onStop() {
        super.onStop();
        handler.removeCallbacks(poll);
        audio.unregisterAudioDeviceCallback(devices);
        link.close();
    }

    // ---- layout ----

    private View build() {
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.color(R.color.bg));
        root.setFitsSystemWindows(true);

        LinearLayout head = ui.row();
        head.setPadding(ui.dp(20), ui.dp(14), ui.dp(16), ui.dp(6));
        LinearLayout texts = ui.column();
        TextView name = ui.text("FIIL GS", 26, R.color.text);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        texts.addView(name);
        LinearLayout state = ui.row();
        linkIcon = ui.image(R.drawable.ic_bluetooth, R.color.muted);
        LinearLayout.LayoutParams p = Ui.size(ui.dp(16), ui.dp(16));
        p.rightMargin = ui.dp(4);
        state.addView(linkIcon, p);
        title = ui.text("", 14, R.color.muted);
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        state.addView(title, Ui.share());
        texts.addView(state);
        hint = ui.text("", 14, R.color.muted);
        texts.addView(hint);
        head.addView(texts, Ui.share());
        progress = new ProgressBar(this);
        head.addView(progress, Ui.size(ui.dp(28), ui.dp(28)));
        action = ui.button(R.string.act_retry, 0, true, v -> fix());
        p = Ui.size(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        p.leftMargin = ui.dp(12);
        head.addView(action, p);
        root.addView(head);

        FrameLayout body = new FrameLayout(this);
        // The sound page comes first: the home page draws the same EQ.
        pages[1] = sound();
        pages[0] = home();
        pages[2] = control();
        for (View v : pages) body.addView(v);
        root.addView(body, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout bar = ui.row();
        bar.setBackgroundColor(ui.color(R.color.card));
        for (int i = 0; i < 3; i++) {
            int at = i;
            LinearLayout t = ui.column();
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, ui.dp(8), 0, ui.dp(8));
            ImageView icon = ui.image(TAB_ICONS[i], R.color.muted);
            icon.setPadding(ui.dp(18), ui.dp(3), ui.dp(18), ui.dp(3));
            t.addView(icon, Ui.size(ui.dp(60), ui.dp(30)));
            TextView label = ui.text(getString(TABS[i]), 12, R.color.muted);
            label.setGravity(Gravity.CENTER);
            t.addView(label);
            t.setOnClickListener(v -> showTab(at));
            Ui.asButton(t);
            tabViews[i] = t;
            bar.addView(t, new LinearLayout.LayoutParams(0, ui.dp(68), 1));
        }
        root.addView(bar);
        return root;
    }

    private void showTab(int which) {
        tab = which;
        for (int i = 0; i < 3; i++) {
            pages[i].setVisibility(i == which ? View.VISIBLE : View.GONE);
            int c = ui.color(i == which ? R.color.accent : R.color.muted);
            ImageView icon = (ImageView) tabViews[i].getChildAt(0);
            icon.setImageTintList(ColorStateList.valueOf(c));
            icon.setBackground(i == which ? ui.shape(R.color.soft, 0, 15) : null);
            ((TextView) tabViews[i].getChildAt(1)).setTextColor(c);
            tabViews[i].setSelected(i == which);
        }
    }

    private View home() {
        ScrollView s = new ScrollView(this);
        LinearLayout page = ui.page(s);

        LinearLayout card = ui.card(page, 0, 0);
        LinearLayout r = ui.row();
        int[] names = {R.string.left, R.string.right}, art = {R.drawable.bud_left, R.drawable.bud_right};
        for (int i = 0; i < 2; i++) {
            LinearLayout side = ui.column();
            side.setGravity(Gravity.CENTER_HORIZONTAL);
            rings[i] = new RingView(this, ui, art[i]);
            LinearLayout.LayoutParams p = Ui.size(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            p.setMargins(ui.dp(4), 0, ui.dp(4), 0);
            side.addView(rings[i], p);
            battery[i] = ui.text("", 22, R.color.text);
            battery[i].setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            battery[i].setGravity(Gravity.CENTER);
            battery[i].setPadding(0, ui.dp(8), 0, 0);
            side.addView(battery[i]);
            TextView t = ui.text(getString(names[i]), 13, R.color.muted);
            t.setGravity(Gravity.CENTER);
            side.addView(t);
            r.addView(side, Ui.share());
        }
        card.addView(r);
        r = ui.row();
        r.setPadding(ui.dp(4), ui.dp(16), ui.dp(4), 0);
        ImageView box = new ImageView(this);
        box.setImageResource(R.drawable.earbud_case);
        box.setBackground(ui.shape(R.color.stage, 0, 14));
        box.setPadding(ui.dp(7), ui.dp(5), ui.dp(7), ui.dp(5));
        r.addView(box, Ui.size(ui.dp(64), ui.dp(52)));
        LinearLayout texts = ui.column();
        texts.setPadding(ui.dp(14), 0, 0, 0);
        LinearLayout line = ui.row();
        line.addView(ui.text(getString(R.string.box), 15, R.color.text), Ui.share());
        battery[2] = ui.text("", 15, R.color.text);
        battery[2].setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        line.addView(battery[2]);
        texts.addView(line);
        caseBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        caseBar.setProgressDrawable(getDrawable(R.drawable.bar));
        caseBar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams p = Ui.size(LayoutParams.MATCH_PARENT, ui.dp(7));
        p.topMargin = ui.dp(8);
        texts.addView(caseBar, p);
        r.addView(texts, Ui.share());
        card.addView(r);

        card = ui.card(page, 0, 0);
        ui.tappable(card, R.color.card, 22, v -> showTab(1));
        r = ui.row();
        eqIcon = ui.badge(EQ_ICONS[1]);
        r.addView(eqIcon, Ui.size(ui.dp(48), ui.dp(48)));
        texts = ui.column();
        texts.setPadding(ui.dp(14), 0, ui.dp(8), 0);
        texts.addView(ui.text(getString(R.string.eq_now), 13, R.color.muted));
        eqName = ui.text("", 17, R.color.text);
        eqName.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        texts.addView(eqName);
        r.addView(texts, Ui.share());
        curve = new MiniCurve(this, ui, eq.gains);
        r.addView(curve, Ui.size(ui.dp(84), ui.dp(40)));
        p = Ui.size(ui.dp(20), ui.dp(20));
        p.leftMargin = ui.dp(8);
        r.addView(ui.image(R.drawable.ic_chevron, R.color.muted), p);
        card.addView(r);

        r = ui.row();
        multipointTile = ui.tile(R.drawable.ic_devices, R.string.multipoint, true, v -> setMultipoint(link.state().multipoint != 1));
        latencyTile = ui.tile(R.drawable.ic_gamepad, R.string.latency, true, v -> setLatency(link.state().lowLatency != 1));
        p = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
        r.addView(multipointTile.view, p);
        p = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
        p.leftMargin = ui.dp(12);
        r.addView(latencyTile.view, p);
        p = Ui.size(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        p.topMargin = ui.dp(12);
        page.addView(r, p);

        card = ui.card(page, 0, 0);
        r = ui.row();
        r.setGravity(Gravity.CENTER);
        media(r, R.drawable.ic_vol_down, R.string.vol_down, v -> volume(AudioManager.ADJUST_LOWER));
        media(r, R.drawable.ic_prev, R.string.prev, v -> key(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        media(r, R.drawable.ic_play, R.string.play, v -> key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        media(r, R.drawable.ic_next, R.string.next, v -> key(KeyEvent.KEYCODE_MEDIA_NEXT));
        media(r, R.drawable.ic_vol_up, R.string.vol_up, v -> volume(AudioManager.ADJUST_RAISE));
        card.addView(r);

        card = ui.card(page, 0, 0);
        r = ui.row();
        firmware = fact(r, R.drawable.ic_chip, R.string.firmware);
        codec = fact(r, R.drawable.ic_codec, R.string.codec);
        ldac = fact(r, R.drawable.ic_ldac, R.string.ldac);
        card.addView(r);
        return s;
    }

    private TextView fact(LinearLayout r, int icon, int name) {
        LinearLayout l = ui.column();
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.addView(ui.image(icon, R.color.accent), Ui.size(ui.dp(24), ui.dp(24)));
        TextView v = ui.text("", 15, R.color.text);
        v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, ui.dp(6), 0, 0);
        l.addView(v);
        TextView n = ui.text(getString(name), 12, R.color.muted);
        n.setGravity(Gravity.CENTER);
        l.addView(n);
        r.addView(l, Ui.share());
        return v;
    }

    private void setMultipoint(boolean on) {
        link.set(GsState.SETTING, GsState.SET_MULTIPOINT, flag(on), GsState.STATUS, GsState.STATUS_MULTIPOINT, this::done);
    }

    private void setLatency(boolean on) {
        link.set(GsState.SETTING, GsState.SET_LATENCY, flag(on), GsState.STATUS, GsState.STATUS_LATENCY, this::done);
    }

    private void media(LinearLayout r, int icon, int label, View.OnClickListener on) {
        ImageButton b = ui.icon(icon, label, icon == R.drawable.ic_play, on);
        int side = ui.dp(icon == R.drawable.ic_play ? 64 : 50);
        LinearLayout.LayoutParams p = Ui.size(side, side);
        p.setMargins(ui.dp(4), 0, ui.dp(4), 0);
        r.addView(b, p);
    }

    private void key(int code) {
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    private void volume(int direction) {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
    }

    private View sound() {
        ScrollView s = new ScrollView(this);
        LinearLayout page = ui.page(s);
        eqGrid(ui.card(page, R.string.official, R.drawable.ic_eq1), 1, 3);
        eqGrid(ui.card(page, R.string.presets, R.drawable.ic_eq3), 4, 15);

        LinearLayout card = ui.card(page, R.string.custom, R.drawable.ic_tab_sound);
        customState = ui.text("", 13, R.color.accent);
        card.addView(customState);
        card.addView(ui.text(getString(R.string.custom_hint), 13, R.color.muted));
        eq = new EqView(this, ui, this::bandChanged);
        String[] stored = prefs.getString("gains", "").split(",");
        if (stored.length == eq.gains.length)
            for (int i = 0; i < stored.length; i++) eq.gains[i] = Integer.parseInt(stored[i]);
        LinearLayout.LayoutParams p = Ui.size(LayoutParams.MATCH_PARENT, ui.dp(230));
        p.topMargin = ui.dp(8);
        card.addView(eq, p);
        LinearLayout r = ui.row();
        ImageButton less = ui.icon(R.drawable.ic_minus, R.string.lower, false, v -> eq.set(eq.selected, eq.gains[eq.selected] - 1));
        ImageButton more = ui.icon(R.drawable.ic_plus, R.string.raise, false, v -> eq.set(eq.selected, eq.gains[eq.selected] + 1));
        r.addView(less, Ui.size(ui.dp(48), ui.dp(48)));
        bandLabel = ui.text("", 16, R.color.text);
        bandLabel.setGravity(Gravity.CENTER);
        bandLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        r.addView(bandLabel, Ui.share());
        r.addView(more, Ui.size(ui.dp(48), ui.dp(48)));
        card.addView(r);

        r = ui.row();
        r.setPadding(0, ui.dp(12), 0, ui.dp(8));
        r.addView(ui.button(R.string.flat, R.drawable.ic_flat, false, v -> {
            for (int i = 0; i < eq.gains.length; i++) eq.set(i, 0);
        }), Ui.share());
        apply = ui.button(R.string.apply, R.drawable.ic_listen, false, v -> applyEq());
        LinearLayout.LayoutParams ap = Ui.share();
        ap.leftMargin = ui.dp(10);
        r.addView(apply, ap);
        card.addView(r);
        save = ui.button(R.string.save, R.drawable.ic_save, true, v -> saveEq());
        card.addView(save, Ui.size(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        TextView note = ui.text(getString(R.string.custom_note), 13, R.color.muted);
        note.setPadding(0, ui.dp(8), 0, 0);
        card.addView(note);
        bandChanged();
        return s;
    }

    private void eqGrid(LinearLayout card, int first, int last) {
        LinearLayout r = null;
        for (int id = first; id <= last; id++) {
            if ((id - first) % 3 == 0) {
                r = ui.row();
                card.addView(r);
            }
            int value = id;
            eqTiles[id] = ui.tile(EQ_ICONS[id], EQ_NAMES[id], false, v -> link.set(GsState.SOUND, GsState.SOUND_EQ,
                    new byte[] {(byte) value}, GsState.STATUS, GsState.STATUS_EQ, this::done));
            r.addView(eqTiles[id].view, cell());
        }
    }

    private LinearLayout.LayoutParams cell() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
        p.setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        return p;
    }

    private void bandChanged() {
        eq.invalidate();
        int g = (int) eq.gains[eq.selected];
        bandLabel.setText(getString(R.string.band, EqView.name(eq.selected), g > 0 ? "+" + g : String.valueOf(g)));
        StringBuilder b = new StringBuilder();
        for (double x : eq.gains) b.append(b.length() > 0 ? "," : "").append((int) x);
        prefs.edit().putString("gains", b.toString()).apply();
        if (curve != null) curve.invalidate();
    }

    private void applyEq() {
        applyBusy(true);
        link.applyEq(eq.gains.clone(), r -> {
            applyBusy(false);
            if (r == GsLink.Result.OK) say(R.string.applied);
            else done(r);
        });
    }

    private void saveEq() {
        applyBusy(true);
        link.saveEq(eq.gains.clone(), r -> {
            applyBusy(false);
            if (r == GsLink.Result.OK) say(R.string.saved);
            else done(r);
        });
    }

    private void applyBusy(boolean busy) {
        for (View b : new View[] {apply, save}) {
            b.setEnabled(!busy);
            b.setAlpha(busy ? 0.5f : 1);
        }
    }

    private View control() {
        ScrollView s = new ScrollView(this);
        LinearLayout page = ui.page(s);

        LinearLayout card = ui.card(page, R.string.gestures, R.drawable.ic_tab_control);
        LinearLayout r = ui.row();
        for (int i = 0; i < 2; i++) {
            int at = i;
            budTiles[i] = ui.tile(R.drawable.ic_tab_home, i == 0 ? R.string.left_bud : R.string.right_bud, false, v -> {
                bud = at;
                onState(link.state());
            });
            // The icon shows the right earbud.
            if (i == 0) budTiles[i].icon.setScaleX(-1);
            r.addView(budTiles[i].view, cell());
        }
        r.setPadding(0, 0, 0, ui.dp(8));
        card.addView(r);
        for (int i = 0; i < 4; i++) {
            int at = i;
            keyValues[i] = ui.valueRow(card, GESTURE_ICONS[i], GESTURES[i], v -> pickKey(at));
        }

        card = ui.card(page, R.string.features, R.drawable.ic_check);
        multipoint = ui.toggle(card, R.drawable.ic_devices, R.string.multipoint, R.string.multipoint_hint, this::setMultipoint);
        latency = ui.toggle(card, R.drawable.ic_gamepad, R.string.latency, R.string.latency_hint, this::setLatency);

        card = ui.card(page, R.string.prompt, R.drawable.ic_prompt);
        r = ui.row();
        for (int i = 0; i < 4; i++) {
            int value = i;
            promptChips[i] = ui.chip(getString(PROMPTS[i]), v -> link.set(GsState.SOUND, GsState.SOUND_PROMPT,
                    new byte[] {(byte) value}, GsState.STATUS, GsState.STATUS_PROMPT, this::done));
            r.addView(promptChips[i], cell());
        }
        card.addView(r);

        card = ui.card(page, R.string.app, R.drawable.ic_chip);
        String lang = prefs.getString("lang", "");
        ui.valueRow(card, R.drawable.ic_language, R.string.language, v -> pickLanguage())
                .setText(lang.equals("vi") ? "Tiếng Việt" : lang.equals("en") ? "English" : getString(R.string.lang_auto));
        LinearLayout reset = (LinearLayout) ui.valueRow(card, R.drawable.ic_reset, R.string.reset, v -> askReset()).getParent();
        ((ImageView) reset.getChildAt(0)).setImageTintList(ColorStateList.valueOf(ui.color(R.color.danger)));
        ((TextView) reset.getChildAt(1)).setTextColor(ui.color(R.color.danger));
        TextView note = ui.text(getString(R.string.unofficial, version()), 12, R.color.muted);
        note.setGravity(Gravity.CENTER);
        note.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), 0);
        page.addView(note);
        return s;
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private static byte[] flag(boolean on) {
        return new byte[] {(byte) (on ? 1 : 0)};
    }

    private void pickKey(int gesture) {
        byte[] keys = link.state().keys;
        if (keys == null) {
            say(R.string.r_offline);
            return;
        }
        int at = GESTURE_BYTES[gesture] + (bud == 0 ? 0 : 5);
        String[] names = new String[KEY_NAMES.length];
        for (int i = 0; i < names.length; i++) names[i] = getString(KEY_NAMES[i]);
        new AlertDialog.Builder(this)
                .setTitle(GESTURES[gesture])
                .setSingleChoiceItems(names, keys[at], (d, which) -> {
                    d.dismiss();
                    // Start from the newest map so other gestures keep their actions.
                    byte[] map = link.state().keys.clone();
                    map[at] = (byte) which;
                    link.set(GsState.SOUND, GsState.SOUND_KEYS, map, GsState.KEYS, GsState.KEYS_MAP, this::done);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void pickLanguage() {
        String[] codes = {"", "vi", "en"};
        String now = prefs.getString("lang", "");
        int at = now.equals("vi") ? 1 : now.equals("en") ? 2 : 0;
        new AlertDialog.Builder(this)
                .setTitle(R.string.language)
                .setSingleChoiceItems(new String[] {getString(R.string.lang_auto), "Tiếng Việt", "English"}, at, (d, which) -> {
                    d.dismiss();
                    prefs.edit().putString("lang", codes[which]).commit();
                    recreate();
                })
                .show();
    }

    private void askReset() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.reset_ask)
                .setMessage(R.string.reset_body)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.reset_yes, (d, w) -> link.set(GsState.SETTING, GsState.SET_RESET,
                        new byte[0], 0, 0, r -> {
                            if (r == GsLink.Result.OK) say(R.string.reset_sent);
                            else done(r);
                        }))
                .show();
    }

    // ---- state ----

    /** Shows why a change failed and puts the controls back to the headset's values. */
    private void done(GsLink.Result r) {
        switch (r) {
            case REFUSED: say(R.string.r_refused); break;
            case TIMEOUT: say(R.string.r_timeout); break;
            case ONE_BUD: say(R.string.r_one_bud); break;
            case OFFLINE: say(R.string.r_offline); break;
            case NO_MUSIC: say(R.string.r_no_music); break;
            case NO_EQ_CHANNEL: say(R.string.r_no_eq); break;
            case NOT_SAVED: say(R.string.r_not_saved); break;
            case HALF_SAVED: say(R.string.r_half_saved); break;
            case UNSUPPORTED: say(R.string.r_unsupported); break;
            default: break;
        }
        onState(link.state());
    }

    private void say(int text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @Override public void onLink(GsLink.Status s) {
        int[] t;
        switch (s) {
            case CONNECTING: t = new int[] {R.string.st_connecting, 0, 0}; break;
            case READY: t = new int[] {R.string.st_ready, 0, 0}; break;
            case NO_PERMISSION: t = new int[] {R.string.st_no_permission, R.string.st_no_permission_hint, R.string.act_allow}; break;
            case BT_OFF: t = new int[] {R.string.st_bt_off, R.string.st_bt_off_hint, R.string.act_bt_settings}; break;
            case NOT_PAIRED: t = new int[] {R.string.st_not_paired, R.string.st_not_paired_hint, R.string.act_bt_settings}; break;
            case NOT_CONNECTED: t = new int[] {R.string.st_not_connected, R.string.st_not_connected_hint, R.string.act_retry}; break;
            case WRONG_MODEL: t = new int[] {R.string.st_wrong_model, R.string.st_wrong_model_hint, R.string.act_retry}; break;
            case BUSY: t = new int[] {R.string.st_busy, R.string.st_busy_hint, R.string.act_retry}; break;
            default: t = new int[] {R.string.st_lost, R.string.st_lost_hint, R.string.act_retry}; break;
        }
        title.setText(t[0]);
        int ink = ui.color(s == GsLink.Status.READY ? R.color.accent : t[2] != 0 ? R.color.text : R.color.muted);
        title.setTextColor(ink);
        linkIcon.setImageTintList(ColorStateList.valueOf(ink));
        hint.setVisibility(t[1] == 0 ? View.GONE : View.VISIBLE);
        if (t[1] != 0) hint.setText(t[1]);
        action.setVisibility(t[2] == 0 ? View.GONE : View.VISIBLE);
        if (t[2] != 0) ((TextView) action.getChildAt(action.getChildCount() - 1)).setText(t[2]);
        progress.setVisibility(s == GsLink.Status.CONNECTING ? View.VISIBLE : View.GONE);
        boolean ready = s == GsLink.Status.READY;
        for (View p : pages) p.setAlpha(ready ? 1 : 0.55f);
    }

    private void fix() {
        switch (link.status()) {
            case NO_PERMISSION:
                requestPermissions(new String[] {Manifest.permission.BLUETOOTH_CONNECT}, 1);
                break;
            case BT_OFF:
            case NOT_PAIRED:
                startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                break;
            default:
                link.connect();
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (results.length == 0) return;
        if (results[0] == PackageManager.PERMISSION_GRANTED) link.connect();
        else if (!shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT))
            // Android no longer shows the question, so the only way left is the app's settings page.
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    @Override public void onState(GsState s) {
        int[] level = {s.left, s.right, s.box};
        boolean[] present = {s.leftPresent, s.rightPresent, s.box >= 0};
        boolean read = s.leftPresent || s.rightPresent;
        for (int i = 0; i < 3; i++) {
            battery[i].setText(level[i] >= 0 ? level[i] + "%" : read && !present[i] ? getString(R.string.absent) : "–");
            if (i < 2) {
                rings[i].show(level[i], read && !present[i]);
                // "Not connected" is too long for the size of a number.
                battery[i].setTextSize(level[i] >= 0 || !read ? 22 : 14);
            }
        }
        caseBar.setProgress(Math.max(0, level[2]));
        firmware.setText(s.firmware == null ? "–" : s.firmware);
        codec.setText(s.codec < 0 ? "–" : s.codec == 2 ? "AAC" : s.ldac == 1 ? "LDAC" : getString(R.string.unknown));
        ldac.setText(s.ldac < 0 ? "–" : getString(s.ldac == 1 ? R.string.on : R.string.off));

        for (int i = 1; i < eqTiles.length; i++) ui.select(eqTiles[i], s.eq == i);
        boolean custom = s.eq == GsState.EQ_CUSTOM, named = s.eq > 0 && s.eq < EQ_NAMES.length;
        eqIcon.setImageResource(EQ_ICONS[named ? s.eq : 0]);
        eqName.setText(custom ? getString(R.string.custom) : named ? getString(EQ_NAMES[s.eq]) : "–");
        curve.setVisibility(custom ? View.VISIBLE : View.GONE);
        customState.setText(custom ? R.string.custom_on : R.string.custom_off);
        for (int i = 0; i < 2; i++) ui.select(budTiles[i], bud == i);
        for (int i = 0; i < 4; i++) {
            int k = s.keys == null ? -1 : s.keys[GESTURE_BYTES[i] + (bud == 0 ? 0 : 5)];
            keyValues[i].setText(k < 0 ? "–" : k < KEY_NAMES.length ? getString(KEY_NAMES[k]) : getString(R.string.unknown));
            ui.lead(keyValues[i], k < 0 || k >= KEY_ICONS.length ? 0 : KEY_ICONS[k]);
            ui.select(promptChips[i], s.promptVolume == i);
        }
        show(multipointTile, s.multipoint, s.ldac == 1);
        show(latencyTile, s.lowLatency, s.ldac == 1);
        show(multipoint, s.multipoint, s.ldac == 1, R.string.multipoint_hint);
        show(latency, s.lowLatency, s.ldac == 1, R.string.latency_hint);
    }

    private void show(Ui.Tile t, int value, boolean ldacOn) {
        ui.select(t, value == 1);
        t.view.setEnabled(value >= 0 && !ldacOn);
        t.view.setAlpha(ldacOn ? 0.5f : 1);
        t.state.setText(value < 0 ? "–" : getString(value == 1 ? R.string.on : R.string.off));
    }

    private void show(Ui.Toggle t, int value, boolean ldacOn, int hintText) {
        t.sw.setChecked(value == 1);
        t.sw.setEnabled(value >= 0 && !ldacOn);
        t.hint.setText(ldacOn ? R.string.ldac_block : hintText);
    }
}

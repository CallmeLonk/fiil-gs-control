package com.gscontrol.app.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import com.gscontrol.app.R;

/** Small building blocks shared by the screens. */
final class Ui {
    final Context c;
    private final float density;

    Ui(Context c) {
        this.c = c;
        density = c.getResources().getDisplayMetrics().density;
    }

    int dp(float v) {
        return Math.round(v * density);
    }

    int color(int id) {
        return c.getColor(id);
    }

    static LinearLayout.LayoutParams size(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams share() {
        return new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
    }

    TextView text(CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color(color));
        return t;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** A scrolling page; add cards to the returned column. */
    LinearLayout page(ScrollView scroll) {
        LinearLayout l = column();
        l.setPadding(dp(16), dp(4), dp(16), dp(24));
        scroll.addView(l);
        return l;
    }

    LinearLayout card(LinearLayout page, int title, int icon) {
        LinearLayout l = column();
        l.setBackground(shape(R.color.card, 0, 22));
        l.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams p = size(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(12);
        page.addView(l, p);
        if (title != 0) {
            LinearLayout r = row();
            r.setPadding(0, 0, 0, dp(10));
            r.addView(image(icon, R.color.accent), size(dp(22), dp(22)));
            TextView t = text(c.getString(title), 17, R.color.text);
            t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
            t.setPadding(dp(10), 0, 0, 0);
            r.addView(t, share());
            l.addView(r);
        }
        return l;
    }

    ImageView image(int drawable, int color) {
        ImageView i = new ImageView(c);
        i.setImageResource(drawable);
        i.setImageTintList(ColorStateList.valueOf(color(color)));
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return i;
    }

    /** An icon on a soft round background. */
    ImageView badge(int drawable) {
        ImageView i = image(drawable, R.color.accent);
        i.setBackground(shape(R.color.soft, 0, 14));
        i.setPadding(dp(10), dp(10), dp(10), dp(10));
        return i;
    }

    GradientDrawable shape(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color(fill));
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), color(stroke));
        return g;
    }

    private RippleDrawable ripple(GradientDrawable g) {
        return new RippleDrawable(ColorStateList.valueOf(color(R.color.accent) & 0x33FFFFFF), g, null);
    }

    /** The label is the last child, so it can be changed. */
    LinearLayout button(int label, int icon, boolean primary, View.OnClickListener on) {
        int ink = primary ? R.color.on_accent : R.color.accent;
        LinearLayout b = row();
        b.setGravity(Gravity.CENTER);
        b.setMinimumHeight(dp(50));
        b.setPadding(dp(14), dp(8), dp(16), dp(8));
        b.setBackground(ripple(shape(primary ? R.color.accent : R.color.soft, 0, 16)));
        if (icon != 0) {
            LinearLayout.LayoutParams p = size(dp(20), dp(20));
            p.rightMargin = dp(8);
            b.addView(image(icon, ink), p);
        }
        TextView t = text(c.getString(label), 15, ink);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.addView(t);
        b.setOnClickListener(on);
        asButton(b);
        return b;
    }

    /** An icon above a label, and optionally a second line; can be shown as selected. */
    static final class Tile {
        LinearLayout view;
        ImageView icon;
        TextView label, state;
    }

    Tile tile(int icon, int label, boolean withState, View.OnClickListener on) {
        Tile t = new Tile();
        t.view = column();
        t.icon = image(icon, R.color.accent);
        t.label = text(c.getString(label), withState ? 15 : 13, R.color.text);
        if (withState) {
            t.view.setPadding(dp(14), dp(14), dp(14), dp(14));
            t.view.addView(t.icon, size(dp(28), dp(28)));
            t.label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            t.label.setPadding(0, dp(10), 0, 0);
            t.view.addView(t.label);
            t.state = text("", 13, R.color.muted);
            t.view.addView(t.state);
        } else {
            t.view.setGravity(Gravity.CENTER);
            t.view.setMinimumHeight(dp(78));
            t.view.setPadding(dp(4), dp(10), dp(4), dp(8));
            t.view.addView(t.icon, size(dp(26), dp(26)));
            t.label.setGravity(Gravity.CENTER);
            t.label.setPadding(0, dp(6), 0, 0);
            t.view.addView(t.label);
        }
        t.view.setOnClickListener(on);
        asButton(t.view);
        select(t, false);
        return t;
    }

    void select(Tile t, boolean on) {
        t.view.setSelected(on);
        t.view.setBackground(ripple(shape(on ? R.color.accent : t.state != null ? R.color.card : R.color.tile, 0, t.state != null ? 22 : 16)));
        t.icon.setImageTintList(ColorStateList.valueOf(color(on ? R.color.on_accent : R.color.accent)));
        t.label.setTextColor(color(on ? R.color.on_accent : R.color.text));
        if (t.state != null) t.state.setTextColor(color(on ? R.color.on_accent : R.color.muted));
    }

    /** Puts a small icon in front of a text, in the same colour; 0 removes it. */
    void lead(TextView t, int icon) {
        Drawable d = icon == 0 ? null : c.getDrawable(icon).mutate();
        if (d != null) {
            d.setBounds(0, 0, dp(18), dp(18));
            d.setTint(t.getCurrentTextColor());
        }
        t.setCompoundDrawablePadding(dp(6));
        t.setCompoundDrawablesRelative(d, null, null, null);
    }

    /** Makes a whole row or card react to a tap. */
    void tappable(View v, int fill, float radius, View.OnClickListener on) {
        v.setBackground(ripple(shape(fill, 0, radius)));
        v.setOnClickListener(on);
        asButton(v);
    }

    static void asButton(View v) {
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(host, i);
                i.setClassName("android.widget.Button");
            }
        });
    }

    /** A choice that can be selected; restyle it with {@link #select}. */
    TextView chip(CharSequence label, View.OnClickListener on) {
        TextView b = text(label, 14, R.color.text);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));
        b.setPadding(dp(6), dp(6), dp(6), dp(6));
        b.setOnClickListener(on);
        asButton(b);
        select(b, false);
        return b;
    }

    void select(TextView b, boolean on) {
        b.setSelected(on);
        b.setBackground(ripple(shape(on ? R.color.accent : R.color.tile, 0, 14)));
        b.setTextColor(color(on ? R.color.on_accent : R.color.text));
    }

    ImageButton icon(int drawable, int label, boolean primary, View.OnClickListener on) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(drawable);
        b.setImageTintList(ColorStateList.valueOf(color(primary ? R.color.on_accent : R.color.accent)));
        b.setContentDescription(c.getString(label));
        b.setBackground(ripple(shape(primary ? R.color.accent : R.color.soft, 0, 26)));
        b.setOnClickListener(on);
        return b;
    }

    /** Title with a value at the end; returns the value view. */
    TextView valueRow(LinearLayout parent, int icon, int title, View.OnClickListener on) {
        LinearLayout r = row();
        r.setMinimumHeight(dp(56));
        LinearLayout.LayoutParams p = size(dp(40), dp(40));
        p.rightMargin = dp(12);
        r.addView(badge(icon), p);
        r.addView(text(c.getString(title), 15, R.color.text), share());
        TextView v = text("", 15, on == null ? R.color.muted : R.color.accent);
        v.setGravity(Gravity.END);
        v.setPadding(dp(12), 0, 0, 0);
        r.addView(v);
        if (on != null) {
            r.addView(image(R.drawable.ic_chevron, R.color.muted), size(dp(20), dp(20)));
            tappable(r, R.color.card, 14, on);
        }
        parent.addView(r);
        return v;
    }

    static final class Toggle {
        Switch sw;
        TextView hint;
    }

    interface OnToggle {
        void set(boolean on);
    }

    /** The switch only moves once {@code render} is told the headset's real value. */
    Toggle toggle(LinearLayout parent, int icon, int title, int hint, OnToggle on) {
        Toggle t = new Toggle();
        LinearLayout texts = column();
        texts.addView(text(c.getString(title), 15, R.color.text));
        t.hint = text(c.getString(hint), 13, R.color.muted);
        texts.addView(t.hint);
        t.sw = new Switch(c);
        t.sw.setMinHeight(dp(48));
        t.sw.setContentDescription(c.getString(title));
        t.sw.setOnClickListener(v -> {
            boolean want = t.sw.isChecked();
            t.sw.setChecked(!want);
            on.set(want);
        });
        LinearLayout r = row();
        r.setPadding(0, dp(6), 0, dp(6));
        LinearLayout.LayoutParams ip = size(dp(40), dp(40));
        ip.rightMargin = dp(12);
        r.addView(badge(icon), ip);
        r.addView(texts, share());
        LinearLayout.LayoutParams p = size(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        p.leftMargin = dp(12);
        r.addView(t.sw, p);
        parent.addView(r);
        return t;
    }
}

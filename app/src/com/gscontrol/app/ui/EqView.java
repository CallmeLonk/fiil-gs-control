package com.gscontrol.app.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import com.gscontrol.app.R;
import com.gscontrol.app.proto.EqDesign;

/** Ten draggable points with the resulting curve. */
@SuppressLint("ViewConstructor")
final class EqView extends View {
    interface OnChange {
        void changed();
    }

    private static final int CURVE_POINTS = 120;

    final double[] gains = new double[EqDesign.FREQS.length];
    int selected = 5;

    private final Ui ui;
    private final OnChange on;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), area = new Path();

    EqView(Context c, Ui ui, OnChange on) {
        super(c);
        this.ui = ui;
        this.on = on;
    }

    /** Frequencies from the first band to the last; the bands are evenly spaced on screen, so it goes band by band. */
    static double[] steps(int count) {
        double[] f = new double[count];
        int last = EqDesign.FREQS.length - 1;
        for (int i = 0; i < count; i++) {
            double b = i * (double) last / (count - 1);
            int k = Math.min((int) b, last - 1);
            f[i] = EqDesign.FREQS[k] * Math.pow(EqDesign.FREQS[k + 1] / EqDesign.FREQS[k], b - k);
        }
        return f;
    }

    static String name(int band) {
        double f = EqDesign.FREQS[band];
        return f < 1000 ? (int) f + " Hz" : (int) (f / 1000) + " kHz";
    }

    private static String tick(int band) {
        double f = EqDesign.FREQS[band];
        return f < 1000 ? String.valueOf((int) f) : (int) (f / 1000) + "k";
    }

    private float x(double band) {
        float slot = (getWidth() - left()) / (float) gains.length;
        return left() + slot * ((float) band + 0.5f);
    }

    private float left() {
        return ui.dp(26);
    }

    private float y(double db) {
        float top = ui.dp(14), bottom = getHeight() - ui.dp(28);
        double v = Math.max(-12, Math.min(12, db));
        return (float) (top + (12 - v) / 24 * (bottom - top));
    }

    @Override protected void onDraw(Canvas g) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(ui.dp(10));
        for (int db = -10; db <= 10; db += 5) {
            paint.setColor(ui.color(R.color.line));
            paint.setStrokeWidth(ui.dp(db == 0 ? 1.5f : 0.75f));
            g.drawLine(left(), y(db), getWidth(), y(db), paint);
            paint.setColor(ui.color(R.color.muted));
            paint.setTextAlign(Paint.Align.RIGHT);
            g.drawText(db > 0 ? "+" + db : String.valueOf(db), left() - ui.dp(5), y(db) + ui.dp(3.5f), paint);
        }
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < gains.length; i++) {
            paint.setColor(ui.color(i == selected ? R.color.accent : R.color.muted));
            paint.setFakeBoldText(i == selected);
            g.drawText(tick(i), x(i), getHeight() - ui.dp(8), paint);
        }
        paint.setFakeBoldText(false);

        double[] db = EqDesign.response(gains, steps(CURVE_POINTS));
        path.rewind();
        for (int i = 0; i < db.length; i++) {
            float px = x(i * (gains.length - 1.0) / (db.length - 1)), py = y(db[i]);
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        int accent = ui.color(R.color.accent);
        area.set(path);
        area.lineTo(x(gains.length - 1), y(0));
        area.lineTo(x(0), y(0));
        area.close();
        paint.setColor(accent & 0x2EFFFFFF);
        g.drawPath(area, paint);
        // A thin stem ties each point to the zero line, so it reads as a slider.
        paint.setStrokeWidth(ui.dp(1.5f));
        paint.setColor(accent & 0x66FFFFFF);
        for (int i = 0; i < gains.length; i++) g.drawLine(x(i), y(0), x(i), y(gains[i]), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(ui.dp(2.5f));
        paint.setColor(accent);
        g.drawPath(path, paint);

        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < gains.length; i++) {
            float r = ui.dp(i == selected ? 9 : 6);
            paint.setColor(accent);
            g.drawCircle(x(i), y(gains[i]), r, paint);
            paint.setColor(ui.color(i == selected ? R.color.on_accent : R.color.card));
            g.drawCircle(x(i), y(gains[i]), r - ui.dp(i == selected ? 5 : 2.5f), paint);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float slot = (getWidth() - left()) / gains.length;
                int band = Math.max(0, Math.min(gains.length - 1, (int) ((e.getX() - left()) / slot)));
                selected = band;
                on.changed();
                // Only a grab near the point stops the page from scrolling.
                if (Math.abs(e.getY() - y(gains[band])) > ui.dp(28)) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                double zero = y(0), perDb = (y(-10) - zero) / 10;
                set(selected, Math.round((zero - e.getY()) / perDb));
                return true;
            }
            default:
                return true;
        }
    }

    void set(int band, double gain) {
        double v = Math.max(-EqDesign.MAX_GAIN, Math.min(EqDesign.MAX_GAIN, gain));
        if (gains[band] == v) return;
        gains[band] = v;
        invalidate();
        on.changed();
    }
}

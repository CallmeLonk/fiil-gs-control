package com.gscontrol.app.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import com.gscontrol.app.R;

/** An earbud inside a ring that shows its battery level. */
@SuppressLint("ViewConstructor")
final class RingView extends View {
    private static final int LOW = 20;

    private final Ui ui;
    private final Drawable art;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int level = -1;
    private boolean absent;

    RingView(Context c, Ui ui, int drawable) {
        super(c);
        this.ui = ui;
        art = c.getDrawable(drawable);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Level in percent, or below 0 when it is not known. */
    void show(int level, boolean absent) {
        this.level = level;
        this.absent = absent;
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        int side = Math.min(MeasureSpec.getSize(w), ui.dp(148));
        setMeasuredDimension(side, side);
    }

    @Override protected void onDraw(Canvas g) {
        float stroke = ui.dp(7), inset = stroke / 2 + ui.dp(1);
        box.set(inset, inset, getWidth() - inset, getHeight() - inset);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ui.color(R.color.stage));
        g.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() / 2f - stroke - ui.dp(5), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setColor(ui.color(R.color.line));
        g.drawOval(box, paint);
        if (level > 0) {
            paint.setColor(ui.color(level <= LOW ? R.color.danger : R.color.accent));
            g.drawArc(box, -90, 3.6f * level, false, paint);
        }
        int pad = Math.round(getWidth() * 0.185f);
        art.setBounds(pad, pad, getWidth() - pad, getHeight() - pad);
        art.setAlpha(absent ? 90 : 255);
        art.draw(g);
    }
}

package com.gscontrol.app.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import com.gscontrol.app.R;
import com.gscontrol.app.proto.EqDesign;

/** Small picture of the custom EQ. */
@SuppressLint("ViewConstructor")
final class MiniCurve extends View {
    private final Ui ui;
    private final double[] gains;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    MiniCurve(Context c, Ui ui, double[] gains) {
        super(c);
        this.ui = ui;
        this.gains = gains;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas g) {
        float pad = ui.dp(3), mid = getHeight() / 2f, scale = (mid - pad) / 12;
        paint.setStrokeWidth(ui.dp(1));
        paint.setColor(ui.color(R.color.line));
        g.drawLine(0, mid, getWidth(), mid, paint);
        double[] db = EqDesign.response(gains, EqView.steps(48));
        path.rewind();
        for (int i = 0; i < db.length; i++) {
            float x = pad + (getWidth() - 2 * pad) * i / (db.length - 1), y = mid - scale * (float) Math.max(-12, Math.min(12, db[i]));
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        paint.setStrokeWidth(ui.dp(2.2f));
        paint.setColor(ui.color(R.color.accent));
        g.drawPath(path, paint);
    }
}

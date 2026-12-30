package com.wu.runform;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;

import java.util.Locale;

/** Simple line chart over time (per step) for trend series, with an optional ideal band. */
public class TrendLineView extends View {

    private float[] data = new float[0];
    private float idealLo = Float.NaN, idealHi = Float.NaN;

    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path area = new Path();
    private float d;

    public TrendLineView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        grid.setColor(0xFF24334F);
        grid.setStrokeWidth(1 * d);
        band.setColor(0x26C8FF4D);
        fill.setColor(0x3335E0D0);
        fill.setStyle(Paint.Style.FILL);
        line.setColor(Ui.CYAN);
        line.setStrokeWidth(2.4f * d);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        dot.setColor(Ui.CYAN);
        txt.setColor(Ui.DIM);
        txt.setTextSize(10 * d);
        txt.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
    }

    public void setData(float[] v) {
        data = v == null ? new float[0] : v;
        invalidate();
    }

    public void setIdealBand(float lo, float hi) {
        idealLo = lo;
        idealHi = hi;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        float left = 38 * d, right = 8 * d, top = 10 * d, bottom = 18 * d;
        float plotW = w - left - right, plotH = h - top - bottom;
        float baseY = top + plotH;
        if (data.length < 2) {
            txt.setTextAlign(Paint.Align.CENTER);
            c.drawText("数据不足", w * 0.5f, h * 0.55f, txt);
            return;
        }
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (float v : data) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        if (!Float.isNaN(idealLo) && !Float.isNaN(idealHi)) {
            if (idealHi - idealLo < (max - min)) {
                // keep data readable; band may clip. Do not stretch the axis.
            }
        }
        float rng = max - min;
        if (rng < 1e-3f) rng = 1f;
        min -= rng * 0.18f;
        max += rng * 0.18f;
        if (max - min < 2f) {
            float mid = (max + min) * 0.5f;
            min = mid - 1f;
            max = mid + 1f;
        }

        // grid + y labels
        txt.setTextAlign(Paint.Align.RIGHT);
        for (int k = 0; k <= 2; k++) {
            float vv = min + (max - min) * k / 2f;
            float y = baseY - plotH * k / 2f;
            c.drawLine(left, y, w - right, y, grid);
            c.drawText(String.format(Locale.CHINA, "%.1f", vv), left - 4 * d, y + 3.5f * d, txt);
            txt.setColor(Ui.DIM);
        }
        // ideal band
        if (!Float.isNaN(idealLo) && !Float.isNaN(idealHi)) {
            float y1 = yFor(idealHi, min, max, plotH, baseY);
            float y2 = yFor(idealLo, min, max, plotH, baseY);
            float t = Math.max(top, Math.min(y1, y2));
            float b = Math.min(baseY, Math.max(y1, y2));
            if (b > t) c.drawRect(left, t, w - right, b, band);
        }

        int n = data.length;
        float step = plotW / (n - 1);
        path.reset();
        area.reset();
        for (int i = 0; i < n; i++) {
            float x = left + step * i;
            float y = yFor(data[i], min, max, plotH, baseY);
            if (i == 0) {
                path.moveTo(x, y);
                area.moveTo(x, baseY);
                area.lineTo(x, y);
            } else {
                path.lineTo(x, y);
                area.lineTo(x, y);
            }
        }
        area.lineTo(left + step * (n - 1), baseY);
        area.close();
        c.drawPath(area, fill);
        c.drawPath(path, line);
        // dots for sparse series
        if (n <= 24) {
            for (int i = 0; i < n; i++) {
                float x = left + step * i;
                float y = yFor(data[i], min, max, plotH, baseY);
                c.drawCircle(x, y, 2.6f * d, dot);
            }
        }
        // x labels
        txt.setTextAlign(Paint.Align.LEFT);
        c.drawText("起始", left, h - 3 * d, txt);
        txt.setTextAlign(Paint.Align.RIGHT);
        c.drawText("结束", w - right, h - 3 * d, txt);
    }

    private static float yFor(float v, float min, float max, float plotH, float baseY) {
        return baseY - plotH * (v - min) / (max - min);
    }
}

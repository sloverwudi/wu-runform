package com.wu.runform;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.Locale;

/** Bar chart of step intervals (ms): lime = inside the ideal 320–355 ms band, amber/red = off. */
public class StepBarChartView extends View {

    private float[] data = new float[0];
    private static final float IDEAL_LO = 320f, IDEAL_HI = 355f;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float d;

    public StepBarChartView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        track.setColor(0xFF1A2740);
        band.setColor(0x33C8FF4D);
        txt.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        txt.setTextSize(10 * d);
        txt.setColor(Ui.DIM);
        grid.setColor(0xFF24334F);
        grid.setStrokeWidth(1 * d);
    }

    public void setData(float[] v) {
        data = v == null ? new float[0] : v;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        float left = 34 * d, right = 6 * d, top = 18 * d, bottom = 20 * d;
        float plotW = w - left - right;
        float plotH = h - top - bottom;
        float baseY = top + plotH;

        if (data.length == 0) {
            txt.setTextAlign(Paint.Align.CENTER);
            c.drawText("步数不足，无法统计", w * 0.5f, h * 0.55f, txt);
            return;
        }
        float max = 400f, sum = 0;
        for (float v : data) {
            max = Math.max(max, v);
            sum += v;
        }
        max = (float) Math.ceil(max * 1.12f / 50f) * 50f;
        float min = 0f;

        // y grid
        txt.setTextAlign(Paint.Align.RIGHT);
        for (int k = 0; k <= 2; k++) {
            float vv = min + (max - min) * k / 2f;
            float y = baseY - plotH * k / 2f;
            c.drawLine(left, y, w - right, y, grid);
            c.drawText(String.valueOf(Math.round(vv)), left - 4 * d, y + 3.5f * d, txt);
        }

        // ideal band
        float yLo = baseY - plotH * (IDEAL_HI - min) / (max - min);
        float yHi = baseY - plotH * (IDEAL_LO - min) / (max - min);
        c.drawRect(left, yLo, w - right, yHi, band);
        txt.setTextAlign(Paint.Align.LEFT);
        txt.setColor(0xFF9DBE4A);
        c.drawText("理想区间 320–355ms", left + 2 * d, 11 * d, txt);
        txt.setColor(Ui.DIM);

        // bars
        int n = data.length;
        float slot = plotW / n;
        float bw = Math.max(1.5f * d, Math.min(16 * d, slot * 0.62f));
        for (int i = 0; i < n; i++) {
            float v = Math.max(max * 0.015f, data[i]);
            float bh = plotH * (v - min) / (max - min);
            float cx = left + slot * (i + 0.5f);
            rect.set(cx - bw * 0.5f, baseY - bh, cx + bw * 0.5f, baseY);
            int col;
            if (data[i] >= IDEAL_LO && data[i] <= IDEAL_HI) col = Ui.LIME;
            else if (data[i] >= IDEAL_LO * 0.85f && data[i] <= IDEAL_HI * 1.18f) col = Ui.AMBER;
            else col = Ui.RED;
            bar.setColor(col);
            c.drawRoundRect(rect, bw * 0.35f, bw * 0.35f, bar);
        }
        // baseline
        c.drawLine(left, baseY, w - right, baseY, grid);

        // x labels: step index at ~5 positions
        txt.setTextAlign(Paint.Align.CENTER);
        int step = Math.max(1, n / 5);
        for (int i = 0; i < n; i += step) {
            float cx = left + slot * (i + 0.5f);
            c.drawText(String.valueOf(i + 1), cx, baseY + 13 * d, txt);
        }
        // average tick text at right top
        float avg = sum / n;
        txt.setTextAlign(Paint.Align.RIGHT);
        txt.setColor(Ui.SUB);
        c.drawText(String.format(Locale.CHINA, "平均 %.0f ms", avg), w - right, 11 * d, txt);
        txt.setColor(Ui.DIM);
    }
}

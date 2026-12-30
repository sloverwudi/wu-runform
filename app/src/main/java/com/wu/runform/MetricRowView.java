package com.wu.runform;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** One metric: label + status chip, big value + reference text, gauge bar with ideal zone, note. */
public class MetricRowView extends LinearLayout {

    private TextView tvLabel, tvChip, tvValue, tvUnit, tvRef, tvNote;
    private GaugeBar bar;

    public MetricRowView(Context c) {
        super(c);
        setOrientation(VERTICAL);
        int pad = Ui.dp(c, 0);

        LinearLayout row1 = new LinearLayout(c);
        row1.setOrientation(HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        tvLabel = Ui.tv(c, "", 14, Ui.TEXT, true);
        row1.addView(tvLabel, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        tvChip = Ui.tv(c, "", 10.5f, Ui.LIME, true);
        tvChip.setPadding(Ui.dp(c, 8), Ui.dp(c, 3), Ui.dp(c, 8), Ui.dp(c, 3));
        row1.addView(tvChip);
        addView(row1, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout row2 = new LinearLayout(c);
        row2.setOrientation(HORIZONTAL);
        row2.setGravity(Gravity.BOTTOM);
        LayoutParams r2lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = Ui.dp(c, 6);
        row2.setLayoutParams(r2lp);
        tvValue = Ui.tv(c, "", 30, Ui.TEXT, true);
        row2.addView(tvValue);
        tvUnit = Ui.tv(c, "", 13, Ui.SUB, false);
        LayoutParams ulp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        ulp.leftMargin = Ui.dp(c, 4);
        ulp.bottomMargin = Ui.dp(c, 5);
        row2.addView(tvUnit, ulp);
        View sp = new View(c);
        row2.addView(sp, new LayoutParams(0, 1, 1f));
        tvRef = Ui.tv(c, "", 11, Ui.SUB, false);
        tvRef.setGravity(Gravity.END);
        LayoutParams rlp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = Ui.dp(c, 6);
        row2.addView(tvRef, rlp);
        addView(row2);

        bar = new GaugeBar(c);
        LayoutParams blp = new LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(c, 30));
        blp.topMargin = Ui.dp(c, 4);
        addView(bar, blp);

        tvNote = Ui.tv(c, "", 11, Ui.DIM, false);
        tvNote.setLineSpacing(Ui.dp(c, 1), 1f);
        LayoutParams nlp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(c, 2);
        addView(tvNote, nlp);
    }

    public void bind(Report.Metric m) {
        tvLabel.setText(m.label);
        int col = Ui.statusColor(m.status);
        tvChip.setText(Ui.statusText(m.status));
        tvChip.setTextColor(col);
        tvChip.setBackground(Ui.round((col & 0x00FFFFFF) | 0x22000000, Ui.dp(getContext(), 10)));
        tvValue.setText(m.valueText == null ? "--" : m.valueText);
        tvValue.setTextColor(m.status == 0 ? Ui.TEXT : (m.status == 1 ? Ui.AMBER : Ui.RED));
        tvUnit.setText(m.unit == null ? "" : m.unit);
        tvRef.setText(m.refText == null ? "" : m.refText);
        tvNote.setText(m.note == null ? "" : m.note);
        tvNote.setVisibility(m.note == null || m.note.isEmpty() ? GONE : VISIBLE);
        boolean showBar = m.gauge && m.gaugeMax > m.gaugeMin;
        bar.setVisibility(showBar ? VISIBLE : GONE);
        if (showBar) bar.setData(m.value, m.gaugeMin, m.gaugeMax, m.idealLo, m.idealHi, col);
    }

    /** Horizontal gauge: dark track, lime ideal zone, coloured value dot. */
    static class GaugeBar extends View {
        private float value, min, max, idealLo, idealHi;
        private int color = Ui.LIME;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ideal = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float d;

        GaugeBar(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            track.setColor(0xFF24334F);
            track.setStyle(Paint.Style.FILL);
            ideal.setColor(0x66C8FF4D);
            ideal.setStyle(Paint.Style.FILL);
            marker.setStyle(Paint.Style.FILL);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(1.6f * d);
            ring.setColor(0xFFFFFFFF);
            txt.setColor(Ui.DIM);
            txt.setTextSize(9.5f * d);
            txt.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));
        }

        void setData(float v, float mn, float mx, float lo, float hi, int col) {
            value = v;
            min = mn;
            max = mx;
            idealLo = lo;
            idealHi = hi;
            color = col;
            invalidate();
        }

        private float x(float v) {
            float w = getWidth() - 10 * d;
            float t = (v - min) / (max - min);
            t = Math.max(0f, Math.min(1f, t));
            return 5 * d + t * w;
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float cy = getHeight() * 0.42f;
            float left = 5 * d, right = getWidth() - 5 * d;
            float th = 3 * d;
            rect.set(left, cy - th, right, cy + th);
            c.drawRoundRect(rect, th, th, track);
            if (idealHi > idealLo) {
                float x1 = x(idealLo), x2 = x(idealHi);
                rect.set(x1, cy - th - 1 * d, x2, cy + th + 1 * d);
                c.drawRoundRect(rect, th, th, ideal);
            }
            float vx = x(value);
            marker.setColor(color);
            c.drawCircle(vx, cy, 6.5f * d, marker);
            c.drawCircle(vx, cy, 3.2f * d, ring);

            txt.setTextAlign(Paint.Align.LEFT);
            c.drawText(fmt(min), left, getHeight() - 2 * d, txt);
            txt.setTextAlign(Paint.Align.RIGHT);
            c.drawText(fmt(max), right, getHeight() - 2 * d, txt);
            txt.setTextAlign(Paint.Align.CENTER);
            if (idealHi > idealLo) {
                float mid = (x(idealLo) + x(idealHi)) * 0.5f;
                if (mid > left + 26 * d && mid < right - 26 * d) drawIdealLabel(c, mid, getHeight() - 2 * d);
            }
        }

        private void drawIdealLabel(Canvas c, float x, float y) {
            txt.setTextAlign(Paint.Align.CENTER);
            txt.setColor(0xFF9DBE4A);
            c.drawText("理想", x, y, txt);
            txt.setColor(Ui.DIM);
        }

        private static String fmt(float v) {
            if (Math.abs(v - Math.round(v)) < 0.05f) return String.valueOf(Math.round(v));
            return String.format(java.util.Locale.CHINA, "%.1f", v);
        }
    }
}

package com.wu.runform;

import android.app.Activity;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Full running-form report: score ring, radar, metrics, rhythm bars, trend line, key frames, advice. */
public class ReportActivity extends Activity {

    private Report r;
    private List<byte[]> jpegs;
    private List<PoseFrame> frames;
    private LinearLayout col;
    private boolean saving = false;

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        r = ReportBus.report;
        jpegs = ReportBus.jpegs;
        frames = ReportBus.frames;
        if (r == null || !r.ok) {
            finish();
            return;
        }
        setContentView(buildUi());
    }

    private View buildUi() {
        final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
        final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setClipToPadding(false);

        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Ui.BG);
        col.setPadding(dp(16), dp(10), dp(16), dp(24));

        // ---------- top bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.tv(this, "← 重新测试", 13, Ui.LIME, true);
        back.setPadding(dp(4), dp(8), dp(12), dp(8));
        back.setOnClickListener(v -> finish());
        topBar.addView(back);
        View sp0 = new View(this);
        topBar.addView(sp0, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView title = Ui.tv(this, "跑姿分析报告", 20, Ui.TEXT, true);
        topBar.addView(title);
        col.addView(topBar);

        // ---------- chips
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, WRAP);
        clp.topMargin = dp(2);
        chips.addView(makeInfoChip(r.mode == RunMetrics.MODE_SIDE ? "侧面机位" : "正面机位", Ui.CYAN));
        chips.addView(makeInfoChip(String.format(Locale.CHINA, "时长 %.1f 秒", r.durationMs / 1000f), Ui.SUB));
        chips.addView(makeInfoChip(r.stepCount + " 步", Ui.SUB));
        chips.addView(makeInfoChip(String.format(Locale.CHINA, "步频 %.0f spm", r.cadenceSpm), Ui.SUB));
        col.addView(chips, clp);

        // ---------- score card
        int scoreColor = r.score >= 85 ? Ui.LIME : r.score >= 76 ? Ui.CYAN : r.score >= 60 ? Ui.AMBER : Ui.RED;
        LinearLayout scoreCard = new LinearLayout(this);
        scoreCard.setOrientation(LinearLayout.HORIZONTAL);
        scoreCard.setGravity(Gravity.CENTER_VERTICAL);
        scoreCard.setBackground(Ui.round(Ui.CARD, dp(18), Ui.LINE, 1));
        scoreCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(MATCH, WRAP);
        sclp.topMargin = dp(10);
        col.addView(scoreCard, sclp);

        ScoreRingView ring = new ScoreRingView(this);
        ring.setData(r.score, r.grade, scoreColor);
        scoreCard.addView(ring, new LinearLayout.LayoutParams(dp(128), dp(128)));

        LinearLayout scoreTxt = new LinearLayout(this);
        scoreTxt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        stlp.leftMargin = dp(12);
        scoreCard.addView(scoreTxt, stlp);
        TextView gradeTv = Ui.tv(this, "等级：" + r.grade, 17, scoreColor, true);
        scoreTxt.addView(gradeTv);
        TextView sumTv = Ui.tv(this, r.summary == null ? "" : r.summary, 12.5f, Ui.SUB, false);
        sumTv.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams smlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        smlp.topMargin = dp(6);
        scoreTxt.addView(sumTv, smlp);

        // ---------- radar card
        if (r.dimNames != null && r.dimNames.length >= 3) {
            LinearLayout radarCard = addCard("六维评分", "各维度 0–100 分；亮圈为良好线 76 分");
            RadarChartView radar = new RadarChartView(this);
            radar.setData(r.dimNames, r.dimScores);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, dp(292));
            rlp.topMargin = dp(4);
            radarCard.addView(radar, rlp);
        }

        // ---------- metrics card
        LinearLayout mCard = addCard("关键指标", "状态按训练参考区间判定：良好 / 注意 / 需改善");
        View divider = new View(this);
        divider.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, dp(1));
        dlp.topMargin = dp(10);
        mCard.addView(divider, dlp);
        for (int i = 0; i < r.metrics.size(); i++) {
            Report.Metric m = r.metrics.get(i);
            MetricRowView row = new MetricRowView(this);
            row.bind(m);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(MATCH, WRAP);
            rowLp.topMargin = dp(12);
            mCard.addView(row, rowLp);
            if (i < r.metrics.size() - 1) {
                View d2 = new View(this);
                d2.setBackgroundColor(0xFF1B2942);
                LinearLayout.LayoutParams d2lp = new LinearLayout.LayoutParams(MATCH, dp(1));
                d2lp.topMargin = dp(12);
                mCard.addView(d2, d2lp);
            }
        }

        // ---------- rhythm (step intervals)
        LinearLayout rhythmCard = addCard("每步节奏（步间隔）", "每根柱 = 相邻两步之间的时间；绿色区间 320–355 ms 约对应 170–185 步/分");
        StepBarChartView bars = new StepBarChartView(this);
        bars.setData(r.stepIntervalsMs);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(MATCH, dp(168));
        blp.topMargin = dp(10);
        rhythmCard.addView(bars, blp);

        // ---------- trend
        LinearLayout trendCard = addCard(r.trendTitle == null || r.trendTitle.isEmpty() ? "趋势变化" : r.trendTitle,
                "按触地步伐顺序排列；绿色带为理想区间");
        TrendLineView line = new TrendLineView(this);
        line.setData(r.trendSeries);
        if (r.mode == RunMetrics.MODE_SIDE) line.setIdealBand(5f, 12f);
        else line.setIdealBand(0f, 4f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MATCH, dp(140));
        tlp.topMargin = dp(10);
        trendCard.addView(line, tlp);

        // ---------- key frames
        int kfN = Math.min(r.keyFrames.length, r.keyCaptions.length);
        if (kfN > 0) {
            LinearLayout kfCard = addCard("关键帧", "触地瞬间与最大抬腿时的姿态（骨架为识别结果）");
            LinearLayout kfRow = new LinearLayout(this);
            kfRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams kflp = new LinearLayout.LayoutParams(MATCH, WRAP);
            kflp.topMargin = dp(10);
            kfCard.addView(kfRow, kflp);
            for (int i = 0; i < kfN; i++) {
                int idx = r.keyFrames[i];
                Bitmap b = null;
                if (jpegs != null && idx >= 0 && idx < jpegs.size()) {
                    byte[] jpg = jpegs.get(idx);
                    if (jpg != null && jpg.length > 0) {
                        b = BitmapFactory.decodeByteArray(jpg, 0, jpg.length);
                    }
                }
                PoseFrame pf = null;
                if (frames != null && idx >= 0 && idx < frames.size()) pf = frames.get(idx);

                LinearLayout item = new LinearLayout(this);
                item.setOrientation(LinearLayout.VERTICAL);
                KeyframeView kv = new KeyframeView(this);
                kv.setData(b, pf, "");
                item.addView(kv, new LinearLayout.LayoutParams(MATCH, dp(118)));
                TextView cap = Ui.tv(this, r.keyCaptions[i], 10.5f, Ui.SUB, false);
                cap.setGravity(Gravity.CENTER);
                cap.setMaxLines(2);
                LinearLayout.LayoutParams caplp = new LinearLayout.LayoutParams(MATCH, WRAP);
                caplp.topMargin = dp(5);
                item.addView(cap, caplp);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, WRAP, 1f);
                if (i > 0) ilp.leftMargin = dp(8);
                kfRow.addView(item, ilp);
            }
        }

        // ---------- advice
        LinearLayout adviceCard = addCard("改进建议", null);
        int num = 1;
        boolean hasDisclaimer = false;
        for (String a : r.advice) {
            if (a == null || a.isEmpty()) continue;
            if (a.startsWith("以上为单摄像头")) {
                hasDisclaimer = true;
                continue;
            }
            SpannableStringBuilder sb = new SpannableStringBuilder();
            String prefix = String.format(Locale.CHINA, "%02d  ", num++);
            sb.append(prefix);
            sb.setSpan(new ForegroundColorSpan(Ui.LIME), 0, prefix.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, prefix.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(a);
            TextView tv = Ui.tv(this, "", 13, Ui.TEXT, false);
            tv.setText(sb);
            tv.setLineSpacing(dp(3), 1f);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(MATCH, WRAP);
            alp.topMargin = dp(10);
            adviceCard.addView(tv, alp);
        }
        if (num == 1) {
            TextView tv = Ui.tv(this, "暂无明显需要改进的项目，保持当前跑姿。", 13, Ui.SUB, false);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(MATCH, WRAP);
            alp.topMargin = dp(8);
            adviceCard.addView(tv, alp);
        }

        // ---------- disclaimer
        TextView disclaimer = Ui.tv(this, "以上为单摄像头 2D 估算，仅供训练参考，非医疗诊断；如有疼痛请咨询专业人士。", 10.5f, Ui.DIM, false);
        disclaimer.setGravity(Gravity.CENTER);
        disclaimer.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams dislp = new LinearLayout.LayoutParams(MATCH, WRAP);
        dislp.topMargin = dp(14);
        dislp.leftMargin = dp(6);
        dislp.rightMargin = dp(6);
        col.addView(disclaimer, dislp);

        // ---------- bottom buttons
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        btnLp.topMargin = dp(14);
        TextView again = Ui.tv(this, "重新测试", 15, Ui.ON_LIME, true);
        again.setGravity(Gravity.CENTER);
        again.setBackground(Ui.round(Ui.LIME, dp(26)));
        again.setOnClickListener(v -> finish());
        TextView save = Ui.tv(this, "保存报告图片", 15, Ui.TEXT, true);
        save.setGravity(Gravity.CENTER);
        save.setBackground(Ui.round(Ui.CARD2, dp(26), Ui.LINE, 1));
        save.setOnClickListener(v -> saveReportImage());
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(50), 1f);
        l1.rightMargin = dp(5);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, dp(50), 1f);
        l2.leftMargin = dp(5);
        btns.addView(again, l1);
        btns.addView(save, l2);
        col.addView(btns, btnLp);

        scroll.addView(col, new ScrollView.LayoutParams(MATCH, WRAP));
        root.addView(scroll, new FrameLayout.LayoutParams(MATCH, MATCH));
        return root;
    }

    private TextView makeInfoChip(String s, int color) {
        TextView t = Ui.tv(this, s, 11, color, true);
        t.setBackground(Ui.round(Ui.CARD, dp(12), Ui.LINE, 1));
        t.setPadding(dp(10), dp(5), dp(10), dp(5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private LinearLayout addCard(String title, String subtitle) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.CARD, dp(18), Ui.LINE, 1));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        col.addView(card, lp);
        if (title != null) card.addView(Ui.tv(this, title, 15, Ui.TEXT, true));
        if (subtitle != null) {
            TextView s = Ui.tv(this, subtitle, 11, Ui.SUB, false);
            s.setLineSpacing(dp(1), 1f);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(4);
            card.addView(s, slp);
        }
        return card;
    }

    // ===================================================================================== save as image
    private void saveReportImage() {
        if (saving || col == null) return;
        saving = true;
        Toast.makeText(this, "正在生成报告图片…", Toast.LENGTH_SHORT).show();
        // Draw the whole content column (unclipped by scroll) into a tall bitmap on the UI thread.
        final int w = col.getWidth();
        final int h = col.getHeight();
        if (w <= 0 || h <= 0) {
            saving = false;
            return;
        }
        Bitmap sheet;
        try {
            sheet = Bitmap.createBitmap(w, h + dp(24), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(sheet);
            c.drawColor(Ui.BG);
            c.translate(0, dp(12));
            col.draw(c);
        } catch (Throwable t) {
            saving = false;
            Toast.makeText(this, "生成图片失败：" + t.getMessage(), Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            String name = "RunForm_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(new Date()) + ".png";
            String msg;
            boolean ok = false;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                    v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                    v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/RunForm");
                    Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                    if (uri != null) {
                        try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                            ok = os != null && sheet.compress(Bitmap.CompressFormat.PNG, 100, os);
                        }
                    }
                    msg = ok ? "已保存到相册 Pictures/RunForm/" + name : "保存失败";
                } else {
                    File dir = new File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "RunForm");
                    if (!dir.exists()) dir.mkdirs();
                    File f = new File(dir, name);
                    try (FileOutputStream fos = new FileOutputStream(f)) {
                        ok = sheet.compress(Bitmap.CompressFormat.PNG, 100, fos);
                    }
                    msg = ok ? "已保存：" + f.getAbsolutePath() : "保存失败";
                }
            } catch (Throwable t) {
                msg = "保存失败：" + t.getMessage();
                ok = false;
            }
            final boolean done = ok;
            final String fm = msg;
            runOnUiThread(() -> {
                saving = false;
                Toast.makeText(ReportActivity.this, done ? fm : fm, Toast.LENGTH_LONG).show();
            });
        }, "save-report").start();
    }
}

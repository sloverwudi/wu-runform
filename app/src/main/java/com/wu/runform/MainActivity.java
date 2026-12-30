package com.wu.runform;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Camera capture screen: live pose overlay, countdown, timed recording and analysis entry. */
public class MainActivity extends Activity implements LifecycleOwner {

    private static final String TAG = "RunForm";
    private static final int REQ_CAMERA = 2001;
    private final LifecycleRegistry lifecycleRegistry = new LifecycleRegistry(this);

    @NonNull
    @Override
    public Lifecycle getLifecycle() {
        return lifecycleRegistry;
    }

    // ---- views
    private PreviewView previewView;
    private SkeletonOverlayView overlay;
    private StageLayout stage;
    private TextView tvStatus, tvGuide, tvCountdown, tvStart, tvHint;
    private TextView tvLiveCad, tvLiveLean, tvLiveSteps, tvLiveLabel2;
    private TextView chipSide, chipFront, chipDur10, chipDur20;
    private ProgressBar progress;

    // ---- state
    private int mode = RunMetrics.MODE_SIDE;
    private int durationSec = 10;
    private boolean recording = false;
    private boolean analyzing = false;
    private boolean cameraReady = false;
    private boolean trackerReady = false;
    private long recStartUptime = 0;
    private int countdown = 0;

    private PoseTracker poseTracker;
    private ExecutorService camExec;
    private ExecutorService metricsExec;
    private final ConcurrentHashMap<Long, Bitmap> pending = new ConcurrentHashMap<>();
    private final Object frameLock = new Object();
    private final ArrayList<PoseFrame> frames = new ArrayList<>();
    private final ArrayList<byte[]> jpegs = new ArrayList<>();
    private volatile PoseFrame lastPose;
    private volatile long lastPoseSeenAt = 0;
    private long lastLiveAnalyze = 0;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // ===================================================================================== lifecycle
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildUi();
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            initAll();
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                initAll();
            } else {
                tvStatus.setText("需要相机权限");
                new AlertDialog.Builder(this)
                        .setTitle("需要相机权限")
                        .setMessage("跑姿分析需要使用摄像头拍摄并识别动作，全部在本机处理，不会上传。请授予相机权限。")
                        .setPositiveButton("重新授权", (d, w) -> requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA))
                        .setNegativeButton("关闭", (d, w) -> finish())
                        .show();
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START);
    }

    @Override
    protected void onResume() {
        super.onResume();
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME);
    }

    @Override
    protected void onPause() {
        super.onPause();
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP);
        if (recording) endRecording();
    }

    @Override
    protected void onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY);
        ui.removeCallbacksAndMessages(null);
        if (poseTracker != null) poseTracker.close();
        if (camExec != null) camExec.shutdownNow();
        if (metricsExec != null) metricsExec.shutdownNow();
        super.onDestroy();
    }

    // ===================================================================================== UI
    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private void buildUi() {
        final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
        final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Ui.BG);

        // ---------- top bar
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(16), dp(10), dp(16), dp(4));
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.addView(Ui.tv(this, "跑姿分析", 20, Ui.TEXT, true));
        TextView sub = Ui.tv(this, "单摄像头 · AI 骨骼识别 · 本地分析", 10.5f, Ui.SUB, false);
        LinearLayout.LayoutParams subLp = Ui.lp(WRAP, WRAP);
        subLp.topMargin = dp(3);
        titleBox.addView(sub, subLp);
        top.addView(titleBox, new LinearLayout.LayoutParams(0, WRAP, 1f));

        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setBackground(Ui.round(Ui.CARD, dp(20)));
        pill.setPadding(dp(3), dp(3), dp(3), dp(3));
        chipSide = makeChip("侧面", dp(54), dp(30));
        chipFront = makeChip("正面", dp(54), dp(30));
        pill.addView(chipSide);
        pill.addView(chipFront);
        top.addView(pill);
        col.addView(top);

        // ---------- stage with preview + overlay + HUD
        stage = new StageLayout(this);
        previewView = new PreviewView(this);
        previewView.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        previewView.setBackgroundColor(0xFF050A12);
        stage.addView(previewView, new FrameLayout.LayoutParams(MATCH, MATCH));
        overlay = new SkeletonOverlayView(this);
        stage.addView(overlay, new FrameLayout.LayoutParams(MATCH, MATCH));
        stage.setStageChildren(previewView, overlay);

        tvStatus = Ui.tv(this, "正在初始化…", 12, Ui.TEXT, true);
        tvStatus.setBackground(Ui.round(0xCC0E1626, dp(16), Ui.LINE, dp(1)));
        tvStatus.setPadding(dp(12), dp(6), dp(12), dp(6));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.START);
        slp.setMargins(dp(12), dp(12), dp(12), 0);
        stage.addView(tvStatus, slp);

        // live HUD panel
        LinearLayout livePanel = new LinearLayout(this);
        livePanel.setOrientation(LinearLayout.HORIZONTAL);
        livePanel.setBackground(Ui.round(0xCC0E1626, dp(14), Ui.LINE, dp(1)));
        livePanel.setPadding(dp(8), dp(9), dp(8), dp(9));
        tvLiveCad = addLiveCol(livePanel, "步频", "spm", null);
        tvLiveLean = addLiveCol(livePanel, "前倾", "°", new TextViewSetter() {
            @Override
            public void set(TextView label) {
                tvLiveLabel2 = label;
            }
        });
        tvLiveSteps = addLiveCol(livePanel, "步数", "步", null);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM);
        plp.setMargins(dp(12), 0, dp(12), dp(16));
        stage.addView(livePanel, plp);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(ColorStateList.valueOf(Ui.LIME));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
        progress.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams prlp = new FrameLayout.LayoutParams(MATCH, dp(3), Gravity.BOTTOM);
        stage.addView(progress, prlp);

        tvCountdown = Ui.tv(this, "", 92, Ui.LIME, true);
        tvCountdown.setGravity(Gravity.CENTER);
        tvCountdown.setShadowLayer(dp(14), 0, dp(2), 0xCC000000);
        tvCountdown.setVisibility(View.GONE);
        stage.addView(tvCountdown, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER));

        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(MATCH, 0, 1f);
        col.addView(stage, stageLp);

        // ---------- bottom controls
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dp(16), dp(6), dp(16), dp(12));

        tvGuide = Ui.tv(this, guideText(), 12, Ui.SUB, false);
        tvGuide.setLineSpacing(dp(2), 1f);
        bottom.addView(tvGuide);

        LinearLayout durRow = new LinearLayout(this);
        durRow.setOrientation(LinearLayout.HORIZONTAL);
        durRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams durLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        durLp.topMargin = dp(8);
        TextView durLabel = Ui.tv(this, "分析时长", 12, Ui.SUB, false);
        durRow.addView(durLabel);
        chipDur10 = makeChip("10 秒", dp(58), dp(30));
        chipDur20 = makeChip("20 秒", dp(58), dp(30));
        LinearLayout.LayoutParams c1 = Ui.lp(dp(58), dp(30));
        c1.leftMargin = dp(10);
        durRow.addView(chipDur10, c1);
        LinearLayout.LayoutParams c2 = Ui.lp(dp(58), dp(30));
        c2.leftMargin = dp(8);
        durRow.addView(chipDur20, c2);
        bottom.addView(durRow, durLp);

        tvStart = Ui.tv(this, startLabel(), 17, Ui.ON_LIME, true);
        tvStart.setGravity(Gravity.CENTER);
        tvStart.setBackground(Ui.round(Ui.LIME, dp(28)));
        LinearLayout.LayoutParams startLp = new LinearLayout.LayoutParams(MATCH, dp(54));
        startLp.topMargin = dp(10);
        bottom.addView(tvStart, startLp);

        tvHint = Ui.tv(this, "全程本地处理，视频不会上传 · 请保持匀速跑动", 10.5f, Ui.DIM, false);
        tvHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        hintLp.topMargin = dp(7);
        bottom.addView(tvHint, hintLp);
        col.addView(bottom, new LinearLayout.LayoutParams(MATCH, WRAP));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.addView(col, new FrameLayout.LayoutParams(MATCH, MATCH));
        setContentView(root);

        // listeners
        chipSide.setOnClickListener(v -> setMode(RunMetrics.MODE_SIDE));
        chipFront.setOnClickListener(v -> setMode(RunMetrics.MODE_FRONT));
        chipDur10.setOnClickListener(v -> setDuration(10));
        chipDur20.setOnClickListener(v -> setDuration(20));
        tvStart.setOnClickListener(v -> onStartClicked());

        styleChips();
        resetLiveHud();
    }

    private interface TextViewSetter {
        void set(TextView t);
    }

    private TextView addLiveCol(LinearLayout parent, String label, String unit, TextViewSetter labelOut) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(6), 0, dp(6), 0);
        TextView lb = Ui.tv(this, label, 11, Ui.SUB, false);
        if (labelOut != null) labelOut.set(lb);
        col.addView(lb);
        LinearLayout valRow = new LinearLayout(this);
        valRow.setOrientation(LinearLayout.HORIZONTAL);
        valRow.setGravity(Gravity.BOTTOM);
        TextView val = Ui.tv(this, "--", 23, Ui.TEXT, true);
        valRow.addView(val);
        if (unit != null && !unit.isEmpty()) {
            TextView un = Ui.tv(this, unit, 10.5f, Ui.SUB, false);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            ulp.leftMargin = dp(3);
            ulp.bottomMargin = dp(2);
            valRow.addView(un, ulp);
        }
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = dp(3);
        col.addView(valRow, vlp);
        parent.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return val;
    }

    private TextView makeChip(String text, int w, int h) {
        TextView t = Ui.tv(this, text, 12.5f, Ui.SUB, true);
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(w, h));
        return t;
    }

    private void styleChip(TextView t, boolean selected) {
        if (selected) {
            t.setBackground(Ui.round(Ui.LIME, dp(16)));
            t.setTextColor(Ui.ON_LIME);
        } else {
            t.setBackground(Ui.round(0x00000000, dp(16), Ui.LINE, 1));
            t.setTextColor(Ui.SUB);
        }
    }

    private void styleChips() {
        styleChip(chipSide, mode == RunMetrics.MODE_SIDE);
        styleChip(chipFront, mode == RunMetrics.MODE_FRONT);
        styleChip(chipDur10, durationSec == 10);
        styleChip(chipDur20, durationSec == 20);
        if (tvStart != null && !recording && !analyzing) tvStart.setText(startLabel());
    }

    private String startLabel() {
        return "开始分析（" + durationSec + " 秒）";
    }

    private String guideText() {
        if (mode == RunMetrics.MODE_SIDE) {
            return "侧面机位：手机放在身体正侧方约 3–4 米、与髃同高；原地跑或跑步机上跑，头顶到脚全程入框";
        }
        return "正面机位：手机放在正前方约 2.5–4 米、与髃同高；原地跑或跑步机上跑，头顶到脚全程入框";
    }

    private void setMode(int m) {
        if (recording || analyzing || mode == m) return;
        mode = m;
        tvGuide.setText(guideText());
        if (tvLiveLabel2 != null) tvLiveLabel2.setText(m == RunMetrics.MODE_SIDE ? "前倾" : "侧倾");
        resetLiveHud();
        styleChips();
    }

    private void setDuration(int s) {
        if (recording || analyzing || durationSec == s) return;
        durationSec = s;
        styleChips();
    }

    private void resetLiveHud() {
        tvLiveCad.setText("--");
        tvLiveLean.setText("--");
        tvLiveSteps.setText("--");
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ===================================================================================== camera + pose
    private final PoseTracker.Listener poseListener = new PoseTracker.Listener() {
        @Override
        public void onPose(PoseLandmarkerResult result, long tsMs) {
            handlePose(result, tsMs);
        }

        @Override
        public void onTrackerError(String msg) {
            ui.post(() -> {
                if (tvStatus != null) tvStatus.setText("识别异常：" + msg);
            });
        }
    };

    private void initAll() {
        if (poseTracker != null) return;
        tvStatus.setText("正在加载姿态模型…");
        camExec = Executors.newSingleThreadExecutor();
        metricsExec = Executors.newSingleThreadExecutor();
        final PoseTracker pt = new PoseTracker();
        poseTracker = pt;
        new Thread(() -> {
            final boolean ok = pt.init(getApplicationContext(), poseListener);
            ui.post(() -> {
                if (ok) {
                    trackerReady = true;
                    tvStatus.setText("相机启动中…");
                    startCamera();
                } else {
                    tvStatus.setText("姿态模型初始化失败");
                    toast("姿态模型初始化失败，请重启应用");
                }
            });
        }, "pose-init").start();
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider cp = future.get();
                Preview preview = new Preview.Builder().build();
                ImageAnalysis ia = new ImageAnalysis.Builder()
                        .setTargetResolution(new Size(480, 640))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                ia.setAnalyzer(camExec, this::analyzeFrame);
                cp.unbindAll();
                cp.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, ia);
                cameraReady = true;
                tvStatus.setText("请让全身入框");
            } catch (Throwable t) {
                Log.e(TAG, "camera start failed", t);
                tvStatus.setText("相机启动失败");
                toast("相机启动失败：" + t.getMessage());
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void analyzeFrame(ImageProxy image) {
        try {
            int rot = image.getImageInfo().getRotationDegrees();
            long ts = image.getImageInfo().getTimestamp() / 1_000_000L;
            Bitmap bmp = image.toBitmap();
            Bitmap up = rotate(bmp, rot);
            if (up != bmp) bmp.recycle();
            PoseTracker pt = poseTracker;
            if (pt == null || !trackerReady) return;
            pending.put(ts, up);
            if (pending.size() > 8) {
                for (Long k : pending.keySet()) {
                    if (k < ts - 2500) pending.remove(k);
                }
            }
            pt.detect(up, ts);
        } catch (Throwable t) {
            Log.w(TAG, "analyzeFrame", t);
        } finally {
            try {
                image.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static Bitmap rotate(Bitmap b, int deg) {
        if (deg == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(deg);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    private static byte[] compressJpeg(Bitmap b) {
        try {
            int w = 360;
            int h = Math.max(1, Math.round(w * b.getHeight() / (float) b.getWidth()));
            Bitmap s = Bitmap.createScaledBitmap(b, w, h, true);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            s.compress(Bitmap.CompressFormat.JPEG, 66, bo);
            if (s != b) s.recycle();
            return bo.toByteArray();
        } catch (Throwable t) {
            return new byte[0];
        }
    }

    /** Runs on MediaPipe's worker thread. */
    private void handlePose(PoseLandmarkerResult result, long tsMs) {
        Bitmap up = pending.remove(tsMs);
        PoseFrame pf = null;
        try {
            List<List<NormalizedLandmark>> all = result.landmarks();
            if (all != null && !all.isEmpty() && !all.get(0).isEmpty()) {
                List<NormalizedLandmark> lm = all.get(0);
                pf = new PoseFrame();
                pf.t = tsMs;
                pf.w = up != null ? up.getWidth() : 480;
                pf.h = up != null ? up.getHeight() : 640;
                for (int i = 0; i < 33; i++) {
                    if (i < lm.size()) {
                        NormalizedLandmark p = lm.get(i);
                        pf.x[i] = p.x();
                        pf.y[i] = p.y();
                        pf.z[i] = p.z();
                        float v = 1.0f;
                        if (p.visibility().isPresent()) v = p.visibility().get();
                        pf.vis[i] = v;
                    } else {
                        pf.vis[i] = 0f;
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "parse pose", t);
        }
        lastPose = pf;
        if (pf != null) lastPoseSeenAt = SystemClock.elapsedRealtime();

        if (pf != null && up != null && recording) {
            byte[] jpg = compressJpeg(up);
            synchronized (frameLock) {
                if (recording) {
                    frames.add(pf);
                    jpegs.add(jpg);
                }
            }
        }

        // throttled live HUD + end-of-recording metric refresh
        long now = SystemClock.elapsedRealtime();
        if (now - lastLiveAnalyze > 600 && !analyzing) {
            lastLiveAnalyze = now;
            final int m = mode;
            metricsExec.execute(() -> {
                List<PoseFrame> copy;
                synchronized (frameLock) {
                    copy = new ArrayList<>(frames);
                }
                if (copy.size() < 30) return;
                final Report r = RunMetrics.analyze(copy, m);
                ui.post(() -> {
                    if (recording && r != null && r.ok) applyLiveHud(r);
                });
            });
        }

        final PoseFrame pfFinal = pf;
        ui.post(() -> onPoseUi(pfFinal));
    }

    private void onPoseUi(PoseFrame pf) {
        overlay.setFrame(pf);
        if (!recording) updateStatusChip(pf);
    }

    private void updateStatusChip(PoseFrame f) {
        if (f == null) {
            tvStatus.setText("未检测到人体 · 请站到画面中");
            tvStatus.setTextColor(Ui.AMBER);
            return;
        }
        int[] keys = {0, 11, 12, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32};
        boolean ok = true;
        for (int k : keys) {
            if (f.vis[k] < 0.5f || f.x[k] < 0.025f || f.x[k] > 0.975f || f.y[k] < 0.015f || f.y[k] > 0.99f) {
                ok = false;
                break;
            }
        }
        float top = Math.min(Math.min(f.y[11], f.y[12]), f.y[0]);
        float bot = Math.max(f.y[27], f.y[28]);
        if (bot - top < 0.45f) ok = false;
        if (ok) {
            tvStatus.setText("全身入框 ✓");
            tvStatus.setTextColor(Ui.LIME);
        } else {
            tvStatus.setText("请调整距离，让全身（头顶到脚）入框");
            tvStatus.setTextColor(Ui.AMBER);
        }
    }

    private void applyLiveHud(Report r) {
        tvLiveCad.setText(String.format(Locale.CHINA, "%.0f", r.cadenceSpm));
        double v = mode == RunMetrics.MODE_SIDE ? r.trunkLeanDeg : r.sideLeanDeg;
        tvLiveLean.setText(String.format(Locale.CHINA, "%.1f", v));
        tvLiveSteps.setText(String.valueOf(r.stepCount));
    }

    // ===================================================================================== recording flow
    private void onStartClicked() {
        if (recording || analyzing) return;
        if (!cameraReady || !trackerReady) {
            toast("相机或识别模型还在启动，请稍候");
            return;
        }
        if (lastPose == null || SystemClock.elapsedRealtime() - lastPoseSeenAt > 1200) {
            toast("未检测到人体：请让全身入框后再开始");
            return;
        }
        countdown = 3;
        tvCountdown.setVisibility(View.VISIBLE);
        tvCountdown.setText("3");
        tvStart.setAlpha(0.5f);
        styleChips();
        ui.postDelayed(countdownTick, 900);
    }

    private final Runnable countdownTick = new Runnable() {
        @Override
        public void run() {
            if (countdown > 0) {
                tvCountdown.setText(String.valueOf(countdown));
                countdown--;
                ui.postDelayed(this, 900);
            } else if (countdown == 0) {
                tvCountdown.setText("跑！");
                countdown--;
                ui.postDelayed(this, 550);
            } else {
                tvCountdown.setVisibility(View.GONE);
                beginRecording();
            }
        }
    };

    private void beginRecording() {
        synchronized (frameLock) {
            frames.clear();
            jpegs.clear();
        }
        lastLiveAnalyze = 0;
        resetLiveHud();
        recording = true;
        recStartUptime = SystemClock.elapsedRealtime();
        overlay.setRecording(true);
        tvStatus.setText("录制中 · 保持匀速跑动");
        tvStatus.setTextColor(Ui.LIME);
        tvStatus.setVisibility(View.VISIBLE);
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        tvStart.setText("准备起跑…");
        tvStart.setAlpha(0.7f);
        ui.post(tickRunnable);
        ui.postDelayed(stopRunnable, durationSec * 1000L);
    }

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!recording) return;
            int ms = (int) (SystemClock.elapsedRealtime() - recStartUptime);
            int clamped = Math.min(ms, durationSec * 1000);
            progress.setProgress(clamped * 1000 / (durationSec * 1000));
            tvStart.setText(String.format(Locale.CHINA, "录制中 %.1fs / %ds", clamped / 1000f, durationSec));
            ui.postDelayed(this, 100);
        }
    };

    private final Runnable stopRunnable = this::endRecording;

    private void endRecording() {
        if (!recording) return;
        recording = false;
        ui.removeCallbacks(tickRunnable);
        ui.removeCallbacks(stopRunnable);
        overlay.setRecording(false);
        progress.setProgress(1000);

        List<PoseFrame> copy;
        List<byte[]> jcopy;
        synchronized (frameLock) {
            copy = new ArrayList<>(frames);
            jcopy = new ArrayList<>(jpegs);
        }
        if (copy.size() < 30) {
            resetUiAfter();
            toast("有效画面太少，请重试");
            return;
        }
        analyzing = true;
        tvStart.setText("分析中…");
        tvStatus.setText("正在计算跑姿指标…");
        tvStatus.setTextColor(Ui.SUB);
        final int m = mode;
        metricsExec.execute(() -> {
            final Report r = RunMetrics.analyze(copy, m);
            ui.post(() -> onAnalysisDone(r, copy, jcopy));
        });
    }

    private void resetUiAfter() {
        recording = false;
        analyzing = false;
        progress.setVisibility(View.INVISIBLE);
        tvCountdown.setVisibility(View.GONE);
        tvStart.setText(startLabel());
        tvStart.setAlpha(1f);
        styleChips();
    }

    private void onAnalysisDone(Report r, List<PoseFrame> fcopy, List<byte[]> jcopy) {
        analyzing = false;
        if (r == null || !r.ok) {
            resetUiAfter();
            tvStatus.setText("分析失败");
            tvStatus.setTextColor(Ui.AMBER);
            new AlertDialog.Builder(this)
                    .setTitle("分析失败")
                    .setMessage(r == null || r.error == null ? "未知错误，请重试" : r.error)
                    .setPositiveButton("重试", null)
                    .show();
            return;
        }
        ReportBus.report = r;
        ReportBus.frames = fcopy;
        ReportBus.jpegs = jcopy;
        resetUiAfter();
        startActivity(new Intent(this, ReportActivity.class));
    }
}

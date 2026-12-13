package com.squarebrowser.watch;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/** Native, offline calibration. Register this Activity in the host manifest before launching. */
public class ScreenCalibrationActivity extends Activity {

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int PREVIEW_GUTTER_DP = 16;
    private static final String[] LABELS = {"左", "上", "右", "下", "圆角 R"};
    private static final int[] RADIUS_PRESETS = {0, 8, 12, 16, 24, 32, 40, 48};

    private final int[] values = new int[5];
    private final TextView[] labels = new TextView[5];
    private final SeekBar[] sliders = new SeekBar[5];
    private final TextView[] presets = new TextView[RADIUS_PRESETS.length];
    private PreviewView preview;
    private LinearLayout controls;

    public static Intent createIntent(Context context) {
        return new Intent(context, ScreenCalibrationActivity.class);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Every edit is saved immediately, including when the user leaves with system Back.
        setResult(RESULT_OK);
        immersive();
        readValues();
        buildUi();
        syncControls();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) immersive();
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private void readValues() {
        ScreenInsets.Settings settings = ScreenInsets.getSettings(this);
        values[0] = settings.leftDp;
        values[1] = settings.topDp;
        values[2] = settings.rightDp;
        values[3] = settings.bottomDp;
        values[4] = settings.radiusDp;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        preview = new PreviewView(this);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        root.addView(preview, new FrameLayout.LayoutParams(MP, MP));

        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setBackground(Ui.bg(Ui.SURFACE, this, 10));
        int pad = Ui.dp(this, 4);
        controls.setPadding(pad, 0, pad, 0);
        // Fixed rescue area: moving a slider never moves that slider or hides reset/close.
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(MP, MP);
        // Keep a small ring around the panel so the corner preview stays visible, while giving the
        // four sliders enough height on a 320x385 watch screen.
        int reserve = Ui.dp(this, 24);
        panelParams.setMargins(reserve, reserve, reserve, reserve);
        root.addView(controls, panelParams);

        TextView heading = Ui.text(this, "屏幕安全区校准", 13, Ui.TEXT);
        heading.setGravity(Gravity.CENTER);
        controls.addView(heading, new LinearLayout.LayoutParams(MP, Ui.dp(this, 26)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < values.length; i++) form.addView(adjustmentRow(i));

        TextView presetLabel = Ui.text(this, "圆角预设（dp，可横向滑动）", 10, Ui.DIM);
        presetLabel.setPadding(pad, pad, pad, 0);
        form.addView(presetLabel, new LinearLayout.LayoutParams(MP, WC));
        HorizontalScrollView presetScroll = new HorizontalScrollView(this);
        presetScroll.setHorizontalScrollBarEnabled(true);
        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < RADIUS_PRESETS.length; i++) {
            final int radius = RADIUS_PRESETS[i];
            TextView button = action(String.valueOf(radius), "圆角半径 " + radius + " dp",
                    () -> changeValue(4, radius));
            presetRow.addView(button, new LinearLayout.LayoutParams(
                    Ui.dp(this, Ui.MIN_TOUCH_TARGET_DP), Ui.dp(this, Ui.MIN_TOUCH_TARGET_DP)));
            presets[i] = button;
        }
        presetScroll.addView(presetRow, new ViewGroup.LayoutParams(WC, WC));
        form.addView(presetScroll, new LinearLayout.LayoutParams(MP, Ui.dp(this, 44)));

        TextView note = Ui.text(this,
                "四边和 R 可调 0–48dp。R 为估计半径，0 表示未知；安全边距取四边设置与圆角避让的较大值。"
                        + "调整后四个蓝色角标应完整可见。即时保存，不改变网页铺满设置。", 10, Ui.DIM);
        note.setPadding(pad, Ui.dp(this, 6), pad, Ui.dp(this, 8));
        form.addView(note, new LinearLayout.LayoutParams(MP, WC));
        scroll.addView(form, new ScrollView.LayoutParams(MP, WC));
        controls.addView(scroll, new LinearLayout.LayoutParams(MP, 0, 1f));
        controls.addView(Ui.divider(this));

        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        TextView reset = action("重置", "重置安全区校准", () -> {
            ScreenInsets.resetCalibration(this);
            readValues();
            syncControls();
        });
        TextView close = action("关闭", "保存并关闭校准", this::finish);
        close.setTextColor(Ui.ACCENT);
        footer.addView(reset, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f));
        footer.addView(close, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f));
        controls.addView(footer, new LinearLayout.LayoutParams(MP, Ui.dp(this, 48)));
        preview.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            updateControlBounds();
            preview.invalidate();
        });
        setContentView(root);
        preview.post(this::updateControlBounds);
    }

    private View adjustmentRow(int index) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        labels[index] = Ui.text(this, "", 10, Ui.TEXT);
        labels[index].setGravity(Gravity.CENTER);
        row.addView(labels[index], new LinearLayout.LayoutParams(Ui.dp(this, 36), MP));

        TextView minus = action("−", "减少" + LABELS[index] + " 1 dp",
                () -> changeValue(index, values[index] - 1));
        row.addView(minus, new LinearLayout.LayoutParams(Ui.dp(this, 44), MP));
        SeekBar slider = new SeekBar(this);
        slider.setMax(ScreenInsets.MAX_DP);
        slider.setMinimumHeight(Ui.dp(this, 44));
        slider.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        slider.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
        slider.setThumbTintList(ColorStateList.valueOf(Ui.ACCENT));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) changeValue(index, progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        sliders[index] = slider;
        row.addView(slider, new LinearLayout.LayoutParams(0, MP, 1f));
        TextView plus = action("+", "增加" + LABELS[index] + " 1 dp",
                () -> changeValue(index, values[index] + 1));
        row.addView(plus, new LinearLayout.LayoutParams(Ui.dp(this, 44), MP));
        row.setLayoutParams(new LinearLayout.LayoutParams(MP, Ui.dp(this, 44)));
        return row;
    }

    private TextView action(String text, String description, Runnable listener) {
        TextView button = Ui.text(this, text, 13, Ui.TEXT);
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(Ui.dp(this, Ui.MIN_TOUCH_TARGET_DP));
        button.setMinimumWidth(Ui.dp(this, Ui.MIN_TOUCH_TARGET_DP));
        button.setContentDescription(description);
        button.setFocusable(true);
        button.setBackground(Ui.rippleBg(this, Ui.SURFACE2, 8, Ui.RIPPLE));
        Ui.click(button, listener);
        return button;
    }

    private void changeValue(int index, int value) {
        value = Math.max(0, Math.min(ScreenInsets.MAX_DP, value));
        if (values[index] == value) return;
        values[index] = value;
        ScreenInsets.setCalibration(this, values[0], values[1], values[2], values[3], values[4]);
        syncControls();
    }

    private void syncControls() {
        for (int i = 0; i < values.length; i++) {
            labels[i].setText(LABELS[i] + "\n" + values[i] + "dp");
            sliders[i].setProgress(values[i]);
            sliders[i].setContentDescription(LABELS[i] + "，" + values[i] + " dp，范围 0 到 48");
        }
        for (int i = 0; i < presets.length; i++) {
            boolean selected = values[4] == RADIUS_PRESETS[i];
            presets[i].setSelected(selected);
            presets[i].setTextColor(selected ? Ui.ON_ACCENT : Ui.TEXT);
            presets[i].setBackground(Ui.rippleBg(this,
                    selected ? Ui.ACCENT : Ui.SURFACE2, 8, Ui.RIPPLE));
        }
        preview.setContentDescription("安全区预览。左 " + values[0] + "，上 " + values[1]
                + "，右 " + values[2] + "，下 " + values[3] + "，圆角半径 " + values[4] + " dp");
        preview.invalidate();
    }

    private void updateControlBounds() {
        ScreenInsets.Insets system = ScreenInsets.getSystemCornerInsets(preview);
        int reserve = Ui.dp(this, ScreenInsets.MAX_DP + PREVIEW_GUTTER_DP);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) controls.getLayoutParams();
        int left = Math.max(reserve, system.left);
        int top = Math.max(reserve, system.top);
        int right = Math.max(reserve, system.right);
        int bottom = Math.max(reserve, system.bottom);
        if (params.leftMargin != left || params.topMargin != top
                || params.rightMargin != right || params.bottomMargin != bottom) {
            params.setMargins(left, top, right, bottom);
            controls.setLayoutParams(params);
        }
    }

    private final class PreviewView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF outline = new RectF();

        PreviewView(Context context) {
            super(context);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float stroke = Math.max(1f, Ui.dp(getContext(), 1));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setColor(Ui.DIM);
            outline.set(stroke, stroke, getWidth() - stroke, getHeight() - stroke);
            float radius = Ui.dp(getContext(), values[4]);
            canvas.drawRoundRect(outline, radius, radius, paint);

            Rect safe = ScreenInsets.getSafeRect(this);
            // Draw strokes inside the safe region; zero-valued edges remain inspectable.
            float l = safe.left + stroke;
            float t = safe.top + stroke;
            float r = safe.right - stroke;
            float b = safe.bottom - stroke;
            if (l < r && t < b) {
                paint.setColor(Ui.ACCENT);
                canvas.drawRect(l, t, r, b, paint);
                paint.setStrokeWidth(Math.max(2f, stroke * 2));
                float length = Math.min(Ui.dp(getContext(), 12), Math.min(r - l, b - t) / 3f);
                corner(canvas, l, t, length, length);
                corner(canvas, r, t, -length, length);
                corner(canvas, r, b, -length, -length);
                corner(canvas, l, b, length, -length);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(Ui.TEXT);
            paint.setTextSize(Ui.dp(getContext(), 11));
            canvas.drawText("安全区 " + safe.width() + " × " + safe.height() + " px",
                    getWidth() / 2f, Ui.dp(getContext(), 27), paint);
            paint.setColor(Ui.DIM);
            paint.setTextSize(Ui.dp(getContext(), 10));
            canvas.drawText("蓝色四角应完整可见 · 即时保存",
                    getWidth() / 2f, getHeight() - Ui.dp(getContext(), 21), paint);
        }

        private void corner(Canvas canvas, float x, float y, float dx, float dy) {
            canvas.drawLine(x, y, x + dx, y, paint);
            canvas.drawLine(x, y, x, y + dy, paint);
        }
    }
}

package com.squarebrowser.watch;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Tiny programmatic-UI helpers, tuned for a 1:1 watch screen. */
public final class Ui {

    public static final int BG = Color.parseColor("#0B0F14");
    public static final int SURFACE = Color.parseColor("#151B23");
    public static final int SURFACE2 = Color.parseColor("#1C2530");
    public static final int DIVIDER = Color.parseColor("#243140");
    public static final int TEXT = Color.parseColor("#E6EDF3");
    public static final int DIM = Color.parseColor("#8B98A5");
    public static final int ACCENT = Color.parseColor("#4DA3FF");
    public static final int DANGER = Color.parseColor("#FF6B6B");
    public static final int ON_ACCENT = Color.parseColor("#04101D");
    public static final int RIPPLE = Color.parseColor("#334DA3FF");
    public static final int MIN_TOUCH_TARGET_DP = 44;
    public static final int TOUCH_TARGET_DP = 48;

    private Ui() {
    }

    public static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    public static int screenWidthDp(Context context) {
        return context.getResources().getConfiguration().screenWidthDp;
    }

    public static GradientDrawable bg(int color, Context context, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radiusDp));
        return drawable;
    }

    public static GradientDrawable bg(
            int color, Context context, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable drawable = bg(color, context, radiusDp);
        drawable.setStroke(dp(context, strokeDp), strokeColor);
        return drawable;
    }

    public static RippleDrawable rippleBg(
            Context context, int color, float radiusDp, int rippleColor) {
        GradientDrawable content = bg(color, context, radiusDp);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(dp(context, radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static RippleDrawable rippleBg(
            Context context,
            int color,
            float radiusDp,
            int strokeColor,
            float strokeDp,
            int rippleColor) {
        GradientDrawable content = bg(color, context, radiusDp, strokeColor, strokeDp);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(dp(context, radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static TextView text(Context context, String value, float sp, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        return view;
    }

    public static ImageButton icon(
            Context context, int res, int sizeDp, int tint, View.OnClickListener listener) {
        return icon(context, res, sizeDp, tint, null, listener);
    }

    public static ImageButton icon(
            Context context,
            int res,
            int sizeDp,
            int tint,
            CharSequence description,
            View.OnClickListener listener) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(res);
        button.setColorFilter(tint);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(dp(context, sizeDp / 2f));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(RIPPLE), null, mask));
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp(context, Math.max(4, sizeDp / 6f));
        button.setPadding(pad, pad, pad, pad);
        button.setLayoutParams(
                new LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp)));
        if (description != null) {
            button.setContentDescription(description);
        }
        if (listener != null) {
            button.setOnClickListener(v -> {
                haptic(v);
                listener.onClick(v);
            });
        }
        return button;
    }

    public static void haptic(View view) {
        if (view != null) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }

    public static void hapticLong(View view) {
        if (view != null) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
    }

    public static void click(View view, Runnable action) {
        view.setOnClickListener(v -> {
            haptic(v);
            action.run();
        });
    }

    public static View divider(Context context) {
        View view = new View(context);
        view.setBackgroundColor(DIVIDER);
        view.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(context, 0.7f))));
        return view;
    }

    public static LinearLayout.LayoutParams lp(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }
}

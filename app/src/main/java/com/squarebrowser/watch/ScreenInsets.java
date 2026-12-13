package com.squarebrowser.watch;

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.view.RoundedCorner;
import android.view.View;
import android.view.WindowInsets;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Display calibration in dp; all returned geometry is in physical pixels. */
public final class ScreenInsets {

    public static final String PREFERENCES_NAME = "square_browser_display";
    public static final int MAX_DP = 48;
    public static final int DEFAULT_EDGE_DP = 8;

    private static final String LEFT = "safe_left_dp";
    private static final String TOP = "safe_top_dp";
    private static final String RIGHT = "safe_right_dp";
    private static final String BOTTOM = "safe_bottom_dp";
    private static final String RADIUS = "corner_radius_dp";
    private static final String PAGE_SAFE = "page_avoid_corners";
    private static final double CORNER_FACTOR = 1d - 1d / Math.sqrt(2d);
    private static final int NATIVE = 0;
    private static final int PAGE = 1;

    // UI-thread only. Values never retain their weak View keys.
    private static final WeakHashMap<View, PaddingBinding> PADDING = new WeakHashMap<>();

    private ScreenInsets() {}

    public static final class Settings {
        public final int leftDp;
        public final int topDp;
        public final int rightDp;
        public final int bottomDp;
        /** An estimate, not a measurement of the physical glass. Zero means unknown/square. */
        public final int radiusDp;

        public Settings(int leftDp, int topDp, int rightDp, int bottomDp, int radiusDp) {
            this.leftDp = clamp(leftDp);
            this.topDp = clamp(topDp);
            this.rightDp = clamp(rightDp);
            this.bottomDp = clamp(bottomDp);
            this.radiusDp = clamp(radiusDp);
        }
    }

    public static final class Insets {
        public static final Insets NONE = new Insets(0, 0, 0, 0);
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public Insets(int left, int top, int right, int bottom) {
            this.left = Math.max(0, left);
            this.top = Math.max(0, top);
            this.right = Math.max(0, right);
            this.bottom = Math.max(0, bottom);
        }

        /** Rect fields are edge distances, not coordinates of a rectangle. */
        public Rect toRect() {
            return new Rect(left, top, right, bottom);
        }
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(MAX_DP, value));
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
    }

    public static Settings getSettings(Context context) {
        SharedPreferences prefs = preferences(context);
        return new Settings(prefs.getInt(LEFT, DEFAULT_EDGE_DP),
                prefs.getInt(TOP, DEFAULT_EDGE_DP), prefs.getInt(RIGHT, DEFAULT_EDGE_DP),
                prefs.getInt(BOTTOM, DEFAULT_EDGE_DP), prefs.getInt(RADIUS, 0));
    }

    /** Updates memory immediately and persists asynchronously; values are clamped to 0..48dp. */
    public static void setCalibration(Context context, Settings settings) {
        preferences(context).edit()
                .putInt(LEFT, settings.leftDp).putInt(TOP, settings.topDp)
                .putInt(RIGHT, settings.rightDp).putInt(BOTTOM, settings.bottomDp)
                .putInt(RADIUS, settings.radiusDp).apply();
    }

    public static void setCalibration(Context context,
            int leftDp, int topDp, int rightDp, int bottomDp, int radiusDp) {
        setCalibration(context, new Settings(leftDp, topDp, rightDp, bottomDp, radiusDp));
    }

    /** Resets calibration only, preserving the independently selected page mode. */
    public static void resetCalibration(Context context) {
        preferences(context).edit().remove(LEFT).remove(TOP).remove(RIGHT)
                .remove(BOTTOM).remove(RADIUS).apply();
    }

    /** False by default: calibration never shrinks web content unless explicitly requested. */
    public static boolean isPageAvoidCorners(Context context) {
        return preferences(context).getBoolean(PAGE_SAFE, false);
    }

    public static void setPageAvoidCorners(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(PAGE_SAFE, enabled).apply();
    }

    public static boolean isFitPage(Context context) {
        return isPageAvoidCorners(context);
    }

    public static void setFitPage(Context context, boolean enabled) {
        setPageAvoidCorners(context, enabled);
    }

    /** Integration shorthand: Rect fields are whole-window edge distances in pixels. */
    public static Rect from(Context context) {
        return getSafeInsets(context);
    }

    /** Includes system rounded corners when an attached Activity window is available. */
    public static Rect getSafeInsets(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper) {
            if (current instanceof Activity) {
                return getInsets(((Activity) current).getWindow().getDecorView()).toRect();
            }
            Context base = ((ContextWrapper) current).getBaseContext();
            if (base == current) break;
            current = base;
        }
        return getInsets(context).toRect();
    }

    /** Manual calibration and estimated radius; available before any View is attached. */
    public static Insets getInsets(Context context) {
        return fromSettings(context, getSettings(context));
    }

    private static Insets fromSettings(Context context, Settings settings) {
        // A rectangle inset by R * (1 - 1/sqrt(2)) on both axes fits inside a round corner.
        int corner = (int) Math.ceil(Ui.dp(context, settings.radiusDp) * CORNER_FACTOR);
        return new Insets(Math.max(Ui.dp(context, settings.leftDp), corner),
                Math.max(Ui.dp(context, settings.topDp), corner),
                Math.max(Ui.dp(context, settings.rightDp), corner),
                Math.max(Ui.dp(context, settings.bottomDp), corner));
    }

    /** Whole-window edge distances. API 31 rounded corners may increase these distances. */
    public static Insets getInsets(View view) {
        Insets manual = getInsets(view.getContext());
        Insets system = getSystemCornerInsets(view);
        return new Insets(Math.max(manual.left, system.left),
                Math.max(manual.top, system.top), Math.max(manual.right, system.right),
                Math.max(manual.bottom, system.bottom));
    }

    /** Whole-window margins for anchoring floating handles; left/top/right/bottom are pixels. */
    public static Rect getMargins(View view) {
        return getInsets(view).toRect();
    }

    public static Insets getPageInsets(View view) {
        return isPageAvoidCorners(view.getContext()) ? getInsets(view) : Insets.NONE;
    }

    /** Safe rectangle in this View's coordinates, intersected with its actual bounds. */
    public static Rect getSafeRect(View view) {
        Insets insets = getInsetsForView(view);
        int width = view.getWidth();
        int height = view.getHeight();
        return new Rect(Math.min(width, insets.left), Math.min(height, insets.top),
                Math.max(Math.min(width, insets.left), width - insets.right),
                Math.max(Math.min(height, insets.top), height - insets.bottom));
    }

    /**
     * Only the part of the window safety zone intersecting this View. Interior toolbars do
     * not acquire an unnecessary top/bottom inset; status bars and IME are not added again.
     * Before layout this conservatively returns all four whole-window distances.
     */
    public static Insets getInsetsForView(View view) {
        return forView(view, getInsets(view));
    }

    private static Insets forView(View view, Insets windowInsets) {
        View root = view.getRootView();
        if (!view.isLaidOut() || root.getWidth() <= 0 || root.getHeight() <= 0) {
            return windowInsets;
        }
        int[] rootLocation = new int[2];
        int[] location = new int[2];
        root.getLocationInWindow(rootLocation);
        view.getLocationInWindow(location);
        int x = location[0] - rootLocation[0];
        int y = location[1] - rootLocation[1];
        return new Insets(Math.min(view.getWidth(), Math.max(0, windowInsets.left - x)),
                Math.min(view.getHeight(), Math.max(0, windowInsets.top - y)),
                Math.min(view.getWidth(), Math.max(0,
                        x + view.getWidth() - (root.getWidth() - windowInsets.right))),
                Math.min(view.getHeight(), Math.max(0,
                        y + view.getHeight() - (root.getHeight() - windowInsets.bottom))));
    }

    /** Returns zero on API <31 or when the platform supplies no rounded-corner data. */
    public static Insets getSystemCornerInsets(View view) {
        if (Build.VERSION.SDK_INT < 31 || !view.isAttachedToWindow()) return Insets.NONE;
        View root = view.getRootView();
        WindowInsets insets = root.getRootWindowInsets();
        if (insets == null || root.getWidth() <= 0 || root.getHeight() <= 0) {
            return Insets.NONE;
        }
        return Api31.readCorners(root, insets);
    }

    /**
     * UI-thread only. Adds safety to the View's original padding without accumulating it.
     * Bound Views update after attachment/layout and while display preferences change.
     * Use wrap_content or allow room for the touch target plus vertical safety padding.
     * Apply once per chrome subtree, not also to its children.
     */
    public static void applyChromePadding(View view) {
        applyPadding(view, NATIVE);
    }

    public static void applyOverlayPadding(View view) {
        applyPadding(view, NATIVE);
    }

    /** Optional integration point; has no safety padding in the default full-page mode. */
    public static void applyPagePadding(View view) {
        applyPadding(view, PAGE);
    }

    private static void applyPadding(View view, int mode) {
        PaddingBinding binding = PADDING.get(view);
        if (binding == null) {
            binding = new PaddingBinding(view, mode);
            PADDING.put(view, binding);
            view.addOnAttachStateChangeListener(binding);
            view.addOnLayoutChangeListener(binding);
        }
        binding.mode = mode;
        if (view.isAttachedToWindow()) binding.observe();
        binding.update(view);
    }

    /** Stops observing and restores the padding captured by the first apply call. */
    public static void clearAppliedPadding(View view) {
        PaddingBinding binding = PADDING.remove(view);
        if (binding == null) return;
        binding.stopObserving();
        view.removeOnAttachStateChangeListener(binding);
        view.removeOnLayoutChangeListener(binding);
        view.setPadding(binding.left, binding.top, binding.right, binding.bottom);
    }

    private static final class PaddingBinding implements View.OnAttachStateChangeListener,
            View.OnLayoutChangeListener, SharedPreferences.OnSharedPreferenceChangeListener {
        final WeakReference<View> target;
        final SharedPreferences prefs;
        final int left;
        final int top;
        final int right;
        final int bottom;
        int mode;
        boolean observing;

        PaddingBinding(View view, int mode) {
            target = new WeakReference<>(view);
            prefs = preferences(view.getContext());
            left = view.getPaddingLeft();
            top = view.getPaddingTop();
            right = view.getPaddingRight();
            bottom = view.getPaddingBottom();
            this.mode = mode;
        }

        void observe() {
            if (observing) return;
            prefs.registerOnSharedPreferenceChangeListener(this);
            observing = true;
        }

        void stopObserving() {
            if (!observing) return;
            prefs.unregisterOnSharedPreferenceChangeListener(this);
            observing = false;
        }

        void update(View view) {
            Insets insets = mode == PAGE && !isPageAvoidCorners(view.getContext())
                    ? Insets.NONE : getInsetsForView(view);
            int l = left + insets.left;
            int t = top + insets.top;
            int r = right + insets.right;
            int b = bottom + insets.bottom;
            if (view.getPaddingLeft() != l || view.getPaddingTop() != t
                    || view.getPaddingRight() != r || view.getPaddingBottom() != b) {
                view.setPadding(l, t, r, b);
            }
        }

        @Override public void onViewAttachedToWindow(View view) {
            observe();
            view.requestApplyInsets();
            view.post(() -> {
                if (PADDING.get(view) == this) update(view);
            });
        }

        @Override public void onViewDetachedFromWindow(View view) {
            stopObserving();
        }

        @Override public void onLayoutChange(View view, int l, int t, int r, int b,
                int oldL, int oldT, int oldR, int oldB) {
            update(view);
        }

        @Override public void onSharedPreferenceChanged(SharedPreferences shared, String key) {
            View view = target.get();
            if (view != null && view.isAttachedToWindow()) update(view);
        }
    }

    /** Isolated so API 27 never verifies or executes RoundedCorner methods. */
    @TargetApi(31)
    private static final class Api31 {
        static Insets readCorners(View root, WindowInsets windowInsets) {
            int left = 0;
            int top = 0;
            int right = 0;
            int bottom = 0;
            int[] origin = new int[2];
            root.getLocationInWindow(origin);
            int[] positions = {RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
                    RoundedCorner.POSITION_BOTTOM_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT};
            for (int position : positions) {
                RoundedCorner corner = windowInsets.getRoundedCorner(position);
                if (corner == null || corner.getRadius() <= 0) continue;
                Point center = corner.getCenter();
                double diagonal = corner.getRadius() / Math.sqrt(2d);
                boolean atLeft = position == RoundedCorner.POSITION_TOP_LEFT
                        || position == RoundedCorner.POSITION_BOTTOM_LEFT;
                boolean atTop = position == RoundedCorner.POSITION_TOP_LEFT
                        || position == RoundedCorner.POSITION_TOP_RIGHT;
                if (atLeft) {
                    left = Math.max(left, (int) Math.ceil(center.x - diagonal - origin[0]));
                } else {
                    right = Math.max(right, (int) Math.ceil(
                            origin[0] + root.getWidth() - center.x - diagonal));
                }
                if (atTop) {
                    top = Math.max(top, (int) Math.ceil(center.y - diagonal - origin[1]));
                } else {
                    bottom = Math.max(bottom, (int) Math.ceil(
                            origin[1] + root.getHeight() - center.y - diagonal));
                }
            }
            return new Insets(left, top, right, bottom);
        }
    }
}

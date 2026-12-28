package app.morphe.extension.youtube.patches;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.settings.preference.SeekBarPreference;
import app.morphe.extension.shared.ui.ViewParents;
import app.morphe.extension.shared.ui.WindowListeners;
import app.morphe.extension.youtube.settings.Settings;
import app.morphe.extension.youtube.shared.NavigationBar.NavigationButton;
import app.morphe.extension.youtube.shared.ShortsPlayerState;

@SuppressWarnings("unused")
public final class DimShortsOverlayPatch {

    private static final int reelTimeBarId = ResourceUtils.getIdIdentifier("reel_time_bar");
    private static final int appBarId = ResourceUtils.getIdIdentifier("appbar_layout");
    private static final int statusBarBackgroundId = ResourceUtils.getIdIdentifier("global_status_bar_view");

    /**
     * Views outside the Shorts player that are dimmed while it is open.
     */
    private static final Set<View> dimmedViews = Collections.newSetFromMap(new WeakHashMap<>());

    /**
     * Window whose status bar is hidden, or a null reference if none is.
     */
    private static WeakReference<Window> immersiveWindowRef = new WeakReference<>(null);
    private static boolean playerStateObserverAdded;

    private DimShortsOverlayPatch() {
    }

    private static float getAlpha() {
        return SeekBarPreference.clampToRange(Settings.SHORTS_OVERLAY_OPACITY) / 100f;
    }

    private static void setAlpha(View view, float alpha) {
        if (view.getAlpha() != alpha) {
            view.setAlpha(alpha);
        }
    }

    /**
     * Injection point.
     *
     * @param player The Shorts player (R.id.reel_watch_player).
     */
    public static void dimShortsPlayerOverlay(View player) {
        try {
            if (!playerStateObserverAdded) {
                playerStateObserverAdded = true;
                ShortsPlayerState.getOnChange().addObserver(isOpen -> {
                    if (!isOpen) setImmersive(null);
                });
            }

            ViewTreeObserver.OnPreDrawListener listener = new PlayerDimmer(player);
            WindowListeners.addWhileAttached(player,
                    observer -> observer.addOnPreDrawListener(listener),
                    observer -> observer.removeOnPreDrawListener(listener));
        } catch (Exception ex) {
            Logger.printException(() -> "dimShortsPlayerOverlay failure", ex);
        }
    }

    private static final class PlayerDimmer implements ViewTreeObserver.OnPreDrawListener {
        private final View player;
        private WeakReference<View> timeBarRef = new WeakReference<>(null);
        private WeakReference<View> appBarRef = new WeakReference<>(null);
        private boolean dimmed;

        PlayerDimmer(View player) {
            this.player = player;
        }

        @Override
        public boolean onPreDraw() {
            try {
                final float alpha = getAlpha();
                if (alpha < 1 || dimmed) {
                    dimmed = alpha < 1;
                    View parent = ViewParents.parentOf(player);
                    setAlpha(parent == null ? player : parent, alpha);
                }

                View timeBar = timeBarRef.get();
                if (timeBar == null || !timeBar.isAttachedToWindow()) {
                    timeBar = player.getRootView().findViewById(reelTimeBarId);
                    timeBarRef = new WeakReference<>(timeBar);
                    dimWhileShortsIsOpen(timeBar);
                }

                // The top bar (back arrow, Shorts label, toolbar buttons) is a sibling of the Shorts
                // player. Several of its views are not created through the toolbar hook, so the whole
                // bar is dimmed. Other screens can have their own bar, so the closest one is used.
                View appBar = appBarRef.get();
                if (appBar == null || !appBar.isAttachedToWindow()) {
                    appBar = findClosest(player, appBarId);
                    appBarRef = new WeakReference<>(appBar);
                    dimWhileShortsIsOpen(appBar);
                }

                // "Hide status bar" already hides it, and showing it again would undo that setting.
                // The Shorts player stays open and attached behind a regular video opened from a Short.
                final boolean immersive = Settings.SHORTS_IMMERSIVE_MODE.get()
                        && !Settings.HIDE_STATUS_BAR.get()
                        && VideoInformation.isShortsPlayerInFront();
                setImmersive(immersive ? getWindow(player) : null);
            } catch (Exception ex) {
                Logger.printException(() -> "onPreDraw failure", ex);
            }
            return true;
        }
    }

    @Nullable
    private static View findClosest(View view, int id) {
        for (View parent = view; parent != null; parent = ViewParents.parentOf(parent)) {
            View found = parent.findViewById(id);
            if (found != null) return found;
        }
        return null;
    }

    @Nullable
    private static Window getWindow(View view) {
        for (Context context = view.getContext(); context instanceof ContextWrapper wrapper;
             context = wrapper.getBaseContext()) {
            if (context instanceof Activity activity) {
                return activity.getWindow();
            }
        }
        return null;
    }

    /**
     * @param window The window to hide the status bar of, or null to show it again.
     */
    private static void setImmersive(@Nullable Window window) {
        Window immersiveWindow = immersiveWindowRef.get();
        if (window == immersiveWindow) return;

        immersiveWindowRef = new WeakReference<>(window);
        if (immersiveWindow != null) setStatusBarHidden(immersiveWindow, false);
        if (window != null) setStatusBarHidden(window, true);
    }

    /**
     * The status bar is shown for a moment when the app is opened from the recent apps, and the
     * Shorts player would keep the room for it once it is hidden again.
     *
     * @return If the status bar is hidden for the Shorts player.
     */
    static boolean isImmersive() {
        return immersiveWindowRef.get() != null;
    }

    @SuppressWarnings("deprecation")
    private static void setStatusBarHidden(Window window, boolean hide) {
        Logger.printDebug(() -> "Shorts status bar hidden: " + hide);

        // This view keeps the height of the status bar while it is hidden, and covers the top bar and the
        // top of the video. The app keeps changing its height, visibility and color, so it is clipped instead.
        View background = window.getDecorView().findViewById(statusBarBackgroundId);
        if (background != null) background.setClipBounds(hide ? new Rect() : null);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller == null) return;
            if (hide) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.statusBars());
            } else {
                controller.show(WindowInsets.Type.statusBars());
            }
            return;
        }

        final int immersiveFlags = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        View decorView = window.getDecorView();
        final int flags = decorView.getSystemUiVisibility();
        decorView.setSystemUiVisibility(hide ? flags | immersiveFlags : flags & ~immersiveFlags);
    }

    /**
     * Injection point.
     * <p>
     * The app zooms a Short to fill the player only up to a limit, and otherwise leaves black bars
     * above and below it. Hiding the status bar makes the player taller, so the limit is raised
     * by the same amount and a Short that fills the player with the status bar shown still fills it.
     *
     * @param original Largest part of the size of the Short that can be added to fill the player.
     * @param player   The Shorts player, with its height already measured.
     */
    @SuppressWarnings("deprecation")
    public static double getMaxFillZoom(double original, View player) {
        try {
            if (original <= 0 || !isImmersive()) return original;

            WindowInsets insets = player.getRootWindowInsets();
            if (insets == null) return original;

            final int statusBarHeight = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
                    : insets.getStableInsetTop();
            final int height = player.getMeasuredHeight();
            if (height <= statusBarHeight) return original;

            return (1 + original) * height / (height - statusBarHeight) - 1;
        } catch (Exception ex) {
            Logger.printException(() -> "getMaxFillZoom failure", ex);
            return original;
        }
    }

    /**
     * Injection point.
     */
    public static void dimShortsToolbarButton(String enumString, View buttonView, ImageView imageView) {
        dimWhileShortsIsOpen(buttonView);
    }

    /**
     * Injection point.
     */
    public static void navigationTabCreated(NavigationButton button, View tabView) {
        dimWhileShortsIsOpen(tabView);
    }

    private static void dimWhileShortsIsOpen(@Nullable View view) {
        if (view == null || !dimmedViews.add(view)) return;

        // The listener must not keep the view alive, as the view keeps the listener.
        ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
            private final WeakReference<View> viewRef = new WeakReference<>(view);
            private boolean dimmed;

            @Override
            public boolean onPreDraw() {
                View dimmedView = viewRef.get();
                if (dimmedView == null) return true;

                final float alpha = ShortsPlayerState.isOpen() ? getAlpha() : 1;
                // Other features change the alpha of the same views, so it is set only
                // while dimmed, and restored once.
                if (alpha < 1 || dimmed) {
                    dimmed = alpha < 1;
                    setAlpha(dimmedView, alpha);
                }
                return true;
            }
        };
        WindowListeners.addWhileAttached(view,
                observer -> observer.addOnPreDrawListener(listener),
                observer -> observer.removeOnPreDrawListener(listener));
    }
}

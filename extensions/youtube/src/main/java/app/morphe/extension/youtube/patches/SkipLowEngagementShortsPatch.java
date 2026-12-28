package app.morphe.extension.youtube.patches;

import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.ViewParents;
import app.morphe.extension.youtube.patches.utils.FeedVideoCardsPatch;
import app.morphe.extension.youtube.patches.utils.ShortEngagement;
import app.morphe.extension.youtube.settings.Settings;

/**
 * Skips Shorts with fewer likes than {@link Settings#SHORTS_MIN_LIKES} or fewer comments than
 * {@link Settings#SHORTS_MIN_COMMENTS}.
 * <p>
 * The counts are read from the action buttons element, which has the same model whether Litho or
 * RenderNext draws it. The elements of the next Shorts are loaded ahead of time, so the counts are
 * kept by the video ID that the element is for until that Short plays.
 */
@SuppressWarnings("unused")
public final class SkipLowEngagementShortsPatch {

    private static final String[] ACTION_BUTTON_TEMPLATES = {
            "reel_player_overlay.e",
            // Older layouts have the action buttons in an element of their own.
            "shorts_action_bar.e",
            "reel_action_bar.e"
    };

    private static final long SETTLE_CHECK_INTERVAL_MILLISECONDS = 50;
    private static final int MAX_SETTLE_CHECKS = 20;

    private static final int reelRecyclerId = ResourceUtils.getIdIdentifier("reel_recycler");
    private static final int nextButtonId = ResourceUtils.getIdIdentifier("reel_next_reel_button");

    private static final Map<String, ShortEngagement> engagements =
            Collections.synchronizedMap(Utils.createSizeRestrictedMap(100));

    /**
     * Each Short is skipped only once, so it can still be watched by swiping back to it.
     * Used only on the main thread.
     */
    private static final Map<String, Boolean> skippedVideoIds = Utils.createSizeRestrictedMap(500);

    private static WeakReference<View> shortsPlayerRef = new WeakReference<>(null);
    private static boolean videoIdObserverAdded;

    private SkipLowEngagementShortsPatch() {
    }

    /**
     * Injection point.
     *
     * @param view The Shorts player (R.id.reel_watch_player).
     */
    public static void onShortsPlayerCreated(View view) {
        shortsPlayerRef = new WeakReference<>(view);

        if (!videoIdObserverAdded) {
            videoIdObserverAdded = true;
            VideoInformation.onVideoIdChange.addObserver(
                    videoId -> Utils.runOnMainThread(() -> skipIfLowEngagement(videoId)));
        }
    }

    /**
     * Injection point.
     */
    public static byte[] onElementLoaded(byte[] bytes) {
        try {
            if (!Settings.SKIP_LOW_ENGAGEMENT_SHORTS.get()
                    || !Utils.containsAny(FeedVideoCardsPatch.getElementText(bytes), ACTION_BUTTON_TEMPLATES)) {
                return bytes;
            }

            ShortEngagement engagement = ShortEngagement.parse(bytes);
            if (engagement != null) {
                Logger.printDebug(() -> "Short engagement: " + engagement);
                engagements.put(engagement.videoId(), engagement);
                Utils.runOnMainThread(() -> skipIfLowEngagement(engagement.videoId()));
            }
        } catch (Exception ex) {
            Logger.printException(() -> "onElementLoaded failure", ex);
        }
        return bytes;
    }

    private static void skipIfLowEngagement(String videoId) {
        try {
            if (!Settings.SKIP_LOW_ENGAGEMENT_SHORTS.get() || !isPlaying(videoId)) return;

            ShortEngagement engagement = engagements.get(videoId);
            if (engagement == null || !engagement.isBelow(
                    Settings.SHORTS_MIN_LIKES.get(), Settings.SHORTS_MIN_COMMENTS.get())) {
                return;
            }
            View player = shortsPlayerRef.get();
            if (player == null || skippedVideoIds.put(videoId, Boolean.TRUE) != null) return;

            Logger.printDebug(() -> "Skipping low engagement Short: " + engagement);
            advanceWhenSettled(player, videoId, MAX_SETTLE_CHECKS);
        } catch (Exception ex) {
            Logger.printException(() -> "skipIfLowEngagement failure", ex);
        }
    }

    private static boolean isPlaying(String videoId) {
        return VideoInformation.isShortsPlayerInFront() && videoId.equals(VideoInformation.getVideoId());
    }

    /**
     * A Short can start while the pager still scrolls to it. A swipe at that time
     * stops the scroll, and the pager can go back to the same Short.
     */
    private static void advanceWhenSettled(View player, String videoId, int remainingChecks) {
        try {
            if (!isPlaying(videoId)) return;

            ViewGroup pager = findPager(player);
            if (pager != null && remainingChecks > 0 && !isSettled(pager)) {
                player.postDelayed(() -> advanceWhenSettled(player, videoId, remainingChecks - 1),
                        SETTLE_CHECK_INTERVAL_MILLISECONDS);
                return;
            }
            advance(player, pager);
        } catch (Exception ex) {
            Logger.printException(() -> "advanceWhenSettled failure", ex);
        }
    }

    @Nullable
    private static ViewGroup findPager(View player) {
        // Search up from the player, as more than one Shorts player can be open.
        for (View view = player; view != null; view = ViewParents.parentOf(view)) {
            if (view.findViewById(reelRecyclerId) instanceof ViewGroup pager) {
                return pager;
            }
        }
        return null;
    }

    private static boolean isSettled(ViewGroup pager) {
        for (int i = 0, count = pager.getChildCount(); i < count; i++) {
            if (pager.getChildAt(i).getTop() == pager.getPaddingTop()) {
                return true;
            }
        }
        return false;
    }

    private static void advance(View player, @Nullable ViewGroup pager) {
        // Only shown with some accessibility services.
        View nextButton = player.getRootView().findViewById(nextButtonId);
        if (nextButton != null && nextButton.isShown() && nextButton.isEnabled()) {
            Logger.printDebug(() -> "Advancing with the next button");
            nextButton.performClick();
            return;
        }

        if (pager != null && pager.getHeight() > 0 && !Settings.DISABLE_SHORTS_VERTICAL_SWIPING.get()) {
            Logger.printDebug(() -> "Advancing with a swipe");
            swipeUp(pager);
            return;
        }

        // Only advances if autoplay is on.
        Logger.printDebug(() -> "Advancing by seeking to the end");
        VideoInformation.seekTo(VideoInformation.getVideoLength());
    }

    /**
     * The scroll methods of the pager are obfuscated, and it ignores accessibility scroll actions.
     */
    private static void swipeUp(View pager) {
        final float x = pager.getWidth() / 2f;
        final float startY = pager.getHeight() * 0.75f;
        final float endY = pager.getHeight() * 0.25f;
        final int steps = 8;
        final int stepMilliseconds = 8;
        final long downTime = SystemClock.uptimeMillis();

        dispatchTouch(pager, MotionEvent.ACTION_DOWN, x, startY, downTime, downTime);
        for (int i = 1; i <= steps; i++) {
            dispatchTouch(pager, MotionEvent.ACTION_MOVE, x, startY + (endY - startY) * i / steps,
                    downTime, downTime + (long) i * stepMilliseconds);
        }
        dispatchTouch(pager, MotionEvent.ACTION_UP, x, endY,
                downTime, downTime + (long) (steps + 1) * stepMilliseconds);
    }

    private static void dispatchTouch(View view, int action, float x, float y, long downTime, long eventTime) {
        MotionEvent event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0);
        try {
            view.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }
}

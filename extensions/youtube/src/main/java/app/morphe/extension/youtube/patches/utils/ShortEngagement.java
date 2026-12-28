package app.morphe.extension.youtube.patches.utils;

import androidx.annotation.Nullable;

import com.google.protobuf.InvalidProtocolBufferException;

import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass.ButtonViewModel;
import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass.Element;
import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass.LikeButtonViewModel;
import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass.LikeStatusEntityKey;
import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass.LockupViewModelHolder;
import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass.ReelActionBarViewModel;
import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass.VideoActionBarItemContent;

/**
 * Like and comment count of a Short, as shown on its action buttons.
 */
public record ShortEngagement(String videoId, long likes, long comments) {

    /**
     * Count of a button that shows no count, such as if the creator hid it.
     */
    public static final long UNKNOWN = -1;

    private static final String COMMENT_BUTTON_ID = "id.reel_comment_button";

    /**
     * The whole label must be a count, so a label such as "Like" of a hidden count is not one.
     */
    private static final Pattern COUNT_PATTERN =
            Pattern.compile("(\\d+(?:[.,\\s\\u00A0\\u202F]\\d+)*)[\\s\\u00A0\\u202F]*(\\p{L}*)\\.?");

    public boolean isBelow(long minLikes, long minComments) {
        return (likes != UNKNOWN && likes < minLikes)
                || (comments != UNKNOWN && comments < minComments);
    }

    /**
     * @return The counts of the Short the element is for, or null if the element has no action buttons of a Short.
     */
    @Nullable
    public static ShortEngagement parse(byte[] bytes) throws InvalidProtocolBufferException {
        LockupViewModelHolder viewModel = Element.parseFrom(bytes)
                .getType().getComponentType().getModel().getLockupModel().getViewModel();
        ReelActionBarViewModel actionBar = viewModel.hasReelPlayerOverlayViewModel()
                ? viewModel.getReelPlayerOverlayViewModel().getActionBar().getReelActionBarViewModel()
                : viewModel.getReelActionBarViewModel();

        String videoId = "";
        long likes = UNKNOWN;
        long comments = UNKNOWN;
        for (VideoActionBarItemContent item : actionBar.getButtonsList()) {
            VideoActionBarItemContent content = item.hasReelActionBarItem()
                    ? item.getReelActionBarItem().getButton()
                    : item;
            LikeButtonViewModel likeButton = content.hasLikeDislikeButtons()
                    ? content.getLikeDislikeButtons().getLikeButton().getLikeButton()
                    : content.getLikeButton();
            String entityKey = likeButton.getLikeStatusEntityKey();
            if (!entityKey.isEmpty()) {
                videoId = LikeStatusEntityKey.parseFrom(
                        Base64.getUrlDecoder().decode(entityKey.replace("%3D", "="))).getVideoId();
                likes = parseCount(likeButton.getToggleButtonViewModel().getToggleButtonViewModel()
                        .getDefaultButtonViewModel().getButtonViewModel().getTitle());
                continue;
            }

            ButtonViewModel button = content.getButton();
            if (COMMENT_BUTTON_ID.equals(button.getTargetId())) {
                comments = parseCount(button.getTitle());
            }
        }

        return videoId.isEmpty() ? null : new ShortEngagement(videoId, likes, comments);
    }

    /**
     * Parses a count such as "276", "1,234", "1.2K" or "1,2 mio.".
     */
    static long parseCount(String text) {
        Matcher matcher = COUNT_PATTERN.matcher(text.trim());
        if (!matcher.matches()) return UNKNOWN;

        try {
            String number = matcher.group(1);
            String suffix = matcher.group(2);
            if (suffix.isEmpty()) {
                return Long.parseLong(number.replaceAll("\\D", ""));
            }
            final double multiplier = switch (Character.toLowerCase(suffix.charAt(0))) {
                case 'm' -> 1_000_000;
                case 'b' -> 1_000_000_000;
                // The suffix depends on the app language. Every abbreviated count is at least a thousand.
                default -> 1_000;
            };
            return Math.round(Double.parseDouble(number.replace(',', '.')) * multiplier);
        } catch (NumberFormatException ex) {
            return UNKNOWN;
        }
    }
}

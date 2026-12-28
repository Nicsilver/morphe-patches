package app.morphe.extension.youtube.patches.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass.*;

public class ShortEngagementTest {

    private static final String VIDEO_ID = "cEPM0VKuppU";
    private static final String LIKE_STATUS_ENTITY_KEY = "EgtjRVBNMFZLdXBwVSA-KAE%3D";

    private static VideoActionBarItemContent likeButton(String title) {
        return VideoActionBarItemContent.newBuilder()
                .setLikeButton(LikeButtonViewModel.newBuilder()
                        .setLikeStatusEntityKey(LIKE_STATUS_ENTITY_KEY)
                        .setToggleButtonViewModel(ToggleButtonViewModelHolder.newBuilder()
                                .setToggleButtonViewModel(ToggleButtonViewModel.newBuilder()
                                        .setDefaultButtonViewModel(ButtonViewModelHolder.newBuilder()
                                                .setButtonViewModel(ButtonViewModel.newBuilder().setTitle(title))))))
                .build();
    }

    private static VideoActionBarItemContent button(String id, String title) {
        return VideoActionBarItemContent.newBuilder()
                .setButton(ButtonViewModel.newBuilder().setTargetId(id).setTitle(title))
                .build();
    }

    private static VideoActionBarItemContent inItem(VideoActionBarItemContent button) {
        return VideoActionBarItemContent.newBuilder()
                .setReelActionBarItem(ReelActionBarItem.newBuilder().setButton(button))
                .build();
    }

    private static ReelActionBarViewModel actionBar(VideoActionBarItemContent... buttons) {
        ReelActionBarViewModel.Builder builder = ReelActionBarViewModel.newBuilder();
        for (VideoActionBarItemContent button : buttons) builder.addButtons(button);
        return builder.build();
    }

    private static byte[] element(LockupViewModelHolder.Builder viewModel) {
        ElementModel model = ElementModel.newBuilder()
                .setLockupModel(LockupModel.newBuilder().setViewModel(viewModel))
                .build();
        return Element.newBuilder()
                .setType(ElementType.newBuilder()
                        .setComponentType(ComponentType.newBuilder().setModel(model)))
                .build()
                .toByteArray();
    }

    @Test
    public void readsCountsOfOverlay() throws Exception {
        byte[] bytes = element(LockupViewModelHolder.newBuilder()
                .setReelPlayerOverlayViewModel(ReelPlayerOverlayViewModel.newBuilder()
                        .setActionBar(ReelActionBar.newBuilder().setReelActionBarViewModel(actionBar(
                                VideoActionBarItemContent.newBuilder()
                                        .setLikeDislikeButtons(VideoActionBarLikeDislike.newBuilder()
                                                .setLikeButton(likeButton("1.2K")))
                                        .build(),
                                button("id.reel_comment_button", "276"),
                                button("id.reel_share_button", "Share"))))));

        assertEquals(new ShortEngagement(VIDEO_ID, 1200, 276), ShortEngagement.parse(bytes));
    }

    @Test
    public void readsCountsOfOlderActionBar() throws Exception {
        byte[] bytes = element(LockupViewModelHolder.newBuilder()
                .setReelActionBarViewModel(actionBar(
                        inItem(likeButton("Like")), inItem(button("id.reel_comment_button", "3")))));

        assertEquals(new ShortEngagement(VIDEO_ID, ShortEngagement.UNKNOWN, 3), ShortEngagement.parse(bytes));
    }

    @Test
    public void ignoresOtherElements() throws Exception {
        assertNull(ShortEngagement.parse(element(LockupViewModelHolder.newBuilder())));
        assertNull(ShortEngagement.parse(new byte[0]));
    }

    @Test
    public void parsesCounts() {
        assertEquals(0, ShortEngagement.parseCount("0"));
        assertEquals(276, ShortEngagement.parseCount("276"));
        assertEquals(1234, ShortEngagement.parseCount("1,234"));
        assertEquals(1234, ShortEngagement.parseCount("1.234"));
        assertEquals(1234, ShortEngagement.parseCount("1\u00A0234"));
        assertEquals(12_000, ShortEngagement.parseCount("12K"));
        assertEquals(1200, ShortEngagement.parseCount("1,2\u00A0t"));
        assertEquals(3_400_000, ShortEngagement.parseCount("3.4M"));
        assertEquals(1_200_000, ShortEngagement.parseCount("1,2 mio."));
        assertEquals(ShortEngagement.UNKNOWN, ShortEngagement.parseCount(""));
        assertEquals(ShortEngagement.UNKNOWN, ShortEngagement.parseCount("Like"));
    }

    @Test
    public void comparesOnlyKnownCounts() {
        assertTrue(new ShortEngagement(VIDEO_ID, 999, 20).isBelow(1000, 20));
        assertTrue(new ShortEngagement(VIDEO_ID, 1000, 19).isBelow(1000, 20));
        assertFalse(new ShortEngagement(VIDEO_ID, 1000, 20).isBelow(1000, 20));
        assertFalse(new ShortEngagement(VIDEO_ID, -1, -1).isBelow(1000, 20));
        assertFalse(new ShortEngagement(VIDEO_ID, 0, 0).isBelow(0, 0));
        assertFalse(new ShortEngagement(VIDEO_ID, 0, 20).isBelow(0, 20));
        assertTrue(new ShortEngagement(VIDEO_ID, 5000, 19).isBelow(0, 20));
    }
}

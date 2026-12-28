package app.morphe.patches.youtube.layout.shortsoverlay

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patches.shared.misc.settings.preference.SwitchPreference
import app.morphe.patches.shared.misc.settings.preference.seekBarPreference
import app.morphe.patches.youtube.layout.statusbar.hideStatusBarPatch
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.navigation.hookNavigationButtonCreated
import app.morphe.patches.youtube.misc.navigation.navigationBarHookPatch
import app.morphe.patches.youtube.misc.playertype.ReelWatchPagerFingerprint
import app.morphe.patches.youtube.misc.playertype.playerTypeHookPatch
import app.morphe.patches.youtube.misc.settings.PreferenceScreen
import app.morphe.patches.youtube.misc.settings.settingsPatch
import app.morphe.patches.youtube.misc.toolbar.hookToolBar
import app.morphe.patches.youtube.misc.toolbar.toolBarHookPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val EXTENSION_CLASS = "Lapp/morphe/extension/youtube/patches/DimShortsOverlayPatch;"

@Suppress("unused")
val dimShortsOverlayPatch = patch(
    name = "Dim Shorts overlay",
    description = "Adds options to reduce the brightness of the Shorts overlay and to hide the status bar " +
            "in the Shorts player, to prevent OLED burn-in.",
) {
    dependsOn(
        // Has the hook of the top padding of the Shorts player.
        hideStatusBarPatch,
        navigationBarHookPatch,
        playerTypeHookPatch,
        settingsPatch,
        sharedExtensionPatch,
        toolBarHookPatch,
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        PreferenceScreen.SHORTS_PLAYER_OVERLAY.addPreferences(
            seekBarPreference("morphe_shorts_overlay_opacity"),
            SwitchPreference("morphe_shorts_immersive_mode", summary = true)
        )

        hookToolBar("$EXTENSION_CLASS->dimShortsToolbarButton")

        hookNavigationButtonCreated(EXTENSION_CLASS)

        ReelWatchPagerFingerprint.let {
            // Other patches add instructions to the same method.
            it.clearMatch()
            it.method.apply {
                val index = it.instructionMatches.last().index
                val register = getInstruction<OneRegisterInstruction>(index).registerA

                addInstruction(
                    index + 1,
                    "invoke-static { v$register }, $EXTENSION_CLASS->dimShortsPlayerOverlay(Landroid/view/View;)V"
                )
            }
        }

        ReelPlayerViewMeasureFingerprint.let {
            it.method.apply {
                val index = it.instructionMatches.first().index
                val instruction = getInstruction<TwoRegisterInstruction>(index)
                val zoomRegister = instruction.registerA
                val playerRegister = instruction.registerB

                addInstructions(
                    index + 1,
                    """
                        invoke-static { v$zoomRegister, v${zoomRegister + 1}, v$playerRegister }, $EXTENSION_CLASS->getMaxFillZoom(DLandroid/view/View;)D
                        move-result-wide v$zoomRegister
                    """
                )
            }
        }
    }
}

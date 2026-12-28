package app.morphe.patches.youtube.layout.shortsengagement

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patches.shared.misc.proto.hookElement
import app.morphe.patches.shared.misc.settings.preference.InputType
import app.morphe.patches.shared.misc.settings.preference.PreferenceCategory
import app.morphe.patches.shared.misc.settings.preference.PreferenceScreenPreference.Sorting
import app.morphe.patches.shared.misc.settings.preference.SwitchPreference
import app.morphe.patches.shared.misc.settings.preference.TextPreference
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.playertype.ReelWatchPagerFingerprint
import app.morphe.patches.youtube.misc.playertype.playerTypeHookPatch
import app.morphe.patches.youtube.misc.proto.elementProtoParserHookPatch
import app.morphe.patches.youtube.misc.settings.PreferenceScreen
import app.morphe.patches.youtube.misc.settings.settingsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.patches.youtube.video.information.videoInformationPatch
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val EXTENSION_CLASS = "Lapp/morphe/extension/youtube/patches/SkipLowEngagementShortsPatch;"

@Suppress("unused")
val skipLowEngagementShortsPatch = patch(
    name = "Skip low engagement Shorts",
    description = "Adds options to automatically skip Shorts with few likes or comments.",
) {
    dependsOn(
        elementProtoParserHookPatch,
        playerTypeHookPatch,
        settingsPatch,
        sharedExtensionPatch,
        videoInformationPatch,
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        PreferenceScreen.SHORTS.addPreferences(
            PreferenceCategory(
                titleKey = "morphe_skip_low_engagement_shorts_category_title",
                sorting = Sorting.UNSORTED,
                preferences = setOf(
                    SwitchPreference("morphe_skip_low_engagement_shorts", summary = true),
                    TextPreference("morphe_shorts_min_likes", inputType = InputType.NUMBER),
                    TextPreference("morphe_shorts_min_comments", inputType = InputType.NUMBER)
                )
            )
        )

        // Other hooks can remove the action buttons from the element.
        hookElement("$EXTENSION_CLASS->onElementLoaded", beforeOtherHooks = true)

        ReelWatchPagerFingerprint.let {
            // Other patches add instructions to the same method.
            it.clearMatch()
            it.method.apply {
                val index = it.instructionMatches.last().index
                val register = getInstruction<OneRegisterInstruction>(index).registerA

                addInstruction(
                    index + 1,
                    "invoke-static { v$register }, $EXTENSION_CLASS->onShortsPlayerCreated(Landroid/view/View;)V"
                )
            }
        }
    }
}

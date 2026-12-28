package app.morphe.patches.youtube.layout.shortsoverlay

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.opcode
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode

internal object ReelPlayerViewMeasureFingerprint : Fingerprint(
    definingClass = "Lcom/google/android/libraries/youtube/reel/internal/player/ReelPlayerView;",
    name = "onMeasure",
    returnType = "V",
    parameters = listOf("I", "I"),
    filters = listOf(
        // Largest zoom to fill the player.
        fieldAccess(opcode = Opcode.IGET_WIDE, definingClass = "this", type = "D"),
        opcode(Opcode.CMPL_DOUBLE, location = MatchAfterImmediately()),
        string("ASPECT_FILL")
    )
)

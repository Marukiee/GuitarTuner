package nl.markmaaktmedia.guitartuner.ui.theme

import androidx.compose.runtime.Composable
import nl.markmaaktmedia.markupdate.ui.UpdateCardStyle

/** How the shared update card and update bar dress in this app: the squircle of the other cards, and the in-tune green for the check. */
@Composable
internal fun tunerUpdateStyle() = UpdateCardStyle(
    shape = CardSquircle,
    successColor = LocalTunerSignals.current.inTune,
)

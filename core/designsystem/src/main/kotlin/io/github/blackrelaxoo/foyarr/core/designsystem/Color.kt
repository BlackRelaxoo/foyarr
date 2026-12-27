package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.compose.ui.graphics.Color

/** Colours from the design spec. */
object FoyarrColors {
    val Background = Color(0xFF000000)
    val Text = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFE2E2E2)
    val TextMuted = Color(0xFFB4B4B4)
    val PrimaryButton = Color(0xFFFFFFFF)
    val OnPrimaryButton = Color(0xFF000000)
    val SecondaryButton = Color(0xFF3A3A3A)
    val PinKey = Color(0xFF2A2A2A)
    val FocusFrame = Color(0xFFFFFFFF)

    /**
     * "Champagne": what is active, or how far along something is. White shows where the focus is.
     * Not for the focus frame, placeholders, ratings or errors.
     */
    val Accent = Color(0xFFD6B98A)
    val OnAccent = Color(0xFF000000)

    /** Chosen in the settings instead of champagne. */
    val AccentGreen = Color(0xFF4CD6A0)
    val AccentPurple = Color(0xFFB9A2F0)
    val AccentBlue = Color(0xFF74B9FF)

    /** The light letters of the logo; "rr" is in [Accent]. */
    val LogoLight = Color(0xFFF4ECDF)

    /** Profile tile colours, assigned in this order. */
    val Profile = listOf(
        Color(0xFF3F6FB5),
        Color(0xFFB5532B),
        Color(0xFF3F7A5F),
        Color(0xFF2F7480),
        Color(0xFF8A6420),
    )
}

package io.github.blackrelaxoo.foyarr.common

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * True on every screen of a kids' profile (IDEAS C4): large tiles, less text, and nothing that
 * deletes, manages or asks. What the child may watch is Jellyfin's parental control, on the server.
 */
val LocalKids = staticCompositionLocalOf { false }

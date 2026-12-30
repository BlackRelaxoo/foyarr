package io.github.blackrelaxoo.foyarr.profiles

import android.graphics.Bitmap
import android.util.LruCache
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** One of Foyarr's own profile pictures on one of its grounds; [toString] is what is stored. */
data class AvatarChoice(val avatar: Avatar, val ground: AvatarGround = AvatarGround.BLACK) {
    override fun toString() = "${avatar.name}/${ground.name}"

    companion object {
        /** Null for a picture this version does not know. */
        fun of(stored: String?): AvatarChoice? {
            val parts = stored?.split('/') ?: return null
            val avatar = Avatar.entries.firstOrNull { it.name == parts[0] } ?: return null
            return AvatarChoice(avatar, AvatarGround.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: AvatarGround.BLACK)
        }
    }
}

/** What a kids' profile can choose: its own ones and the quiet ones; never a cigar or the like, and no coffee. */
val Avatar.forKids: Boolean get() = group == AvatarGroup.KIDS || (group == AvatarGroup.CALM && this != Avatar.CUP)

/** Draws the pictures: once per size into a bitmap, because a slow TV would otherwise work out every line again. */
object AvatarDrawing {
    private val drawn = LruCache<String, ImageBitmap>(80)

    fun bitmap(choice: AvatarChoice, pixels: Int): ImageBitmap {
        val key = "$choice/$pixels"
        return drawn.get(key) ?: draw(choice, pixels).also { drawn.put(key, it) }
    }

    /** For Jellyfin: large enough for every client. */
    fun png(choice: AvatarChoice, pixels: Int = 512): ByteArray =
        ByteArrayOutputStream().also { draw(choice, pixels).asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    private fun draw(choice: AvatarChoice, pixels: Int): ImageBitmap {
        val bitmap = ImageBitmap(pixels, pixels)
        val ground = Color(choice.ground.argb)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(pixels.toFloat(), pixels.toFloat())) {
            drawRect(ground)
            scale(pixels / 100f, Offset.Zero) {
                shapesOf(choice.avatar).forEach { shape ->
                    val colour = when (shape.colour) {
                        AvatarColour.LIGHT -> FoyarrColors.LogoLight
                        AvatarColour.CHAMPAGNE -> FoyarrColors.Accent
                        AvatarColour.GROUND -> ground
                    }
                    val path = PathParser().parsePathString(shape.path).toPath()
                    if (shape.line > 0) drawPath(path, colour, style = Stroke(shape.line, cap = StrokeCap.Round, join = StrokeJoin.Round)) else drawPath(path, colour)
                }
            }
        }
        return bitmap
    }
}

@Composable
fun AvatarPicture(choice: AvatarChoice, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().drawWithCache {
            val bitmap = AvatarDrawing.bitmap(choice, max(size.width, size.height).toInt().coerceAtLeast(1))
            onDrawBehind { drawImage(bitmap) }
        },
    )
}

/** How far a chosen picture got. */
enum class AvatarSaved {
    /** Jellyfin has it, so other apps show it too. */
    EVERYWHERE,

    /** The server does not let this user change the picture: only on this TV. */
    ONLY_HERE,

    /** The server did not answer: only on this TV, until it is chosen again. */
    NO_ANSWER,
}

@StringRes
fun nameOf(avatar: Avatar): Int = when (avatar) {
    Avatar.REEL -> R.string.avatar_reel
    Avatar.POPCORN -> R.string.avatar_popcorn
    Avatar.MOON -> R.string.avatar_moon
    Avatar.FOX -> R.string.avatar_fox
    Avatar.MOUNTAIN -> R.string.avatar_mountain
    Avatar.WAVE -> R.string.avatar_wave
    Avatar.CLAPPER -> R.string.avatar_clapper
    Avatar.PLANET -> R.string.avatar_planet
    Avatar.BOAT -> R.string.avatar_boat
    Avatar.LIGHTHOUSE -> R.string.avatar_lighthouse
    Avatar.BALLOON -> R.string.avatar_balloon
    Avatar.PINE -> R.string.avatar_pine
    Avatar.TICKET -> R.string.avatar_ticket
    Avatar.CUP -> R.string.avatar_cup
    Avatar.CAMPFIRE -> R.string.avatar_campfire
    Avatar.WHALE -> R.string.avatar_whale
    Avatar.PIG -> R.string.avatar_pig
    Avatar.CAT -> R.string.avatar_cat
    Avatar.SLOTH -> R.string.avatar_sloth
    Avatar.RACCOON -> R.string.avatar_raccoon
    Avatar.OWL -> R.string.avatar_owl
    Avatar.DOG -> R.string.avatar_dog
    Avatar.DUCK -> R.string.avatar_duck
    Avatar.HEDGEHOG -> R.string.avatar_hedgehog
    Avatar.BEAR -> R.string.avatar_bear
    Avatar.BUNNY -> R.string.avatar_bunny
    Avatar.ROCKET -> R.string.avatar_rocket
    Avatar.OCTOPUS -> R.string.avatar_octopus
    Avatar.DINO -> R.string.avatar_dino
    Avatar.PENGUIN -> R.string.avatar_penguin
    Avatar.SNAIL -> R.string.avatar_snail
    Avatar.CHICK -> R.string.avatar_chick
}

@StringRes
fun nameOf(ground: AvatarGround): Int = when (ground) {
    AvatarGround.BLACK -> R.string.ground_black
    AvatarGround.NIGHT -> R.string.ground_night
    AvatarGround.FOREST -> R.string.ground_forest
    AvatarGround.PLUM -> R.string.ground_plum
    AvatarGround.EARTH -> R.string.ground_earth
}

package io.github.blackrelaxoo.foyarr.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.PlayRequest
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.player.DeviceProfiles
import io.github.blackrelaxoo.foyarr.core.player.LocalStreamServer
import io.github.blackrelaxoo.foyarr.core.player.PlayOptions
import io.github.blackrelaxoo.foyarr.core.player.PlaybackApi
import io.github.blackrelaxoo.foyarr.core.player.PlaybackStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The intent for another player app, and how to read where it stopped. The common TV players
 * (MX Player, Just Player, mpv, VLC) take a title and a start position and give the position back.
 */
object ExternalPlayer {
    private const val VLC = "org.videolan.vlc"

    fun intent(context: Context, url: String, title: String, startMs: Long): Intent {
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*")
            .putExtra("title", title)
            .putExtra("return_result", true)
        // VLC reads the position as a long, the others (MX Player API) as an int.
        val target = intent.resolveActivity(context.packageManager)?.packageName
        return if (target == VLC) intent.putExtra("position", startMs).putExtra("from_start", startMs == 0L) else intent.putExtra("position", startMs.toInt())
    }

    /** Where the other app stopped; null when it did not say. At the end: the full length. */
    @Suppress("DEPRECATION") // Bundle.get: the apps disagree on int or long.
    fun position(result: Intent?, durationMs: Long?): Long? {
        val extras = result?.extras ?: return null
        if (extras.getString("end_by") == "playback_completion" && durationMs != null) return durationMs
        return extras.get("extra_position")?.let { (it as? Number)?.toLong() }
            ?: extras.get("position")?.let { (it as? Number)?.toLong() }
    }
}

private class ExternalSession(val api: PlaybackApi, val stream: PlaybackStream, val server: LocalStreamServer)

/**
 * Plays [request] in another app (setting "Video player"). The other app never gets the sign-in:
 * it gets a local address ([LocalStreamServer]) that lives only while it plays. Start and stop
 * are reported to the server; where the other app stopped becomes the resume position.
 */
@Composable
fun ExternalPlayback(container: AppContainer, app: AppViewModel, profile: Profile, request: PlayRequest) {
    val context = LocalContext.current
    var session by remember { mutableStateOf<ExternalSession?>(null) }
    var problem by remember { mutableStateOf<Int?>(null) }
    fun finish(positionMs: Long?) {
        val current = session
        session = null
        if (current == null) return app.playbackEnded(profile.id, request.itemId, null)
        current.server.stop()
        val reports = container.backgroundScope.launch { current.api.reportStopped(current.stream, positionMs ?: request.startMs) }
        app.playbackEnded(profile.id, request.itemId, reports)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val duration = session?.stream?.runTimeTicks?.takeIf { it > 0 }?.div(10_000)
        finish(ExternalPlayer.position(result.data, duration))
    }
    LaunchedEffect(request) {
        val api = container.playback(profile) ?: return@LaunchedEffect app.backToProfiles(profile.id)
        val device = container.settings.device.value
        val stream = try {
            val home = api.onHomeNetwork()
            api.open(
                request.itemId,
                request.startMs,
                DeviceProfiles.external(),
                PlayOptions(request.mediaSourceId, request.audioIndex, request.subtitleIndex, maxBitrate = if (home) device.homeBitrate else device.awayBitrate),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: ProxyExpiredException) {
            return@LaunchedEffect app.playbackInterrupted(profile.id, request, request.startMs)
        } catch (e: Exception) {
            AppLog.w("ExternalPlayer", "PlaybackInfo failed: ${e::class.simpleName}")
            problem = R.string.external_failed
            return@LaunchedEffect
        }
        val server = LocalStreamServer(container.httpClient, stream.url)
        val intent = ExternalPlayer.intent(context, server.url, request.name, request.startMs)
        session = ExternalSession(api, stream, server)
        try {
            launcher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            server.stop()
            session = null
            problem = R.string.external_no_app
            return@LaunchedEffect
        }
        api.reportStart(stream, request.startMs, paused = false)
    }
    // The address lives only while the other app plays.
    DisposableEffect(Unit) { onDispose { session?.server?.stop() } }
    BackHandler { finish(null) }
    Box(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("external-player"), contentAlignment = Alignment.Center) {
        Text(
            problem?.let { if (it == R.string.external_no_app) stringResource(it) else stringResource(it, request.name) } ?: stringResource(R.string.external_playing, request.name),
            style = FoyarrType.Step,
            color = if (problem != null) FoyarrColors.Text else FoyarrColors.TextSecondary,
            modifier = Modifier.padding(horizontal = FoyarrDimens.SideMargin).testTag(if (problem != null) "external-problem" else "external-playing"),
        )
    }
}

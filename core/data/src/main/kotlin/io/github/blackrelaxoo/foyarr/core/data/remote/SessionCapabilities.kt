package io.github.blackrelaxoo.foyarr.core.data.remote

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.model.api.ClientCapabilitiesDto
import org.jellyfin.sdk.model.api.MediaType

/** Tells the server what this TV can be asked to do, so the dashboard and other apps offer it. */
class SessionCapabilities(apis: JellyfinApiFactory, address: ServerAddress, token: String) {
    private val api = apis.create(address, token)

    /** [music]: the profile may use music. [volume]: apps may change this TV's volume. Throws when the server did not take it. */
    suspend fun report(music: Boolean, volume: Boolean) {
        api.sessionApi.postFullCapabilities(
            data = ClientCapabilitiesDto(
                playableMediaTypes = if (music) listOf(MediaType.VIDEO, MediaType.AUDIO) else listOf(MediaType.VIDEO),
                supportedCommands = RemoteCommand.supported(volume),
                supportsMediaControl = true,
                // The device id stays the same, so the server recognises this TV.
                supportsPersistentIdentifier = true,
            ),
        )
    }
}

package io.github.blackrelaxoo.foyarr.core.data.jellyfin

import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallengeException
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.sdk.api.client.HttpMethod
import org.jellyfin.sdk.api.client.RawResponse
import org.jellyfin.sdk.api.sockets.SocketApi
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.authenticationApi
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.okhttp.OkHttpFactory
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo
import org.jellyfin.sdk.model.FileInfo
import org.jellyfin.sdk.model.api.AuthenticateUserByName
import org.jellyfin.sdk.model.api.AuthenticationResult
import org.jellyfin.sdk.model.api.QuickConnectDto
import org.jellyfin.sdk.model.serializer.toUUID

/**
 * Creates Jellyfin SDK clients on top of the app's single [OkHttpClient], so the SDK's calls get
 * the same cookies, custom headers, proxy-challenge check and redacted logging as everything else.
 *
 * `Jellyfin`/`JellyfinOptions` are not used: on Android they insist on a `Context` only to guess
 * device information, which Foyarr supplies itself.
 */
class JellyfinApiFactory(
    httpClient: OkHttpClient,
    private val identity: ClientIdentity,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val factory = OkHttpFactory(httpClient)

    fun create(address: ServerAddress, accessToken: String? = null): ApiClient = OffMainApiClient(
        factory.create(
            baseUrl = address.toString().trimEnd('/'),
            accessToken = accessToken,
            clientInfo = ClientInfo(identity.clientName, identity.clientVersion),
            deviceInfo = DeviceInfo(identity.deviceId, identity.deviceName),
            httpClientOptions = HttpClientOptions(),
            socketConnectionFactory = factory,
        ),
        io,
    )
}

/**
 * Runs every SDK request on [io], whoever calls it. The SDK waits for the answer off the caller's
 * thread, but then reads the body on it; called from a screen's main thread, Android stops that
 * read with NetworkOnMainThreadException (0.3.0-alpha.1: every home row failed this way).
 */
internal class OffMainApiClient(private val delegate: ApiClient, private val io: CoroutineDispatcher) : ApiClient() {
    override val baseUrl: String? get() = delegate.baseUrl
    override val accessToken: String? get() = delegate.accessToken
    override val clientInfo: ClientInfo get() = delegate.clientInfo
    override val deviceInfo: DeviceInfo get() = delegate.deviceInfo
    override val httpClientOptions: HttpClientOptions get() = delegate.httpClientOptions
    override val webSocket: SocketApi get() = delegate.webSocket

    override fun update(baseUrl: String?, accessToken: String?, clientInfo: ClientInfo, deviceInfo: DeviceInfo) =
        delegate.update(baseUrl, accessToken, clientInfo, deviceInfo)

    override fun createUrl(pathTemplate: String, pathParameters: Map<String, Any?>, queryParameters: Map<String, Any?>, ignorePathParameters: Boolean): String =
        delegate.createUrl(pathTemplate, pathParameters, queryParameters, ignorePathParameters)

    override suspend fun request(
        method: HttpMethod,
        pathTemplate: String,
        pathParameters: Map<String, Any?>,
        queryParameters: Map<String, Any?>,
        requestBody: Any?,
    ): RawResponse = withContext(io) { delegate.request(method, pathTemplate, pathParameters, queryParameters, requestBody) }
}

/** A Jellyfin user right after signing in. */
data class SignedInUser(
    val id: String,
    val serverId: String,
    val name: String,
    val imageTag: String?,
    val token: String,
) {
    override fun toString(): String = "SignedInUser(<redacted>)"
}

sealed interface AccountResult<out T> {
    data class Success<T>(val value: T) : AccountResult<T>
    data object WrongCredentials : AccountResult<Nothing>
    data object ProxyExpired : AccountResult<Nothing>
    data object NotAllowed : AccountResult<Nothing>
    data class Failed(val reason: String) : AccountResult<Nothing>
}

data class QuickConnectStart(val code: String, val secret: String) {
    override fun toString(): String = "QuickConnectStart(<redacted>)"
}

/** Jellyfin user sign-in and sign-out for one server. Behind an interface for tests. */
interface JellyfinAccounts {
    suspend fun signIn(user: String, password: String): AccountResult<SignedInUser>
    suspend fun quickConnectEnabled(): Boolean
    suspend fun startQuickConnect(): AccountResult<QuickConnectStart>

    /** True once the code was approved on another device. */
    suspend fun quickConnectApproved(secret: String): AccountResult<Boolean>
    suspend fun finishQuickConnect(secret: String): AccountResult<SignedInUser>

    /**
     * Stores [png] as the picture of the user [id], whose [token] this is. Returns Jellyfin's tag for it;
     * [AccountResult.NotAllowed] when the server does not let the user change it.
     */
    suspend fun setPicture(id: String, token: String, png: ByteArray): AccountResult<String>

    /** Ends this token's session on the server. Best effort: failures are logged, not thrown. */
    suspend fun signOut(token: String)
}

class SdkJellyfinAccounts(private val apis: JellyfinApiFactory, private val address: ServerAddress) : JellyfinAccounts {

    override suspend fun signIn(user: String, password: String): AccountResult<SignedInUser> = call("sign-in") {
        apis.create(address).authenticationApi.authenticateUserByName(AuthenticateUserByName(username = user, pw = password)).content.toUser()
    }

    override suspend fun quickConnectEnabled(): Boolean =
        (call("quick connect check") { apis.create(address).authenticationApi.getQuickConnectEnabled().content } as? AccountResult.Success)?.value == true

    override suspend fun startQuickConnect(): AccountResult<QuickConnectStart> = call("quick connect") {
        val result = apis.create(address).authenticationApi.initiateQuickConnect().content
        AppLog.registerSecret(result.secret)
        AppLog.registerSecret(result.code)
        QuickConnectStart(result.code, result.secret)
    }

    override suspend fun quickConnectApproved(secret: String): AccountResult<Boolean> = call("quick connect state") {
        apis.create(address).authenticationApi.getQuickConnectState(secret).content.authenticated
    }

    override suspend fun finishQuickConnect(secret: String): AccountResult<SignedInUser> = call("quick connect sign-in") {
        apis.create(address).authenticationApi.authenticateWithQuickConnect(QuickConnectDto(secret = secret)).content.toUser()
    }

    override suspend fun setPicture(id: String, token: String, png: ByteArray): AccountResult<String> = call("profile picture") {
        val api = apis.create(address, token)
        // Jellyfin wants the picture as Base64 text, under the type of the picture itself.
        api.imageApi.postUserImage(id.toUUID(), FileInfo(java.util.Base64.getEncoder().encode(png), "image/png"))
        requireNotNull(api.userApi.getCurrentUser().content.primaryImageTag) { "No picture after storing it" }
    }

    override suspend fun signOut(token: String) {
        val result = call("sign-out") { apis.create(address, token).sessionApi.reportSessionEnded() }
        if (result !is AccountResult.Success) AppLog.w(TAG, "Server sign-out failed; the token is deleted here anyway")
    }

    private fun AuthenticationResult.toUser(): SignedInUser {
        val token = requireNotNull(accessToken) { "No access token" }
        AppLog.registerSecret(token)
        val user = requireNotNull(user) { "No user" }
        return SignedInUser(
            id = user.id.toString().replace("-", ""),
            serverId = serverId ?: user.serverId.orEmpty(),
            name = user.name.orEmpty(),
            imageTag = user.primaryImageTag,
            token = token,
        )
    }

    private suspend fun <T> call(what: String, block: suspend () -> T): AccountResult<T> = try {
        AccountResult.Success(block())
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        when {
            e.proxyChallenge() -> AccountResult.ProxyExpired.also { AppLog.w(TAG, "$what: proxy asks for a new sign-in") }
            e is InvalidStatusException && e.status == 401 -> AccountResult.WrongCredentials
            e is InvalidStatusException && e.status == 403 -> AccountResult.NotAllowed
            else -> AccountResult.Failed(e::class.simpleName ?: "error").also { AppLog.w(TAG, "$what failed", e) }
        }
    }

    private companion object {
        const val TAG = "JellyfinAccounts"
    }
}

/** True if [this] or one of its causes is the proxy asking for a new sign-in. */
fun Throwable.proxyChallenge(): Boolean = generateSequence(this) { it.cause }.take(8).any { it is ProxyChallengeException }

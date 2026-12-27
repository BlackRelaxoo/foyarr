package io.github.blackrelaxoo.foyarr.core.auth.pairing

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the phone page shows. Sent encrypted from the TV to the phone. */
@Serializable
sealed interface PhoneScreen {
    /** Nothing to do on the phone right now, for example while the TV shows something else. */
    @Serializable @SerialName("idle")
    data object Idle : PhoneScreen

    /** The TV is busy, for example loading the proxy page. */
    @Serializable @SerialName("working")
    data class Working(val message: String? = null) : PhoneScreen

    @Serializable @SerialName("server_address")
    data class ServerAddress(val error: String? = null, val value: String? = null) : PhoneScreen

    /** A proxy login step, read from the page in the TV's WebView. */
    @Serializable @SerialName("form")
    data class Form(
        val step: Int,
        val purpose: String? = null,
        val title: String? = null,
        val message: String? = null,
        val fields: List<Field>,
        val buttons: List<Button> = emptyList(),
        val error: String? = null,
    ) : PhoneScreen

    /** The page could not be read. The TV shows it full screen and the phone is a keyboard. */
    @Serializable @SerialName("remote_keyboard")
    data class RemoteKeyboard(val reason: String? = null) : PhoneScreen

    /** Google sign-in, passkeys or HTTP basic auth: cannot work here. */
    @Serializable @SerialName("unsupported")
    data class Unsupported(val reason: String) : PhoneScreen

    @Serializable @SerialName("jellyfin_login")
    data class JellyfinLogin(
        val serverName: String? = null,
        val error: String? = null,
        val quickConnect: Boolean = false,
    ) : PhoneScreen

    @Serializable @SerialName("quick_connect")
    data class QuickConnect(val code: String) : PhoneScreen

    @Serializable @SerialName("done")
    data class Done(val message: String? = null) : PhoneScreen

    /** The phone is a remote control (IDEAS C1). [title] and the rest only while something plays. */
    @Serializable @SerialName("remote")
    data class Remote(val title: String? = null, val playing: Boolean = false, val positionMs: Long = 0, val durationMs: Long = 0) : PhoneScreen

    @Serializable @SerialName("error")
    data class Error(val message: String) : PhoneScreen
}

@Serializable
data class Field(
    val id: String,
    /** email, code, password, text or number */
    val kind: String,
    val label: String? = null,
    val placeholder: String? = null,
    val autocomplete: String? = null,
    /** Maximum length the page allows, for example 6 for a six-digit code. */
    val length: Int? = null,
)

@Serializable
data class Button(val id: String, val label: String, val primary: Boolean = false)

/** What the phone sends. Encrypted. */
@Serializable
sealed interface PhoneAction {
    @Serializable @SerialName("hello")
    data class Hello(val lang: String? = null) : PhoneAction

    @Serializable @SerialName("poll")
    data object Poll : PhoneAction

    @Serializable @SerialName("server_address")
    data class ServerAddress(val value: String) : PhoneAction

    @Serializable @SerialName("submit_form")
    data class SubmitForm(val step: Int, val values: Map<String, String>, val button: String? = null) : PhoneAction

    @Serializable @SerialName("type_text")
    data class TypeText(val text: String) : PhoneAction

    @Serializable @SerialName("next_field")
    data object NextField : PhoneAction

    @Serializable @SerialName("submit")
    data object Submit : PhoneAction

    @Serializable @SerialName("jellyfin_login")
    data class JellyfinLogin(val user: String, val password: String) : PhoneAction

    @Serializable @SerialName("quick_connect")
    data object StartQuickConnect : PhoneAction

    /** A key of the phone's remote control. */
    @Serializable @SerialName("key")
    data class Key(val key: RemoteKey) : PhoneAction

    /** The phone's seek bar. */
    @Serializable @SerialName("seek")
    data class Seek(val positionMs: Long) : PhoneAction

    /** "Disconnect" on the phone. */
    @Serializable @SerialName("bye")
    data object Bye : PhoneAction

    @Serializable @SerialName("download_log")
    data object DownloadLog : PhoneAction
}

/** The keys the phone's remote control has. */
@Serializable
enum class RemoteKey {
    @SerialName("up") UP,
    @SerialName("down") DOWN,
    @SerialName("left") LEFT,
    @SerialName("right") RIGHT,
    @SerialName("ok") OK,

    /** OK held down: a title's menu. */
    @SerialName("hold") HOLD,
    @SerialName("back") BACK,
    @SerialName("menu") MENU,
    @SerialName("play_pause") PLAY_PAUSE,
    @SerialName("rewind") REWIND,
    @SerialName("forward") FORWARD,
    @SerialName("audio") AUDIO,
    @SerialName("subtitles") SUBTITLES,
}

/** The TV's answer to every encrypted request. */
@Serializable
data class PhoneReply(val screen: PhoneScreen, val log: String? = null, /** The TV's name, shown as "Connected to …". */ val tv: String? = null)

/** Connects the phone page to whatever screen the TV currently shows. */
interface PhoneBridge {
    fun screen(): PhoneScreen
    fun onAction(action: PhoneAction)
    fun exportLog(): String
}

internal val protocolJson = Json {
    classDiscriminator = "type"
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

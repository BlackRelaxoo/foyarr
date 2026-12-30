package io.github.blackrelaxoo.foyarr.core.data.profiles

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * One person on this TV: one Jellyfin user on the current server. The proxy session belongs to the
 * device and is shared; each profile has its own Jellyfin token, stored separately.
 */
@Serializable
data class Profile(
    /** The Jellyfin user id. */
    val id: String,
    val serverId: String,
    val name: String,
    /** Jellyfin's primary image tag, if the user has a profile picture. */
    val imageTag: String? = null,
    /** Index into the design's five profile colours, fixed when the profile is added. */
    val colorIndex: Int = 0,
    val pin: PinHash? = null,
    val pinLock: PinLock = PinLock(),
    val lastUsedAt: Long = 0,
    /** One of Foyarr's own pictures, chosen on this TV; the app knows the names. */
    val avatar: String? = null,
    /** The [imageTag] under which Jellyfin has the [avatar]; null: it is only on this TV. */
    val avatarTag: String? = null,
) {
    val locked: Boolean get() = pin != null
    val initial: String get() = name.trim().firstOrNull()?.uppercase() ?: "?"

    override fun toString(): String = "Profile(colour=$colorIndex, pin=${pin != null})"
}

sealed interface PinCheck {
    data object Right : PinCheck
    data class Wrong(val triesBeforeLock: Int, val lockedForMs: Long) : PinCheck
    data class LockedOut(val remainingMs: Long) : PinCheck
}

interface ProfileRepository {
    /** Profiles in the order they were added. */
    val profiles: StateFlow<List<Profile>>

    /** Adds a profile, or updates name, picture and token if this user is already here. */
    fun save(profile: Profile, token: String): Profile
    fun token(id: String): String?
    fun remove(id: String)
    fun removeAll()
    fun markUsed(id: String)
    fun setPin(id: String, pin: String?)

    /** One of Foyarr's own pictures; [tag] is Jellyfin's for it, or null when the server does not have it. */
    fun setAvatar(id: String, avatar: String, tag: String?)
    fun checkPin(id: String, pin: String): PinCheck

    /**
     * Whether [pin] is the PIN of one of [adults], asked from the kids' profile [kidId]. Wrong
     * tries lock only this question, never the adults' own profiles.
     */
    fun checkAdultPin(kidId: String, adults: List<String>, pin: String): PinCheck

    /** The profile to focus when the picker opens. */
    fun lastUsed(): Profile? = profiles.value.maxByOrNull { it.lastUsedAt }?.takeIf { it.lastUsedAt > 0 }
}

/** Keeps profiles and tokens in the encrypted [SecretStore]. */
class SecretProfileRepository(
    private val store: SecretStore,
    private val clock: () -> Moment = { Moment(System.currentTimeMillis()) },
    private val hashPin: (String) -> PinHash = { PinHasher.hash(it) },
) : ProfileRepository {
    private val state = MutableStateFlow(load())
    override val profiles: StateFlow<List<Profile>> = state.asStateFlow()

    @Synchronized
    override fun save(profile: Profile, token: String): Profile {
        val list = state.value
        val existing = list.firstOrNull { it.id == profile.id && it.serverId == profile.serverId }
        val saved = if (existing != null) {
            existing.copy(name = profile.name, imageTag = profile.imageTag).let {
                // Another picture in Jellyfin since then: that one counts again.
                if (it.avatarTag != null && it.avatarTag != it.imageTag) it.copy(avatar = null, avatarTag = null) else it
            }
        } else {
            profile.copy(colorIndex = nextColour(list))
        }
        store.putString(tokenKey(saved.id), token)
        write(if (existing != null) list.map { if (it.id == saved.id) saved else it } else list + saved)
        return saved
    }

    override fun token(id: String): String? = store.getString(tokenKey(id)).also(AppLog::registerSecret)

    @Synchronized
    override fun remove(id: String) {
        store.remove(tokenKey(id))
        write(state.value.filterNot { it.id == id })
    }

    @Synchronized
    override fun removeAll() {
        state.value.forEach { store.remove(tokenKey(it.id)) }
        write(emptyList())
    }

    @Synchronized
    override fun markUsed(id: String) = update(id) { it.copy(lastUsedAt = clock().clock) }

    @Synchronized
    override fun setPin(id: String, pin: String?) = update(id) { it.copy(pin = pin?.let(hashPin), pinLock = PinLock()) }

    @Synchronized
    override fun setAvatar(id: String, avatar: String, tag: String?) = update(id) { it.copy(avatar = avatar, avatarTag = tag, imageTag = tag ?: it.imageTag) }

    @Synchronized
    override fun checkPin(id: String, pin: String): PinCheck {
        val profile = state.value.firstOrNull { it.id == id } ?: return PinCheck.Wrong(0, 0)
        val stored = profile.pin ?: return PinCheck.Right
        val now = clock()
        profile.pinLock.remainingMs(now).let { if (it > 0) return PinCheck.LockedOut(it) }
        if (PinHasher.matches(pin, stored)) {
            if (profile.pinLock != PinLock()) update(id) { it.copy(pinLock = PinLock()) }
            return PinCheck.Right
        }
        val lock = profile.pinLock.afterFailure(now)
        update(id) { it.copy(pinLock = lock) }
        return PinCheck.Wrong(lock.triesBeforeLock(), lock.remainingMs(now))
    }

    @Synchronized
    override fun checkAdultPin(kidId: String, adults: List<String>, pin: String): PinCheck {
        val kid = state.value.firstOrNull { it.id == kidId } ?: return PinCheck.Wrong(0, 0)
        val now = clock()
        kid.pinLock.remainingMs(now).let { if (it > 0) return PinCheck.LockedOut(it) }
        val right = state.value.any { it.id in adults && it.pin?.let { stored -> PinHasher.matches(pin, stored) } == true }
        val lock = if (right) PinLock() else kid.pinLock.afterFailure(now)
        if (lock != kid.pinLock) update(kidId) { it.copy(pinLock = lock) }
        return if (right) PinCheck.Right else PinCheck.Wrong(lock.triesBeforeLock(), lock.remainingMs(now))
    }

    private fun update(id: String, change: (Profile) -> Profile) {
        write(state.value.map { if (it.id == id) change(it) else it })
    }

    private fun write(list: List<Profile>) {
        store.putString(KEY, json.encodeToString(ListSerializer(Profile.serializer()), list))
        state.value = list
    }

    private fun load(): List<Profile> {
        val text = store.getString(KEY) ?: return emptyList()
        return runCatching { json.decodeFromString(ListSerializer(Profile.serializer()), text) }.getOrDefault(emptyList())
    }

    /** The first of the five colours no profile uses yet, so neighbours differ. */
    private fun nextColour(list: List<Profile>): Int {
        val used = list.map { it.colorIndex }.toSet()
        return (0 until COLOURS).firstOrNull { it !in used } ?: (list.size % COLOURS)
    }

    private fun tokenKey(id: String) = "token-$id"

    companion object {
        const val COLOURS = 5
        private const val KEY = "profiles"
        private val json = Json { ignoreUnknownKeys = true }
    }
}

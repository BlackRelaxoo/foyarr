package io.github.blackrelaxoo.foyarr.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.blackrelaxoo.foyarr.BuildConfig
import io.github.blackrelaxoo.foyarr.core.data.settings.SettingsRepository
import io.github.blackrelaxoo.foyarr.core.data.update.AppUpdate
import io.github.blackrelaxoo.foyarr.core.data.update.Updates
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one switch of the update notice (IDEAS A2). On since the repository is public (2026-12-27): GitHub
 * shows releases of a private one to nobody. Debug builds stay off, they are not signed like a release.
 */
const val REPOSITORY_IS_PUBLIC = true

/** What the update screen, the rail's entry and the notice on Home show; [notice]: it is due. */
data class UpdateState(val available: AppUpdate? = null, val step: Step = Step.IDLE, val progress: Float = 0f, val notice: Boolean = false) {
    enum class Step { IDLE, CHECKING, UP_TO_DATE, NO_ANSWER, DOWNLOADING, INSTALLING, FAILED, NOT_ALLOWED }
}

/** Hands an APK to Android's installer; an interface so tests need no installer. */
interface UpdateInstaller {
    /** Whether the person allowed Foyarr to install apps. */
    fun allowed(): Boolean

    /** Opens the TV's setting for it; false when the TV has none. */
    fun openPermission(): Boolean

    /** Android asks the person itself; [failed] when it did not work or they said no. */
    suspend fun install(apk: File, failed: () -> Unit)
}

/** Looks for updates once a day, downloads and installs one when the person wants it. */
class AppUpdates(
    val enabled: Boolean,
    private val updates: Updates,
    private val settings: SettingsRepository,
    private val folder: File,
    private val installer: UpdateInstaller,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Whoever runs a test version hears of test versions, until they choose otherwise. */
    private val testVersion: Boolean = Updates.isTestVersion(BuildConfig.VERSION_NAME),
) {
    private val mutableState = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = mutableState.asStateFlow()
    private var checkedAt = 0L

    /** Quiet and at most once a day; called when the home screen shows. */
    fun checkDaily() {
        if (!enabled || clock() - checkedAt < DAY_MS) return
        checkedAt = clock()
        scope.launch { look(quiet = true) }
    }

    fun check() {
        if (!enabled || state.value.step in BUSY) return
        scope.launch { look(quiet = false) }
    }

    private suspend fun look(quiet: Boolean) {
        if (!quiet) mutableState.update { it.copy(step = UpdateState.Step.CHECKING) }
        try {
            val found = updates.newest(settings.device.value.updatePreReleases ?: testVersion)
            val step = if (found == null && !quiet) UpdateState.Step.UP_TO_DATE else UpdateState.Step.IDLE
            // A download that began meanwhile goes on as it is.
            mutableState.update { if (it.step in INSTALL) it else UpdateState(found, step, notice = quiet && found != null && !postponed(found)) }
        } catch (e: IOException) {
            AppLog.i(TAG, "No answer about updates: ${e::class.simpleName}")
            if (quiet) checkedAt = clock() - DAY_MS + PAUSE_MS else mutableState.update { it.copy(step = UpdateState.Step.NO_ANSWER) }
        }
    }

    /** "Later" was said to this version less than a day ago. */
    private fun postponed(update: AppUpdate): Boolean = settings.device.value.let { it.updateLater == update.version && clock() - it.updateLaterAt in 0 until DAY_MS }

    /** "Later": the rail's entry stays, the notice comes back after a day at the earliest. */
    fun later() {
        val update = state.value.available ?: return
        settings.updateDevice { it.copy(updateLater = update.version, updateLaterAt = clock()) }
        mutableState.update { it.copy(notice = false) }
    }

    /** One press: download, check, and hand over to Android. */
    fun install() {
        val update = state.value.available ?: return
        mutableState.update { it.copy(notice = false) }
        if (!enabled || state.value.step in BUSY) return
        if (!installer.allowed()) {
            mutableState.update { it.copy(step = UpdateState.Step.NOT_ALLOWED) }
            return
        }
        mutableState.update { it.copy(step = UpdateState.Step.DOWNLOADING, progress = 0f) }
        scope.launch {
            try {
                val apk = updates.download(update, folder) { part -> mutableState.update { it.copy(progress = part) } }
                mutableState.update { it.copy(step = UpdateState.Step.INSTALLING) }
                installer.install(apk) { mutableState.update { it.copy(step = UpdateState.Step.FAILED) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The network, a full disk, another key, or Android refusing in one of several ways.
                AppLog.w(TAG, "Update not installed: ${e::class.simpleName}")
                mutableState.update { it.copy(step = UpdateState.Step.FAILED) }
            }
        }
    }

    fun openPermission(): Boolean = installer.openPermission()

    private companion object {
        const val TAG = "Updates"
        const val DAY_MS = 24 * 60 * 60 * 1000L

        /** After no answer: the TV may just have started, and its network with it. */
        const val PAUSE_MS = 15 * 60 * 1000L
        val INSTALL = setOf(UpdateState.Step.DOWNLOADING, UpdateState.Step.INSTALLING)
        val BUSY = INSTALL + UpdateState.Step.CHECKING
    }
}

/** Android's own installer, through a session: it takes over as soon as the person agrees. */
class SystemInstaller(private val context: Context) : UpdateInstaller {
    override fun allowed(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    override fun openPermission(): Boolean {
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES else Settings.ACTION_SECURITY_SETTINGS
        val intents = listOf(Intent(action, Uri.parse("package:${context.packageName}")), Intent(action), Intent(Settings.ACTION_SETTINGS))
        return intents.any { intent -> runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    override suspend fun install(apk: File, failed: () -> Unit) = withContext(Dispatchers.IO) {
        if (!isSignedLikeThisApp(context, apk)) throw SecurityException("Not signed with the key of the installed app")
        val installer = context.packageManager.packageInstaller
        val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(context.packageName) })
        installer.openSession(id).use { session ->
            session.openWrite("foyarr", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val action = "${context.packageName}.UPDATE_RESULT"
            ContextCompat.registerReceiver(
                context,
                object : BroadcastReceiver() {
                    override fun onReceive(receiver: Context, intent: Intent) {
                        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                            PackageInstaller.STATUS_PENDING_USER_ACTION -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                                ?.let { question -> runCatching { context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { failed() } }
                            PackageInstaller.STATUS_SUCCESS -> context.unregisterReceiver(this)
                            else -> {
                                context.unregisterReceiver(this)
                                failed()
                            }
                        }
                    }
                },
                IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            // Mutable, because the installer adds its answer to it.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            session.commit(PendingIntent.getBroadcast(context, id, Intent(action).setPackage(context.packageName), flags).intentSender)
        }
    }
}

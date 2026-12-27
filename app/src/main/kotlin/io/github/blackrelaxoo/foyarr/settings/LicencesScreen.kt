package io.github.blackrelaxoo.foyarr.settings

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.Wordmark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** One entry of the licences list: a Maven group (or the font) and what it ships under. */
data class LicenceEntry(
    val title: String,
    /** "OkHttp 5.3.2", one per library of the group. */
    val libraries: List<String>,
    val licences: List<Licence>,
    /** Asset with the full text, or null when only the name and address are known. */
    val textAsset: String?,
    /** Where the source is (the LGPL and the GPL ask for it). */
    val source: String? = null,
)

data class Licence(val name: String, val spdx: String?, val url: String?)

/** Foyarr itself first, then the font and every library the build found (`licences.json`). */
object Licences {
    private const val FONT_TEXT = "licenses/AlbertSans-OFL.txt"
    private const val NACL_TEXT = "phone/nacl.LICENSE.txt"
    private const val APACHE_TEXT = "licences/Apache-2.0.txt"
    const val FOYARR = "Foyarr"
    const val FOYARR_SOURCE = "https://github.com/BlackRelaxoo/foyarr"
    private const val SDK_GROUP = "org.jellyfin.sdk"
    private const val SDK_SOURCE = "https://github.com/jellyfin/jellyfin-sdk-kotlin/tree/v"

    /** Java's library for older Androids (OpenJDK's code, GPL with the Classpath Exception). */
    private const val JAVA_GROUP = "com.android.tools"
    private const val JAVA_SOURCE = "https://github.com/google/desugar_jdk_libs"

    fun read(appVersion: String = "", open: (String) -> String?): List<LicenceEntry> {
        val foyarr = LicenceEntry(
            title = FOYARR,
            libraries = listOf("Foyarr $appVersion".trim()),
            licences = listOf(Licence("Apache License 2.0", "Apache-2.0", "https://www.apache.org/licenses/LICENSE-2.0")),
            textAsset = APACHE_TEXT.takeIf { open(it) != null },
            source = FOYARR_SOURCE,
        )
        val font = LicenceEntry(
            title = "Albert Sans",
            libraries = listOf("Albert Sans (font)"),
            licences = listOf(Licence("SIL Open Font License 1.1", "OFL-1.1", "https://openfontlicense.org")),
            textAsset = FONT_TEXT.takeIf { open(it) != null },
        )
        // The phone page's encryption runs in the phone's browser, but ships inside the APK.
        val nacl = LicenceEntry(
            title = "TweetNaCl.js",
            libraries = listOf("TweetNaCl.js (phone page)"),
            licences = listOf(Licence("Public domain (The Unlicense)", "Unlicense", "https://unlicense.org")),
            textAsset = NACL_TEXT.takeIf { open(it) != null },
        )
        val bundled = listOf(foyarr, font, nacl)
        val json = open("licences.json") ?: return bundled
        val groups = JSONArray(json)
        return bundled + (0 until groups.length()).map { index ->
            val group = groups.getJSONObject(index)
            val id = group.getString("group")
            val libraries = group.getJSONArray("libraries").let { list ->
                (0 until list.length()).map { list.getJSONObject(it) }.map { "${it.getString("name")} ${it.getString("version")}" }.distinct()
            }
            val licences = group.getJSONArray("licences").let { list ->
                (0 until list.length()).map { list.getJSONObject(it) }.map { Licence(it.getString("name"), it.optString("spdx").ifEmpty { null }, it.optString("url").ifEmpty { null }) }
            }
            // A text of the group's own (it carries its copyright line), else the licence's standard text.
            val text = "licences/$id.txt".takeIf { open(it) != null }
                ?: licences.firstNotNullOfOrNull { licence -> licence.spdx?.let { "licences/$it.txt" }?.takeIf { open(it) != null } }
            // The LGPL library's source, for exactly the version inside the app.
            val source = when (id) {
                SDK_GROUP -> group.getJSONArray("libraries").optJSONObject(0)?.optString("version")?.takeIf { it.isNotEmpty() }?.let { SDK_SOURCE + it }
                JAVA_GROUP -> JAVA_SOURCE
                else -> null
            }
            LicenceEntry(id, libraries, licences, text, source)
        }
    }

    /** The LGPL builds on the GPL: its text goes with it. */
    fun extraTexts(entry: LicenceEntry): List<String> =
        if (entry.licences.any { it.spdx == "LGPL-3.0" }) listOf("licences/GPL-3.0.txt") else emptyList()
}

/**
 * "About and licences" (PARITY): the version, where the trends come from in the words TMDB's terms
 * ask for, and every bundled library and the font, each with its licence. OK opens the full text,
 * which Up and Down scroll. Back returns.
 */
@Composable
fun LicencesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val open: (String) -> String? = remember { { name -> runCatching { context.assets.open(name).use { it.readBytes().decodeToString() } }.getOrNull() } }
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    val entries by produceState<List<LicenceEntry>?>(null) { value = withContext(Dispatchers.IO) { Licences.read(version, open) } }
    var shown by remember { mutableStateOf<LicenceEntry?>(null) }
    val screens = rememberSaveableStateHolder()
    shown?.let { entry ->
        LicenceText(entry, open) { shown = null }
        return
    }
    val list = entries
    if (list == null) {
        Loading(true)
        // Still reading: Back leads out of here only, not out of the settings.
        BackHandler(onBack = onBack)
        return
    }
    screens.SaveableStateProvider("list") {
        SettingsList(
            title = stringResource(R.string.setting_licences),
            groups = listOf(
                SettingGroup(
                    stringResource(R.string.licences_text),
                    list.map { entry ->
                        SettingLine(
                            label = entry.title,
                            value = entry.licences.joinToString(", ") { it.spdx ?: it.name },
                            tag = "licence-${entry.title}",
                            description = (entry.libraries + listOfNotNull(entry.source?.let { sourceLabel(it) })).joinToString(", "),
                        ) { shown = entry }
                    },
                ),
            ),
            onBack = onBack,
            preview = { About(version) },
        )
    }
}

@Composable
private fun About(version: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Wordmark(72.dp, Modifier.testTag("wordmark"))
    Spacer(Modifier.height(10.dp))
    Text(version, style = FoyarrType.Body, color = FoyarrColors.TextMuted, modifier = Modifier.testTag("about-version"))
    Spacer(Modifier.height(56.dp))
    // TMDB's terms: its logo, less prominent than the app's own, and the notice in its words.
    Image(painterResource(R.drawable.tmdb), contentDescription = "TMDB", modifier = Modifier.height(32.dp).testTag("about-tmdb"))
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.about_tmdb), style = FoyarrType.Small, color = FoyarrColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 320.dp))
    Spacer(Modifier.height(6.dp))
    Text(stringResource(R.string.about_tmdb_notice), style = FoyarrType.Small, color = FoyarrColors.TextMuted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 320.dp).testTag("about-tmdb-notice"))
}

/** The full licence text of one entry, scrolled with Up and Down. */
@Composable
private fun LicenceText(entry: LicenceEntry, open: (String) -> String?, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val texts by produceState<List<String>?>(null, entry) {
        value = withContext(Dispatchers.IO) { listOfNotNull(entry.textAsset?.let(open)) + Licences.extraTexts(entry).mapNotNull(open) }
    }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    Column(
        Modifier
            .fillMaxSize()
            .background(FoyarrColors.Background)
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                val step = when (event.key) {
                    Key.DirectionDown -> SCROLL_STEP
                    Key.DirectionUp -> -SCROLL_STEP
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(step.toFloat()) }
                true
            }
            .focusable()
            .verticalScroll(scroll)
            .padding(horizontal = FoyarrDimens.SideMargin, vertical = 48.dp)
            .testTag("licence-text"),
    ) {
        if (entry.title == Licences.FOYARR) {
            Wordmark(48.dp, Modifier.testTag("wordmark"))
        } else {
            Text(entry.title, style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
        }
        Spacer(Modifier.height(12.dp))
        Text(entry.libraries.joinToString(", "), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 760.dp))
        entry.licences.forEach { licence ->
            Spacer(Modifier.height(6.dp))
            Text(listOfNotNull(licence.name, licence.url).joinToString(" · "), style = FoyarrType.Small, color = FoyarrColors.TextMuted)
        }
        entry.source?.let { source ->
            Spacer(Modifier.height(6.dp))
            Text(sourceLabel(source), style = FoyarrType.Small, color = FoyarrColors.TextMuted, modifier = Modifier.testTag("licence-source"))
        }
        Spacer(Modifier.height(20.dp))
        texts?.forEach { text ->
            Text(text.trim(), style = FoyarrType.Small, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 760.dp))
            Spacer(Modifier.height(24.dp))
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

@Composable
private fun sourceLabel(url: String) = stringResource(R.string.licences_source, url.removePrefix("https://"))

private const val SCROLL_STEP = 320

private suspend fun androidx.compose.foundation.ScrollState.animateScrollBy(by: Float) {
    animateScrollTo((value + by).toInt().coerceIn(0, maxValue))
}

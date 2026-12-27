package io.github.blackrelaxoo.foyarr

import android.view.KeyEvent
import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import io.github.blackrelaxoo.foyarr.search.SystemRequest
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.designsystem.PhoneText

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        // The start window has done its part; Compose draws from here.
        setTheme(R.style.Theme_Foyarr)
        super.onCreate(savedInstanceState)
        val container = (application as FoyarrApplication).container
        if (savedInstanceState == null) handle(intent)
        setContent {
            FoyarrTheme {
                // Test tags as resource ids, so the macrobenchmarks (UI Automator) find the screens.
                Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                    FoyarrAppUi(container)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A result or a search from the TV's own search. */
    private fun handle(intent: Intent?) {
        val request = SystemRequest.from(intent?.action, intent?.data, intent?.getStringExtra(SearchManager.QUERY)) ?: return
        (application as FoyarrApplication).container.systemRequests.value = request
    }

    override fun onStart() {
        super.onStart()
        (application as FoyarrApplication).container.phoneRemote.run {
            keys = { window.decorView.dispatchKeyEvent(it) }
            back = { if (!PhoneText.closeKeyboard()) onBackPressedDispatcher.onBackPressed() }
        }
    }

    override fun onStop() {
        super.onStop()
        // The phone's remote ends when the app leaves the TV's screen.
        (application as FoyarrApplication).container.phoneRemote.run {
            keys = null
            back = null
            close()
        }
        // "Last online" for the server status, kept for the next start.
        (application as FoyarrApplication).container.saveLastOnline()
    }
}

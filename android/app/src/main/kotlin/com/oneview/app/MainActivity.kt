package com.oneview.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oneview.app.core.database.UserPreferences
import com.oneview.app.core.designsystem.OneViewTheme
import com.oneview.app.core.storage.UriDocumentAccess
import com.oneview.app.navigation.OneViewNavHost

/**
 * Hosts the unified ONEVIEW Compose UI.
 * Whenever launched from an external ACTION_VIEW / ACTION_SEND intent, skips the
 * home screen immediately and routes the content URI straight into the viewer.
 */
class MainActivity : ComponentActivity() {

    private var pendingExternalUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            pendingExternalUri = extractDocumentUri(intent)
        }

        val app = application as OneViewApplication
        setContent {
            val prefs by app.preferencesStore.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = UserPreferences())

            OneViewTheme(
                themeMode = prefs.themeMode,
                accentChoice = prefs.accentChoice
            ) {
                OneViewNavHost(
                    app = app,
                    preferences = prefs,
                    externalUri = pendingExternalUri,
                    onConsumeExternalUri = { pendingExternalUri = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractDocumentUri(intent)?.let { pendingExternalUri = it }
    }

    private fun extractDocumentUri(intent: Intent?): Uri? {
        if (intent == null) return null
        val clipUri = runCatching {
            intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        }.getOrNull()

        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data ?: clipUri
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                streamUri ?: clipUri
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                if (list != null && list.size > 1) {
                    android.widget.Toast.makeText(
                        this,
                        "Opening first of ${list.size} shared files",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
                list?.firstOrNull() ?: clipUri
            }
            else -> null
        } ?: return null

        UriDocumentAccess.takePersistableReadPermissionIfGranted(
            contentResolver = contentResolver,
            uri = uri,
            intentFlags = intent.flags
        )
        return uri
    }
}

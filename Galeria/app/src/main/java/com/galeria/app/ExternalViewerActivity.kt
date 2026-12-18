package com.galeria.app

import android.content.ClipData
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.galeria.app.editor.PhotoEditorScreen
import com.galeria.app.ui.external.ExternalViewer
import com.galeria.app.ui.theme.GaleriaTheme

/**
 * Entry point for other apps: ACTION_VIEW / REVIEW (single-item viewer) and ACTION_EDIT (editor that
 * returns RESULT_OK with the saved copy's uri).
 */
class ExternalViewerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        // Only content uris: file:// would expose paths (FileUriExposedException when re-shared) and could make
        // us display or edit the app's own private files.
        if (uri == null || uri.scheme != ContentResolver.SCHEME_CONTENT) {
            finish()
            return
        }
        val mime = intent.type ?: runCatching { contentResolver.getType(uri) }.getOrNull()
        if (intent.action == Intent.ACTION_EDIT) {
            setContent {
                GaleriaTheme {
                    PhotoEditorScreen(imageUri = uri) { saved -> finishEdit(saved) }
                }
            }
            return
        }
        val secure = intent.action == MediaStore.ACTION_REVIEW_SECURE
        if (secure) {
            // Over the lock screen: only show what the caller (camera) explicitly granted to us.
            if (intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) {
                finish()
                return
            }
            setShowWhenLocked(true)
        }
        setContent {
            GaleriaTheme {
                ExternalViewer(uri = uri, intentMime = mime, secure = secure, onClose = ::finish)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    private var finished = false

    private fun finishEdit(saved: Uri?) {
        if (finished) return
        finished = true
        if (saved != null) {
            val result = Intent().setDataAndType(saved, contentResolver.getType(saved) ?: "image/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            result.clipData = ClipData.newRawUri("", saved)
            setResult(RESULT_OK, result)
        } else {
            setResult(RESULT_CANCELED)
        }
        finish()
    }
}

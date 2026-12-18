package com.galeria.app

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.galeria.app.ui.picker.ExternalPickerScreen
import com.galeria.app.ui.picker.PickRequest
import com.galeria.app.ui.theme.GaleriaTheme

/** ACTION_PICK / ACTION_GET_CONTENT for images and videos: returns MediaStore uris with a read grant. */
class PickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val request = PickRequest.from(intent) { contentResolver.getType(it) }
        setContent {
            GaleriaTheme {
                ExternalPickerScreen(request = request, onCancel = { setResult(RESULT_CANCELED); finish() }, onPicked = ::deliver)
            }
        }
    }

    private fun deliver(uris: List<Uri>, mimeTypes: List<String>) {
        if (uris.isEmpty()) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val result = Intent()
        val single = mimeTypes.distinct().singleOrNull()
        if (single != null) result.setDataAndType(uris[0], single) else result.data = uris[0]
        val clip = ClipData.newRawUri("", uris[0])
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        result.clipData = clip
        result.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        setResult(RESULT_OK, result)
        finish()
    }
}

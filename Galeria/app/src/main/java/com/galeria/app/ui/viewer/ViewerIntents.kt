package com.galeria.app.ui.viewer

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri

/** "Definir como" (fundo, contacto, WhatsApp...): ACTION_ATTACH_DATA. Images only. Returns false if nothing handles it. */
fun launchSetAs(context: Context, uri: Uri, mimeType: String): Boolean {
    val intent = Intent(Intent.ACTION_ATTACH_DATA)
        .setDataAndType(uri, mimeType)
        .putExtra("mimeType", mimeType)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri("", uri)
    return startChooser(context, intent, "Definir como")
}

/** "Abrir com" another app (Snapseed, Lightroom, leitor de vídeo...). */
fun launchOpenWith(context: Context, uri: Uri, mimeType: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, mimeType)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri("", uri)
    return startChooser(context, intent, "Abrir com")
}

private fun startChooser(context: Context, intent: Intent, title: String): Boolean {
    val chooser = Intent.createChooser(intent, title)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Our own activities would just reopen the same item.
    chooser.putExtra(
        Intent.EXTRA_EXCLUDE_COMPONENTS,
        arrayOf(
            android.content.ComponentName(context, "com.galeria.app.ExternalViewerActivity"),
        ),
    )
    return try {
        context.startActivity(chooser)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}

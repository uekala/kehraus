package de.uekala.kehraus.data

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import de.uekala.kehraus.core.Category
import de.uekala.kehraus.core.Rules
import java.io.File

/** Öffnet Dateien in anderen Apps. Freigegeben wird nur die eine Datei, nur zum Lesen. */
object Opener {
    /** Installationsdateien nicht: Dafür bräuchte Kehraus das Recht, Apps zu installieren. */
    fun canOpen(name: String): Boolean = Category.of(name) != Category.APK

    /** false, wenn sich die Datei nicht öffnen lässt oder keine App dafür da ist. */
    fun open(ctx: Context, file: File, name: String): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.dateien", file, name)
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(Rules.extensionOf(name)) ?: "*/*"
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, type)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
}

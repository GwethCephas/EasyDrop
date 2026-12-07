package com.cephcoding.easydrop.media

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.cephcoding.easydrop.core.transfer.model.MediaSource
import java.io.File

/**
 * Resolves a [MediaSource] to a `content://` [Uri] safe to hand to another app via
 * `Intent.ACTION_VIEW` — [MediaSource.LocalFile] is a raw path under this app's private
 * `filesDir/transfers/`, which external apps can't open directly, so it's re-wrapped through the
 * `FileProvider` declared in the manifest (see `res/xml/file_paths.xml`) rather than exposed as-is.
 */
fun MediaSource.toExternalViewUri(context: Context): Uri? = when (this) {
    is MediaSource.ContentUri -> Uri.parse(uri)
    is MediaSource.SavedUri -> Uri.parse(uri)
    is MediaSource.LocalFile -> FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))
    MediaSource.Unavailable -> null
}

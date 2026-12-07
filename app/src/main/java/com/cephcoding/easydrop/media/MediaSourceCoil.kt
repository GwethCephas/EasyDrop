package com.cephcoding.easydrop.media

import android.net.Uri
import com.cephcoding.easydrop.core.transfer.model.MediaSource
import java.io.File

/** Maps a resolved [MediaSource] to whatever Coil can load directly — a [Uri] or [File], never a copy. */
fun MediaSource.toCoilModel(): Any? = when (this) {
    is MediaSource.ContentUri -> Uri.parse(uri)
    is MediaSource.SavedUri -> Uri.parse(uri)
    is MediaSource.LocalFile -> File(path)
    MediaSource.Unavailable -> null
}

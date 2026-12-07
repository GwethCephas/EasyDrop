package com.cephcoding.easydrop.feature.transfer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.cephcoding.easydrop.core.designsystem.component.MediaThumbnail
import com.cephcoding.easydrop.core.designsystem.component.StatusChip
import com.cephcoding.easydrop.core.designsystem.component.fileIconFor
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.core.transfer.model.resolveMediaSource
import com.cephcoding.easydrop.media.toCoilModel

/** Compact grid-cell summary of a [Transfer] — thumbnail (or file icon), name, size + peer, and status
 * only. Anything else (pause/resume/cancel, failure detail) lives behind a tap into Transfer Detail. */
@Composable
fun TransferGridTile(
    transfer: Transfer,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mimeType = transfer.metadata.mimeType
    val isImage = mimeType.startsWith("image/")
    val isVideo = mimeType.startsWith("video/")
    val isPreviewable = transfer.direction == TransferDirection.SEND || transfer.state == TransferState.COMPLETED

    Card(onClick = onClick, modifier = modifier) {
        Column(modifier = Modifier.padding(EasyDropSpacing.small)) {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                MediaThumbnail(
                    model = if ((isImage || isVideo) && isPreviewable) transfer.resolveMediaSource().toCoilModel() else null,
                    contentDescription = transfer.metadata.fileName,
                    fallbackIcon = fileIconFor(mimeType),
                    isVideo = isVideo,
                    modifier = Modifier.fillMaxSize()
                )
                StatusChip(
                    label = transferStateLabel(transfer.state),
                    tone = transferStateTone(transfer.state),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(EasyDropSpacing.extraSmall)
                )
            }
            Text(
                text = transfer.metadata.fileName,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = EasyDropSpacing.extraSmall)
            )
            Text(
                text = "${formatFileSize(transfer.metadata.sizeBytes)} · ${transfer.peerDeviceName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

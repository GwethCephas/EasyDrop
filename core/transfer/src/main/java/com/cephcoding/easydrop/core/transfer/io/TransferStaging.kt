package com.cephcoding.easydrop.core.transfer.io

import android.content.Context
import android.os.StatFs
import java.io.File

interface TransferStaging {
    /** Always `${transferId}.part` under app-private storage — never a path derived from remote-supplied data. */
    fun stagingFile(transferId: String): File
    fun availableBytes(): Long
}

class FileSystemTransferStaging(context: Context) : TransferStaging {

    private val directory: File = File(context.filesDir, "transfers").apply { mkdirs() }

    override fun stagingFile(transferId: String): File = File(directory, "$transferId.part")

    override fun availableBytes(): Long = StatFs(directory.path).availableBytes
}

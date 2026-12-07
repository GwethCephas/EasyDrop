package com.cephcoding.easydrop.media

data class FileMeta(val name: String, val sizeBytes: Long, val lastModified: Long)

/** Oldest-accessed-first eviction until the remaining total fits within [budgetBytes]. Pure, disk-free. */
fun filesToEvict(files: List<FileMeta>, budgetBytes: Long): List<FileMeta> {
    val totalSize = files.sumOf { it.sizeBytes }
    if (totalSize <= budgetBytes) return emptyList()

    val oldestFirst = files.sortedBy { it.lastModified }
    val toEvict = mutableListOf<FileMeta>()
    var remaining = totalSize
    for (file in oldestFirst) {
        if (remaining <= budgetBytes) break
        toEvict += file
        remaining -= file.sizeBytes
    }
    return toEvict
}

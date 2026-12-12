package org.bakasu.bakasu.domain.model

import org.bakasu.bakasu.R

fun String.toImportedEntryLines(): List<String> = lineSequence()
    .map { it.replace("\uFEFF", "").trim() }
    .filter { it.isNotEmpty() && !it.startsWith("//") && !it.startsWith('#') }
    .toList()

val suSFSKstatFields = listOf(
    R.string.susfs_kstat_field_ino, R.string.susfs_kstat_field_dev, R.string.susfs_kstat_field_nlink,
    R.string.susfs_kstat_field_size, R.string.susfs_kstat_field_atime, R.string.susfs_kstat_field_atime_nsec,
    R.string.susfs_kstat_field_mtime, R.string.susfs_kstat_field_mtime_nsec, R.string.susfs_kstat_field_ctime,
    R.string.susfs_kstat_field_ctime_nsec, R.string.susfs_kstat_field_blocks, R.string.susfs_kstat_field_blksize,
)

fun parseStaticKstat(fields: List<String>): SusKstatStatically {
    val values = fields.map { it.trim().toLongOrNull() }
    return SusKstatStatically(
        values[0], values[1], values[2], values[3], values[4], values[5],
        values[6], values[7], values[8], values[9], values[10], values[11],
    )
}

fun SusKstatStatically.fieldValues(): List<Pair<Int, Long?>> = suSFSKstatFields.zip(
    listOf(ino, dev, nlink, size, atime, atime_nsec, mtime, mtime_nsec, ctime, ctime_nsec, blocks, blksize),
)

package org.bakasu.bakasu.data.file

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import kotlinx.coroutines.runBlocking
import org.bakasu.bakasu.BuildConfig
import org.bakasu.bakasu.data.packageinfo.RootServiceRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
class FileProvider :
    ContentProvider(),
    KoinComponent {
    companion object {
        fun uriFor(path: String): Uri = Uri.Builder().scheme("content").authority("${BuildConfig.APPLICATION_ID}.wearfiles").path(path).build()
    }
    private val rootService: RootServiceRepository by inject()

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val columns = projection?.filter { it == OpenableColumns.DISPLAY_NAME }?.toTypedArray()
            ?: arrayOf(OpenableColumns.DISPLAY_NAME)
        return MatrixCursor(columns).apply { addRow(columns.map { uri.lastPathSegment }) }
    }

    override fun getType(uri: Uri) = uri.lastPathSegment?.let(::fileMimeType)

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val path = uri.path ?: throw FileNotFoundException(uri.toString())
        return runCatching { runBlocking { rootService.openFile(path, ParcelFileDescriptor.parseMode(mode)) } }
            .getOrElse { throw FileNotFoundException(it.message) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}

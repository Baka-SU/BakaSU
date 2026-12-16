package org.bakasu.bakasu.data.file

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import com.topjohnwu.superuser.io.SuFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bakasu.bakasu.R
import org.bakasu.bakasu.data.shell.KsuCliRepository
import org.bakasu.bakasu.ui.webui.MimeUtil
import org.bakasu.bakasu.wear.R as AppR

data class FileEntry(val path: String, val name: String, val directory: Boolean, val size: Long)
data class Directory(val path: String, val parent: String?, val entries: List<FileEntry>, val writable: Boolean)

class FileException(message: String) : Exception(message)

fun fileMimeType(name: String): String = MimeUtil.getMimeFromFileName(name) ?: "application/octet-stream"

fun matchesMimeType(mimeType: String, filters: List<String>): Boolean = filters.any { filter ->
    filter == "*/*" || filter.equals(mimeType, ignoreCase = true) ||
        filter.endsWith("/*") && mimeType.startsWith(filter.dropLast(1), ignoreCase = true)
}

class FileRepository(
    private val application: Application,
    private val cli: KsuCliRepository,
) {
    private fun fail(resource: Int): Nothing = throw FileException(application.getString(resource))

    private fun needsStoragePermission(): Boolean {
        if (!application.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return !Environment.isExternalStorageManager()
        }
        return ContextCompat.checkSelfPermission(application, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
    }

    suspend fun list(
        path: String?,
        mimeTypes: List<String>,
        directoriesOnly: Boolean,
        onStoragePermissionChecked: (Boolean) -> Unit,
    ): Directory = withContext(Dispatchers.IO) {
        cli.withNewRootShell(true) {
            onStoragePermissionChecked(!isRoot && needsStoragePermission())
            val operationShell = this
            fun file(path: String): File = if (isRoot) SuFile(path).apply { shell = operationShell } else File(path)
            val directory = path?.let(::file) ?: listOf(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path,
                Environment.getExternalStorageDirectory().path,
                application.getExternalFilesDir(null)?.path,
                application.filesDir.path,
            ).filterNotNull().map(::file).firstOrNull { it.isDirectory && it.canRead() }
                ?: fail(AppR.string.wear_directory_unavailable)
            val children = directory.listFiles() ?: fail(AppR.string.wear_directory_unavailable)
            Directory(
                directory.path,
                directory.parent,
                children.filter { child ->
                    child.canRead() && (
                        child.isDirectory ||
                            !directoriesOnly && matchesMimeType(fileMimeType(child.name), mimeTypes)
                        )
                }.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
                    .map { FileEntry(it.path, it.name, it.isDirectory, if (it.isDirectory) 0 else it.length()) },
                directory.canWrite(),
            )
        }
    }

    suspend fun newFile(directory: String, name: String): String = withContext(Dispatchers.IO) {
        if (name.isBlank() || name == "." || name == ".." || '/' in name || '\\' in name) fail(R.string.operation_failed)
        cli.withNewRootShell(true) {
            val target = if (isRoot) {
                SuFile(File(directory, name).path).apply { shell = this@withNewRootShell }
            } else {
                File(directory, name)
            }
            if (target.exists()) fail(AppR.string.wear_file_exists)
            target.path
        }
    }
}

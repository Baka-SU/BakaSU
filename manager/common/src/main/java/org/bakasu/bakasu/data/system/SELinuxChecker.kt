package org.bakasu.bakasu.data.system

import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.io.SuFile
import org.bakasu.bakasu.domain.model.SELinuxStatus

fun isSELinuxPermissive(): Boolean {
    val shell = Shell.Builder.create().build("sh")
    val stdoutList = ArrayList<String>()
    val result = shell.use {
        it.newJob().add("getenforce").to(stdoutList).exec()
    }
    return result.isSuccess && stdoutList.joinToString("").trim() == "Permissive"
}

fun getSELinuxStatus() = SuFile("/sys/fs/selinux/enforce").run {
    when {
        !exists() -> SELinuxStatus.DISABLED

        !isFile -> SELinuxStatus.UNKNOWN

        !canRead() -> SELinuxStatus.ENFORCING

        else -> when (
            runCatching { newInputStream() }.getOrNull()?.bufferedReader()
                ?.use { it.runCatching { readLine() }.getOrNull()?.trim()?.toIntOrNull() }
        ) {
            1 -> SELinuxStatus.ENFORCING
            0 -> SELinuxStatus.PERMISSIVE
            else -> SELinuxStatus.UNKNOWN
        }
    }
}

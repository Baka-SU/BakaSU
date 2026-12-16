package org.bakasu.bakasu.data.packageinfo

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class InstalledPackageCache {
    private val mutablePackages = MutableStateFlow<List<PackageInfo>>(emptyList())
    val packages: StateFlow<List<PackageInfo>> = mutablePackages.asStateFlow()

    fun replace(packages: List<PackageInfo>) {
        mutablePackages.value = packages.toList()
    }

    fun find(packageName: String): PackageInfo? = mutablePackages.value.firstOrNull { it.packageName == packageName }
}

internal fun PackageManager.findPackage(name: String): PackageInfo? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getPackageInfo(name, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        getPackageInfo(name, 0)
    }
}.getOrNull()

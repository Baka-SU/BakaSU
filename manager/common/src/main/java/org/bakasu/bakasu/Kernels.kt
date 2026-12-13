package org.bakasu.bakasu

import android.system.Os

/**
 * @author weishu
 * @date 2022/12/10.
 */

data class KernelVersion(val major: Int, val patchLevel: Int, val subLevel: Int) {
    override fun toString(): String = "$major.$patchLevel.$subLevel"
    fun isGKI(): Boolean = when {
        major > 5 -> true
        major == 5 && patchLevel >= 10 -> true
        else -> false
    }
}

private val kmiRegex = Regex("""(\d+\.\d+)[^\s\x00]*?(android\d+)(?:-(\d+))?""")

// Keep in sync with KMI_GENERATIONS in ksud's boot_patch.rs.
private val kmiGenerations = mapOf("android17-6.18" to listOf(5, 6))

internal fun parseKmi(version: String): String? {
    val match = kmiRegex.find(version) ?: return null
    val (kernel, android, generation) = match.destructured
    val kmi = "$android-$kernel"
    val builds = kmiGenerations[kmi] ?: return kmi
    val current = generation.toIntOrNull() ?: builds.last()
    val chosen = builds.lastOrNull { it <= current } ?: builds.first()
    return "$kmi-kg$chosen"
}

fun parseKernelVersion(version: String): KernelVersion {
    val find = "(\\d+)\\.(\\d+)\\.(\\d+)".toRegex().find(version)
    return if (find != null) {
        KernelVersion(find.groupValues[1].toInt(), find.groupValues[2].toInt(), find.groupValues[3].toInt())
    } else {
        KernelVersion(-1, -1, -1)
    }
}

fun getKernelVersion(): KernelVersion {
    Os.uname().release.let {
        return parseKernelVersion(it)
    }
}

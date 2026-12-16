package org.bakasu.bakasu

import android.os.Parcelable
import androidx.annotation.Keep
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import kotlinx.parcelize.Parcelize
import org.bakasu.bakasu.Natives.Profile.RootProfileFlag

/**
 * @author weishu
 * @date 2022/12/8.
 */
object Natives {
    // minimal supported kernel version
    // 10915: allowlist breaking change, add app profile
    // 10931: app profile struct add 'version' field
    // 10946: add capabilities
    // 10977: change groups_count and groups to avoid overflow write
    // 11071: Fix the issue of failing to set a custom SELinux type.
    // 12143: breaking: new supercall impl
    // 32310: new get_allow_list ioctl
    // 34634(upstream 32336): new set_sepolicy ioctl
    // 34685(upstream 32377): add set_init_pgrp ioctl
    // 34709: breaking: unify uapi
    // 34713: change kernel_su_domain to u:r:ksu:s0
    // 34795: feature id 3 to adb root
    // 34944: Drop KPM support
    // 34966(upstream 32513): add uapi version
    // 34967(upstream 32514): allowlist v4 root profile flags
    // 35002: add sync set dynamic-manager api
    @Deprecated(message = "Use uapi version instead")
    const val MINIMAL_SUPPORTED_KERNEL = 35002

    const val KERNEL_SU_DOMAIN = "u:r:ksu:s0"

    const val ROOT_UID = 0
    const val ROOT_GID = 0

    const val ALLOWLIST_RESTORE_SUCCESS = 0
    const val ALLOWLIST_RESTORE_INVALID_FILE = 1
    const val ALLOWLIST_RESTORE_UNSUPPORTED_VERSION = 2
    const val ALLOWLIST_RESTORE_IO_ERROR = 3
    const val ALLOWLIST_RESTORE_PROFILE_ERROR = 4

    external fun getFullVersion(): String

    external fun transcodeZstd(input: ByteArray, output: ByteArray, compress: Boolean): Int

    init {
        System.loadLibrary("kernelsu")
    }

    val version: Int
        external get

    val isSafeMode: Boolean
        external get

    val isLkmMode: Boolean
        external get

    val isLkmBundled: Boolean
        external get

    val isLateLoadMode: Boolean
        external get

    val isManager: Boolean
        external get

    val isPrBuild: Boolean
        external get

    enum class KernelPatchImplementation {
        /**
         * Kernel Patch was not found in this kernel
         */
        NONE,

        /**
         * Detected Kernel Patch official in this kernel
         *
         * Manager should warn user it may conflict with KernelSU
         *
         * @see <a href="https://github.com/bmax121/KernelPatch">https://github.com/bmax121/KernelPatch</a>
         */
        OFFICIAL,

        /**
         * Detected Rifsxd's Kernel Patch fork in this kernel
         *
         * Manager should warn user manager's built in kpm management will stop working
         *
         * @see <a href="https://github.com/KernelSU-Next/KPatch-Next">https://github.com/KernelSU-Next/KPatch-Next</a>
         */
        KPATCH_NEXT,

        /**
         * Detected SukiSU's Kernel Patch fork in this kernel
         *
         * Manager should warn user this feature are unstable and are not maintain for a long time
         *
         * @see <a href="https://github.com/SukiSU-Ultra/SukiSU_KernelPatch_patch">https://github.com/SukiSU-Ultra/SukiSU_KernelPatch_patch</a>
         */
        SUKISU,
    }

    /**
     * Get Kernel Patch implementation
     * @return type
     * @throws IllegalStateException when can't access KernelPatchImplementation enum
     */
    external fun getKernelPatchImplementation(): KernelPatchImplementation

    external fun uidShouldUmount(uid: Int): Boolean

    /**
     * Get the profile of the given package.
     * @param key usually the package name
     * @return return null if failed.
     */
    external fun getAppProfile(key: String?, uid: Int): Profile
    external fun setAppProfile(profile: Profile?): Boolean

    /**
     * Parse an allowlist backup from [fd] and submit every profile to the kernel.
     * [failedUid] receives the UID whose profile could not be submitted.
     */
    external fun restoreAllowlistFromFd(fd: Int, failedUid: IntArray): Int

    /**
     * `su` compat mode can be disabled temporarily.
     *  0: disabled
     *  1: enabled
     *  negative : error
     */
    external fun isSuEnabled(): Boolean
    external fun setSuEnabled(enabled: Boolean): Boolean

    external fun isSuLogEnabled(): Boolean
    external fun setSuLogEnabled(enabled: Boolean): Boolean

    /**
     * Kernel module umount can be disabled temporarily.
     *  0: disabled
     *  1: enabled
     *  negative : error
     */
    external fun isKernelUmountEnabled(): Boolean
    external fun setKernelUmountEnabled(enabled: Boolean): Boolean

    /**
     * SELinux hide can be disabled temporarily.
     *  0: disabled
     *  1: enabled
     *  negative : error
     */
    external fun isSelinuxHideEnabled(): Boolean
    external fun setSelinuxHideEnabled(enabled: Boolean): Int

    external fun getHookType(): String

    val isDynamicManagerSupported: Boolean
        external get

    /**
     * Get current dynamic manager configuration
     * @return DynamicManagerConfig object containing current configuration, or null if not set
     */
    external fun getDynamicManager(): DynamicManagerConfig?

    /**
     * Get active managers list
     * @return ManagersList object containing active managers, or null if failed or not enabled
     */
    external fun getManagersList(): ManagersList?

    external fun getUserName(uid: Int): String?

    external fun getSuperuserCount(): Int

    private const val NON_ROOT_DEFAULT_PROFILE_KEY = "$"
    private const val NOBODY_UID = 9999

    fun setDefaultUmountModules(umountModules: Boolean): Boolean {
        Profile(
            NON_ROOT_DEFAULT_PROFILE_KEY,
            NOBODY_UID,
            false,
            umountModules = umountModules,
        ).let {
            return setAppProfile(it)
        }
    }

    fun isDefaultUmountModules(): Boolean {
        getAppProfile(NON_ROOT_DEFAULT_PROFILE_KEY, NOBODY_UID).let {
            return it.umountModules
        }
    }

    val kernelUAPIVersion: Int
        external get

    val managerUAPIVersion: Int
        external get

    fun isFullFeatured(): Boolean = isManager && kernelUAPIVersion == managerUAPIVersion

    @Immutable
    @Parcelize
    @Keep
    data class DynamicManagerConfig(
        val size: Int = 0,
        val hash: String = "",
    ) : Parcelable {

        fun isValid(): Boolean = size > 0 && hash.length == 64 && hash.all {
            it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F'
        }
    }

    @Immutable
    @Parcelize
    @Keep
    data class ManagersList(
        val count: Int = 0,
        val managers: List<ManagerInfo> = emptyList(),
    ) : Parcelable

    @Immutable
    @Parcelize
    @Keep
    data class ManagerInfo(
        val uid: Int = 0,
        val signatureIndex: Int = 0,
    ) : Parcelable

    @Immutable
    @Parcelize
    @Keep
    data class Profile(
        // and there is a default profile for root and non-root
        val name: String,
        // current uid for the package, this is convivent for kernel to check
        // if the package name doesn't match uid, then it should be invalidated.
        val currentUid: Int = 0,

        // if this is true, kernel will grant root permission to this package
        val allowSu: Boolean = false,

        // these are used for root profile
        val rootUseDefault: Boolean = true,
        val rootTemplate: String? = null,
        val uid: Int = ROOT_UID,
        val gid: Int = ROOT_GID,
        val groups: List<Int> = mutableListOf(),
        val capabilities: List<Int> = mutableListOf(),
        val context: String = KERNEL_SU_DOMAIN,
        val namespace: Int = Namespace.INHERITED.ordinal,

        val nonRootUseDefault: Boolean = true,
        val umountModules: Boolean = true,
        var rules: String = "", // this field is save in ksud!!

        val flags: Long = FLAG_KSU_NO_NEW_PRIVS,
    ) : Parcelable {
        @Keep
        enum class RootProfileFlag(val display: String, @param:StringRes val desc: Int) {
            NO_NEW_PRIVS(
                "NO_NEW_PRIVS",
                R.string.profile_flags_desc_no_new_privs,
            ),
        }

        enum class Namespace {
            INHERITED,
            GLOBAL,
            INDIVIDUAL,
        }

        constructor() : this("")
    }

    const val FLAG_KSU_NO_NEW_PRIVS = 1L
}

fun List<RootProfileFlag>.toRawFlags(): Long = fold(0L) { acc, flag -> acc.or(1L.shl(flag.ordinal)) }

fun Long.toRootProfileFlags(): List<RootProfileFlag> = RootProfileFlag.entries.filter { 1L.shl(it.ordinal).and(this) != 0L }.toList()

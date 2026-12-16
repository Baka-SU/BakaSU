#include "prelude.h"
#include "ksu.h"

#include <jni.h>
#include <errno.h>
#include <sys/prctl.h>
#include <android/log.h>
#include <string.h>
#include <linux/capability.h>
#include <pwd.h>
#include <stdlib.h>
#include <unistd.h>
#include <sys/wait.h>
#include <zstd.h>

NativeBridge(transcodeZstd, jint, jbyteArray input, jbyteArray output, jboolean compress) {
    const size_t size = GetEnvironment()->GetArrayLength(env, input);
    const size_t capacity = GetEnvironment()->GetArrayLength(env, output);
    jbyte *src = GetEnvironment()->GetByteArrayElements(env, input, NULL);
    if (!src) return 0;
    jbyte *dst = GetEnvironment()->GetByteArrayElements(env, output, NULL);
    if (!dst) {
        GetEnvironment()->ReleaseByteArrayElements(env, input, src, JNI_ABORT);
        return 0;
    }

    size_t written = 0;
    if (compress) {
        written = ZSTD_compress(dst, capacity, src, size, 1);
    } else if (ZSTD_findFrameCompressedSize(src, size) == size) {
        written = ZSTD_decompress(dst, capacity, src, size);
    }
    if (ZSTD_isError(written)) written = 0;
    GetEnvironment()->ReleaseByteArrayElements(env, output, dst, written ? 0 : JNI_ABORT);
    GetEnvironment()->ReleaseByteArrayElements(env, input, src, JNI_ABORT);
    return (jint) written;
}

#define ALLOWLIST_FILE_MAGIC 0x7f4b5355
#define ALLOWLIST_FILE_HEADER_SIZE 8
#define ALLOWLIST_MIN_VERSION 2
#define APP_PROFILE_SIZE_PRE_V4 776
#define DEFAULT_SELINUX_DOMAIN "u:r:ksu:s0"

enum allowlist_restore_result {
    ALLOWLIST_RESTORE_SUCCESS = 0,
    ALLOWLIST_RESTORE_INVALID_FILE = 1,
    ALLOWLIST_RESTORE_UNSUPPORTED_VERSION = 2,
    ALLOWLIST_RESTORE_IO_ERROR = 3,
    ALLOWLIST_RESTORE_PROFILE_ERROR = 4,
};

enum exact_read_result {
    EXACT_READ_ERROR = -2,
    EXACT_READ_PARTIAL = -1,
    EXACT_READ_EOF = 0,
    EXACT_READ_COMPLETE = 1,
};

static uint32_t read_le32(const unsigned char *data) {
    return (uint32_t) data[0] |
           ((uint32_t) data[1] << 8) |
           ((uint32_t) data[2] << 16) |
           ((uint32_t) data[3] << 24);
}

static int read_exact(int fd, void *buffer, size_t length) {
    size_t offset = 0;

    while (offset < length) {
        ssize_t count = read(fd, (char *) buffer + offset, length - offset);
        if (count > 0) {
            offset += (size_t) count;
            continue;
        }
        if (count == 0) {
            return offset == 0 ? EXACT_READ_EOF : EXACT_READ_PARTIAL;
        }
        if (errno != EINTR) {
            return EXACT_READ_ERROR;
        }
    }

    return EXACT_READ_COMPLETE;
}

static bool serialized_bool_valid(const bool *value) {
    return *(const unsigned char *) value <= 1;
}

static void migrate_allowlist_profile(uint32_t version, struct app_profile *profile) {
    if (version == 2 && profile->allow_su &&
        strncmp(profile->rp_config.profile.selinux_domain, "u:r:su:s0",
                sizeof(profile->rp_config.profile.selinux_domain)) == 0) {
        memset(profile->rp_config.profile.selinux_domain, 0,
               sizeof(profile->rp_config.profile.selinux_domain));
        strncpy(profile->rp_config.profile.selinux_domain, DEFAULT_SELINUX_DOMAIN,
                sizeof(profile->rp_config.profile.selinux_domain) - 1);
    }

    if (version < KSU_APP_PROFILE_VER && profile->allow_su) {
        profile->rp_config.profile.flags = FLAG_KSU_NO_NEW_PRIVS;
    }
    profile->version = KSU_APP_PROFILE_VER;
}

static bool allowlist_profile_valid(const struct app_profile *profile) {
    if (!serialized_bool_valid(&profile->allow_su) ||
        memchr(profile->key, '\0', sizeof(profile->key)) == NULL) {
        return false;
    }

    if (profile->allow_su) {
        const struct root_profile *root = &profile->rp_config.profile;
        return serialized_bool_valid(&profile->rp_config.use_default) &&
               memchr(profile->rp_config.template_name, '\0',
                      sizeof(profile->rp_config.template_name)) != NULL &&
               root->groups_count <= KSU_MAX_GROUPS &&
               root->selinux_domain[0] != '\0' &&
               memchr(root->selinux_domain, '\0', sizeof(root->selinux_domain)) != NULL;
    }

    return serialized_bool_valid(&profile->nrp_config.use_default) &&
           serialized_bool_valid(&profile->nrp_config.profile.umount_modules);
}

static bool append_allowlist_profile(struct app_profile **profiles, size_t *count,
                                     size_t *capacity, const struct app_profile *profile) {
    if (*count == UINT16_MAX) {
        return false;
    }

    if (*count == *capacity) {
        size_t new_capacity = *capacity == 0 ? 16 : *capacity * 2;
        if (new_capacity > UINT16_MAX) {
            new_capacity = UINT16_MAX;
        }
        struct app_profile *resized = realloc(*profiles, new_capacity * sizeof(**profiles));
        if (!resized) {
            return false;
        }
        *profiles = resized;
        *capacity = new_capacity;
    }

    (*profiles)[(*count)++] = *profile;
    return true;
}

NativeBridge(restoreAllowlistFromFd, jint, jint fd, jintArray failedUid) {
    unsigned char header[ALLOWLIST_FILE_HEADER_SIZE];
    struct app_profile *profiles = nullptr;
    size_t profile_count = 0;
    size_t profile_capacity = 0;
    int result = ALLOWLIST_RESTORE_INVALID_FILE;

    int read_result = read_exact(fd, header, sizeof(header));
    if (read_result == EXACT_READ_ERROR) {
        return ALLOWLIST_RESTORE_IO_ERROR;
    }
    if (read_result != EXACT_READ_COMPLETE ||
        read_le32(header) != ALLOWLIST_FILE_MAGIC) {
        return ALLOWLIST_RESTORE_INVALID_FILE;
    }

    uint32_t version = read_le32(header + sizeof(uint32_t));
    if (version < ALLOWLIST_MIN_VERSION || version > KSU_APP_PROFILE_VER) {
        return ALLOWLIST_RESTORE_UNSUPPORTED_VERSION;
    }
    size_t profile_size = version < KSU_APP_PROFILE_VER
                          ? APP_PROFILE_SIZE_PRE_V4
                          : sizeof(struct app_profile);

    while (true) {
        struct app_profile profile = {0};
        read_result = read_exact(fd, &profile, profile_size);
        if (read_result == EXACT_READ_EOF) {
            break;
        }
        if (read_result == EXACT_READ_ERROR) {
            result = ALLOWLIST_RESTORE_IO_ERROR;
            goto out;
        }
        if (read_result != EXACT_READ_COMPLETE) {
            goto out;
        }

        if (!serialized_bool_valid(&profile.allow_su)) {
            goto out;
        }
        migrate_allowlist_profile(version, &profile);
        if (!allowlist_profile_valid(&profile)) {
            goto out;
        }
        errno = 0;
        if (!append_allowlist_profile(&profiles, &profile_count, &profile_capacity, &profile)) {
            result = errno == ENOMEM
                     ? ALLOWLIST_RESTORE_IO_ERROR
                     : ALLOWLIST_RESTORE_INVALID_FILE;
            goto out;
        }
    }

    for (size_t i = 0; i < profile_count; ++i) {
        if (!set_app_profile(&profiles[i])) {
            if (failedUid && GetEnvironment()->GetArrayLength(env, failedUid) > 0) {
                jint uid = (jint) profiles[i].curr_uid;
                GetEnvironment()->SetIntArrayRegion(env, failedUid, 0, 1, &uid);
            }
            result = ALLOWLIST_RESTORE_PROFILE_ERROR;
            goto out;
        }
    }
    result = ALLOWLIST_RESTORE_SUCCESS;

    out:
    free(profiles);
    return result;
}

NativeBridgeNP(getVersion, jint) {
    uint32_t version = get_version();
    if (version > 0) {
        return (jint)version;
    }
    // try legacy method as fallback
    return legacy_get_info().version;
}

NativeBridgeNP(getKernelUAPIVersion, jint) {
    return get_kernel_uapi_version();
}

NativeBridgeNP(getManagerUAPIVersion, jint) {
    return get_manager_uapi_version();
}

// get VERSION FULL
NativeBridgeNP(getFullVersion, jstring) {
	char buff[255] = { 0 };
	get_full_version((char *) &buff);
	return GetEnvironment()->NewStringUTF(env, buff);
}

NativeBridgeNP(getSuperuserCount, jint) {
    struct ksu_new_get_allow_list_cmd cmd = {
        .count = 0
    };
    bool result = get_allow_list(&cmd);

	return result ? cmd.total_count : 0;
}

NativeBridgeNP(isSafeMode, jboolean) {
	return is_safe_mode();
}

NativeBridgeNP(isLkmMode, jboolean) {
	return is_lkm_mode();
}

NativeBridgeNP(isManager, jboolean) {
	return is_manager();
}

NativeBridgeNP(isPrBuild, jboolean) {
	return is_pr_build();
}

NativeBridgeNP(isLkmBundled, jboolean) {
	return is_lkm_bundled();
}

NativeBridgeNP(isLateLoadMode, jboolean) {
	return is_late_load_mode();
}

static void fillIntArray(JNIEnv *env, jobject list, int *data, int count) {
	jclass cls = GetEnvironment()->GetObjectClass(env, list);
	jmethodID add = GetEnvironment()->GetMethodID(env, cls, "add", "(Ljava/lang/Object;)Z");
	jclass integerCls = GetEnvironment()->FindClass(env, "java/lang/Integer");
	jmethodID constructor = GetEnvironment()->GetMethodID(env, integerCls, "<init>", "(I)V");
	for (int i = 0; i < count; ++i) {
		jobject integer = GetEnvironment()->NewObject(env, integerCls, constructor, data[i]);
		GetEnvironment()->CallBooleanMethod(env, list, add, integer);
	}
}

static void addIntToList(JNIEnv *env, jobject list, int ele) {
	jclass cls = GetEnvironment()->GetObjectClass(env, list);
	jmethodID add = GetEnvironment()->GetMethodID(env, cls, "add", "(Ljava/lang/Object;)Z");
	jclass integerCls = GetEnvironment()->FindClass(env, "java/lang/Integer");
	jmethodID constructor = GetEnvironment()->GetMethodID(env, integerCls, "<init>", "(I)V");
	jobject integer = GetEnvironment()->NewObject(env, integerCls, constructor, ele);
	GetEnvironment()->CallBooleanMethod(env, list, add, integer);
}

static uint64_t capListToBits(JNIEnv *env, jobject list) {
	jclass cls = GetEnvironment()->GetObjectClass(env, list);
	jmethodID get = GetEnvironment()->GetMethodID(env, cls, "get", "(I)Ljava/lang/Object;");
	jmethodID size = GetEnvironment()->GetMethodID(env, cls, "size", "()I");
	jint listSize = GetEnvironment()->CallIntMethod(env, list, size);
	jclass integerCls = GetEnvironment()->FindClass(env, "java/lang/Integer");
	jmethodID intValue = GetEnvironment()->GetMethodID(env, integerCls, "intValue", "()I");
	uint64_t result = 0;
	for (int i = 0; i < listSize; ++i) {
		jobject integer = GetEnvironment()->CallObjectMethod(env, list, get, i);
		int data = GetEnvironment()->CallIntMethod(env, integer, intValue);

		if (cap_valid(data)) {
			result |= (1ULL << data);
		}
	}

	return result;
}

static int getListSize(JNIEnv *env, jobject list) {
	jclass cls = GetEnvironment()->GetObjectClass(env, list);
	jmethodID size = GetEnvironment()->GetMethodID(env, cls, "size", "()I");
	return GetEnvironment()->CallIntMethod(env, list, size);
}

static void fillArrayWithList(JNIEnv *env, jobject list, int *data, int count) {
	jclass cls = GetEnvironment()->GetObjectClass(env, list);
	jmethodID get = GetEnvironment()->GetMethodID(env, cls, "get", "(I)Ljava/lang/Object;");
	jclass integerCls = GetEnvironment()->FindClass(env, "java/lang/Integer");
	jmethodID intValue = GetEnvironment()->GetMethodID(env, integerCls, "intValue", "()I");
	for (int i = 0; i < count; ++i) {
		jobject integer = GetEnvironment()->CallObjectMethod(env, list, get, i);
		data[i] = GetEnvironment()->CallIntMethod(env, integer, intValue);
	}
}

NativeBridge(getAppProfile, jobject, jstring pkg, jint uid) {
	if (GetEnvironment()->GetStringLength(env, pkg) > KSU_MAX_PACKAGE_NAME) {
		return NULL;
	}

	char key[KSU_MAX_PACKAGE_NAME] = { 0 };
	const char* cpkg = GetEnvironment()->GetStringUTFChars(env, pkg, nullptr);
	strcpy(key, cpkg);
	GetEnvironment()->ReleaseStringUTFChars(env, pkg, cpkg);

	struct app_profile profile = { 0 };
	profile.version = KSU_APP_PROFILE_VER;

	strcpy(profile.key, key);
	profile.curr_uid = uid;

	bool useDefaultProfile = get_app_profile(&profile) != 0;

    jclass cls = GetEnvironment()->FindClass(env, "org/bakasu/bakasu/Natives$Profile");
	jmethodID constructor = GetEnvironment()->GetMethodID(env, cls, "<init>", "()V");
	jobject obj = GetEnvironment()->NewObject(env, cls, constructor);
	jfieldID keyField = GetEnvironment()->GetFieldID(env, cls, "name", "Ljava/lang/String;");
	jfieldID currentUidField = GetEnvironment()->GetFieldID(env, cls, "currentUid", "I");
	jfieldID allowSuField = GetEnvironment()->GetFieldID(env, cls, "allowSu", "Z");

	jfieldID rootUseDefaultField = GetEnvironment()->GetFieldID(env, cls, "rootUseDefault", "Z");
	jfieldID rootTemplateField = GetEnvironment()->GetFieldID(env, cls, "rootTemplate", "Ljava/lang/String;");

	jfieldID uidField = GetEnvironment()->GetFieldID(env, cls, "uid", "I");
	jfieldID gidField = GetEnvironment()->GetFieldID(env, cls, "gid", "I");
	jfieldID groupsField = GetEnvironment()->GetFieldID(env, cls, "groups", "Ljava/util/List;");
	jfieldID capabilitiesField = GetEnvironment()->GetFieldID(env, cls, "capabilities", "Ljava/util/List;");
	jfieldID domainField = GetEnvironment()->GetFieldID(env, cls, "context", "Ljava/lang/String;");
	jfieldID namespacesField = GetEnvironment()->GetFieldID(env, cls, "namespace", "I");
	jfieldID flagsField = GetEnvironment()->GetFieldID(env, cls, "flags", "J");

	jfieldID nonRootUseDefaultField = GetEnvironment()->GetFieldID(env, cls, "nonRootUseDefault", "Z");
	jfieldID umountModulesField = GetEnvironment()->GetFieldID(env, cls, "umountModules", "Z");

	GetEnvironment()->SetObjectField(env, obj, keyField, GetEnvironment()->NewStringUTF(env, profile.key));
	GetEnvironment()->SetIntField(env, obj, currentUidField, profile.curr_uid);

	if (useDefaultProfile) {
		// no profile found, so just use default profile:
		// don't allow root and use default profile!
		LOGD("use default profile for: %s, %d", key, uid);

		// allow_su = false
		// non root use default = true
		GetEnvironment()->SetBooleanField(env, obj, allowSuField, false);
		GetEnvironment()->SetBooleanField(env, obj, nonRootUseDefaultField, true);

		return obj;
	}

	bool allowSu = profile.allow_su;

	if (allowSu) {
		GetEnvironment()->SetBooleanField(env, obj, rootUseDefaultField, (jboolean) profile.rp_config.use_default);
		if (strlen(profile.rp_config.template_name) > 0) {
			GetEnvironment()->SetObjectField(env, obj, rootTemplateField,
											 GetEnvironment()->NewStringUTF(env, profile.rp_config.template_name));
		}

		GetEnvironment()->SetIntField(env, obj, uidField, profile.rp_config.profile.uid);
		GetEnvironment()->SetIntField(env, obj, gidField, profile.rp_config.profile.gid);

		jobject groupList = GetEnvironment()->GetObjectField(env, obj, groupsField);
		int groupCount = profile.rp_config.profile.groups_count;
		if (groupCount > KSU_MAX_GROUPS) {
			LOGD("kernel group count too large: %d???", groupCount);
			groupCount = KSU_MAX_GROUPS;
		}
		fillIntArray(env, groupList, profile.rp_config.profile.groups, groupCount);

		jobject capList = GetEnvironment()->GetObjectField(env, obj, capabilitiesField);
		for (int i = 0; i <= CAP_LAST_CAP; i++) {
			if (profile.rp_config.profile.capabilities.effective & (1ULL << i)) {
				addIntToList(env, capList, i);
			}
		}

		GetEnvironment()->SetObjectField(env, obj, domainField,
										 GetEnvironment()->NewStringUTF(env, profile.rp_config.profile.selinux_domain));
		GetEnvironment()->SetIntField(env, obj, namespacesField, profile.rp_config.profile.namespaces);
		GetEnvironment()->SetBooleanField(env, obj, allowSuField, profile.allow_su);
		GetEnvironment()->SetLongField(env, obj, flagsField, (jlong) profile.rp_config.profile.flags);
	} else {
		GetEnvironment()->SetBooleanField(env, obj, nonRootUseDefaultField, profile.nrp_config.use_default);
		GetEnvironment()->SetBooleanField(env, obj, umountModulesField, profile.nrp_config.profile.umount_modules);
	}

	return obj;
}

NativeBridge(setAppProfile, jboolean, jobject profile) {
    jclass cls = GetEnvironment()->FindClass(env, "org/bakasu/bakasu/Natives$Profile");

	jfieldID keyField = GetEnvironment()->GetFieldID(env, cls, "name", "Ljava/lang/String;");
	jfieldID currentUidField = GetEnvironment()->GetFieldID(env, cls, "currentUid", "I");
	jfieldID allowSuField = GetEnvironment()->GetFieldID(env, cls, "allowSu", "Z");

	jfieldID rootUseDefaultField = GetEnvironment()->GetFieldID(env, cls, "rootUseDefault", "Z");
	jfieldID rootTemplateField = GetEnvironment()->GetFieldID(env, cls, "rootTemplate", "Ljava/lang/String;");

	jfieldID uidField = GetEnvironment()->GetFieldID(env, cls, "uid", "I");
	jfieldID gidField = GetEnvironment()->GetFieldID(env, cls, "gid", "I");
	jfieldID groupsField = GetEnvironment()->GetFieldID(env, cls, "groups", "Ljava/util/List;");
	jfieldID capabilitiesField = GetEnvironment()->GetFieldID(env, cls, "capabilities", "Ljava/util/List;");
	jfieldID domainField = GetEnvironment()->GetFieldID(env, cls, "context", "Ljava/lang/String;");
	jfieldID namespacesField = GetEnvironment()->GetFieldID(env, cls, "namespace", "I");
	jfieldID flagsField = GetEnvironment()->GetFieldID(env, cls, "flags", "J");

	jfieldID nonRootUseDefaultField = GetEnvironment()->GetFieldID(env, cls, "nonRootUseDefault", "Z");
	jfieldID umountModulesField = GetEnvironment()->GetFieldID(env, cls, "umountModules", "Z");

	jobject key = GetEnvironment()->GetObjectField(env, profile, keyField);
	if (!key) {
		return false;
	}
	if (GetEnvironment()->GetStringLength(env, (jstring) key) > KSU_MAX_PACKAGE_NAME) {
		return false;
	}

	const char* cpkg = GetEnvironment()->GetStringUTFChars(env, (jstring) key, nullptr);
	char p_key[KSU_MAX_PACKAGE_NAME] = { 0 };
	strcpy(p_key, cpkg);
	GetEnvironment()->ReleaseStringUTFChars(env, (jstring) key, cpkg);

	jint currentUid = GetEnvironment()->GetIntField(env, profile, currentUidField);

	jint uid = GetEnvironment()->GetIntField(env, profile, uidField);
	jint gid = GetEnvironment()->GetIntField(env, profile, gidField);
	jobject groups = GetEnvironment()->GetObjectField(env, profile, groupsField);
	jobject capabilities = GetEnvironment()->GetObjectField(env, profile, capabilitiesField);
	jobject domain = GetEnvironment()->GetObjectField(env, profile, domainField);
	jboolean allowSu = GetEnvironment()->GetBooleanField(env, profile, allowSuField);
	jboolean umountModules = GetEnvironment()->GetBooleanField(env, profile, umountModulesField);

	struct app_profile p = { 0 };
	p.version = KSU_APP_PROFILE_VER;

	strcpy(p.key, p_key);
	p.allow_su = allowSu;
	p.curr_uid = currentUid;

	if (allowSu) {
		p.rp_config.use_default = GetEnvironment()->GetBooleanField(env, profile, rootUseDefaultField);
		jobject templateName = GetEnvironment()->GetObjectField(env, profile, rootTemplateField);
		if (templateName) {
			const char* ctemplateName = GetEnvironment()->GetStringUTFChars(env, (jstring) templateName, nullptr);
			strcpy(p.rp_config.template_name, ctemplateName);
			GetEnvironment()->ReleaseStringUTFChars(env, (jstring) templateName, ctemplateName);
		}

		p.rp_config.profile.uid = uid;
		p.rp_config.profile.gid = gid;

		int groups_count = getListSize(env, groups);
		if (groups_count > KSU_MAX_GROUPS) {
			LOGD("groups count too large: %d", groups_count);
			return false;
		}
		p.rp_config.profile.groups_count = groups_count;
		fillArrayWithList(env, groups, p.rp_config.profile.groups, groups_count);

		p.rp_config.profile.capabilities.effective = capListToBits(env, capabilities);

		const char* cdomain = GetEnvironment()->GetStringUTFChars(env, (jstring) domain, nullptr);
		strcpy(p.rp_config.profile.selinux_domain, cdomain);
		GetEnvironment()->ReleaseStringUTFChars(env, (jstring) domain, cdomain);

		p.rp_config.profile.namespaces = GetEnvironment()->GetIntField(env, profile, namespacesField);
		p.rp_config.profile.flags = GetEnvironment()->GetLongField(env, profile, flagsField);
	} else {
		p.nrp_config.use_default = GetEnvironment()->GetBooleanField(env, profile, nonRootUseDefaultField);
		p.nrp_config.profile.umount_modules = umountModules;
	}

	return set_app_profile(&p);
}

NativeBridge(uidShouldUmount, jboolean, jint uid) {
	return uid_should_umount(uid);
}

NativeBridgeNP(isSuEnabled, jboolean) {
	return is_su_enabled();
}

NativeBridge(setSuEnabled, jboolean, jboolean enabled) {
	return set_su_enabled(enabled);
}

NativeBridgeNP(isSuLogEnabled, jboolean) {
    return is_sulog_enabled();
}

NativeBridge(setSuLogEnabled, jboolean, jboolean enabled) {
    return set_sulog_enabled(enabled);
}

NativeBridgeNP(isKernelUmountEnabled, jboolean) {
    return is_kernel_umount_enabled();
}

NativeBridge(setKernelUmountEnabled, jboolean, jboolean enabled) {
    return set_kernel_umount_enabled(enabled);
}

NativeBridgeNP(isSelinuxHideEnabled, jboolean) {
    return is_selinux_hide_enabled();
}

NativeBridge(setSelinuxHideEnabled, jint, jboolean enabled) {
    return set_selinux_hide_enabled(enabled);
}

NativeBridge(getUserName, jstring, jint uid) {
    struct passwd *pw = getpwuid((uid_t) uid);
    if (pw && pw->pw_name && pw->pw_name[0] != '\0') {
        return GetEnvironment()->NewStringUTF(env, pw->pw_name);
    }
    return NULL;
}

// Get HOOK type
NativeBridgeNP(getHookType, jstring) {
    char hook_type[32] = { 0 };
	get_hook_type((char *) &hook_type);
	return GetEnvironment()->NewStringUTF(env, hook_type);
}

// Get KernelPatch implementation
NativeBridgeNP(getKernelPatchImplementation, jobject) {
	int type = get_kernel_patch_implement();

	jclass cls = GetEnvironment()->FindClass(env,
                                             "org/bakasu/bakasu/Natives$KernelPatchImplementation");
	if (cls == nullptr) {
		jclass exCls = GetEnvironment()->FindClass(env, "java/lang/IllegalStateException");
        GetEnvironment()->ThrowNew(env, exCls, "Could not find KernelPatchImplementation class");
		return nullptr;
	}

	jmethodID valuesMethod = GetEnvironment()->GetStaticMethodID(env, cls, "values",
                                                                 "()[Lorg/bakasu/bakasu/Natives$KernelPatchImplementation;");
	if (valuesMethod == nullptr) {
		jclass exCls = GetEnvironment()->FindClass(env, "java/lang/IllegalStateException");
		GetEnvironment()->ThrowNew(env, exCls,
                                   "Could not find values() method in KernelPatchImplementation");
		return nullptr;
	}

	jobjectArray valuesArray = (jobjectArray) GetEnvironment()->CallStaticObjectMethod(env, cls,
																					   valuesMethod);
	if (valuesArray == nullptr) {
		jclass exCls = GetEnvironment()->FindClass(env, "java/lang/IllegalStateException");
        GetEnvironment()->ThrowNew(env, exCls,
                                   "Could not get valuesArray in KernelPatchImplementation");
		return nullptr;
	}

	return GetEnvironment()->GetObjectArrayElement(env, valuesArray, (jsize) type);
}

NativeBridgeNP(isDynamicManagerSupported, jboolean) {
    return is_dynamic_manager_supported();
}

NativeBridgeNP(getDynamicManager, jobject) {
	struct ksu_dynamic_manager_cmd cmd;
	bool result = get_dynamic_manager(&cmd);

	if (!result) {
        LOGD("getDynamicManager: failed to get dynamic manager config");
		return NULL;
	}

    jobject obj = CREATE_JAVA_OBJECT("org/bakasu/bakasu/Natives$DynamicManagerConfig");
    jclass cls = GetEnvironment()->FindClass(env, "org/bakasu/bakasu/Natives$DynamicManagerConfig");

	SET_INT_FIELD(obj, cls, size, (jint)cmd.size);
	SET_STRING_FIELD(obj, cls, hash, (const char *)cmd.hash);

    LOGD("getDynamicManager: size=0x%x, hash=%.16s...", cmd.size, cmd.hash);
	return obj;
}

// Get a list of active managers
NativeBridgeNP(getManagersList, jobject) {
    struct ksu_get_managers_cmd *cmd = nullptr;

    bool result = get_managers_list(&cmd);

    if (!result) {
        LOGD("getManagersList: failed to get active managers list");
        return NULL;
    }

    int count = (cmd != NULL) ? (int) cmd->count : 0;

    jobject obj = CREATE_JAVA_OBJECT("org/bakasu/bakasu/Natives$ManagersList");
    jclass managerListCls = GetEnvironment()->FindClass(env,
                                                        "org/bakasu/bakasu/Natives$ManagersList");

    SET_INT_FIELD(obj, managerListCls, count, (jint) count);

    jobject managersList = CREATE_ARRAYLIST();

    if (cmd && count > 0) {
        for (int i = 0; i < count; i++) {
            jobject managerInfo = CREATE_JAVA_OBJECT_WITH_PARAMS(
                    "org/bakasu/bakasu/Natives$ManagerInfo",
                    "(II)V",
                    (jint) cmd->managers[i].uid,
                    (jint) cmd->managers[i].signature_index
            );
            ADD_TO_LIST(managersList, managerInfo);
        }
    }

    SET_OBJECT_FIELD(obj, managerListCls, managers, managersList);

    LOGD("getManagersList: count=%d", count);

    if (cmd) {
        free(cmd);
    }

    return obj;
}

int fork_dont_care_and_exec_ksud(const char *path, const char *pkg) {
    int pid = fork();
    if (pid < 0) {
        PLOGE("fork");
        return pid;
    } else if (pid > 0) {
        int status = 0;
        if (TEMP_FAILURE_RETRY(waitpid(pid, &status, 0)) < 0) {
            PLOGE("waitpid");
            return -1;
        }
        if (!WIFEXITED(status) || WEXITSTATUS(status) != 0) {
            LOGE("magica bootstrap child failed, status=%d", status);
        }
        return pid;
    }

    if (setuid(0) != 0) {
        PLOGE("setuid");
        _exit(1);
    }

    pid = fork();
    if (pid < 0) {
        PLOGE("fork 2");
        _exit(1);
    } else if (pid > 0) {
        _exit(0);
    }

    execl(path, "ksud", "late-load", "--magica", "5555","--package-name", pkg, nullptr);
    PLOGE("exec magica");
    _exit(1);
}

JNIEXPORT void JNICALL
Java_org_bakasu_bakasu_magica_AppZygotePreload_forkDontCareAndExecKsud(JNIEnv *env,
                                                                           jclass clazz,
                                                                           jstring ksud_path, jstring pkg_name) {
    const char *path = GetEnvironment()->GetStringUTFChars(env, ksud_path, nullptr);
    const char *pkg = GetEnvironment()->GetStringUTFChars(env, pkg_name, nullptr);
    LOGD("executing magica %s (pkg %s)", path, pkg);
    fork_dont_care_and_exec_ksud(path, pkg);
    GetEnvironment()->ReleaseStringUTFChars(env, ksud_path, path);
    GetEnvironment()->ReleaseStringUTFChars(env, pkg_name, pkg);
}

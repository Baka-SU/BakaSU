# preinit runner: a static nolibc binary embedded into kernelsu, see preinit/.
# It is built against the installed UAPI headers of the target kernel
# (CONFIG_HEADERS_INSTALL, enabled by gki_defconfig).
KSU_UAPI_INC := $(objtree)/usr/include

ifeq ($(wildcard $(KSU_UAPI_INC)/linux/unistd.h),)
KSU_HEADERS_INSTALL_OUTPUT := $(shell $(MAKE) -s -f $(srctree)/Makefile \
	ARCH="$(ARCH)" headers_install \
	INSTALL_HDR_PATH="$(abspath $(objtree))/usr")
endif

ifneq ($(wildcard $(KSU_UAPI_INC)/linux/unistd.h),)
kernelsu-objs += preinit/preinit.o
kernelsu-objs += preinit/blob.o

KSU_RUNNER_OBJ := $(abspath $(obj))
KSU_RUNNER_BIN := $(KSU_RUNNER_OBJ)/preinit/runner.elf
KSU_RUNNER_TARGET := $(obj)/preinit/runner.elf
KSU_RUNNER_SRC := $(KSU_SRC)/preinit/runner

# Some legacy kernels append CLANG_FLAGS to KBUILD_CFLAGS without exporting it to sub-makes.
KSU_RUNNER_TARGET_FLAGS := $(if $(strip $(CLANG_FLAGS)),$(CLANG_FLAGS), \
	$(filter --target=% --prefix=% --gcc-toolchain=% --sysroot=%, \
		$(KBUILD_CPPFLAGS) $(KBUILD_CFLAGS)))

KSU_RUNNER_CFLAGS := $(KSU_RUNNER_TARGET_FLAGS) -std=gnu11 -Os -Wall \
	-nostdinc -isystem $(shell $(CC) -print-file-name=include) \
	-I$(KSU_RUNNER_SRC)/nolibc -I$(KSU_UAPI_INC) \
	-I$(KSU_SRC)/include \
	-ffreestanding -fno-stack-protector -fno-pic -fno-pie \
	-fno-asynchronous-unwind-tables -fno-unwind-tables \
	-ffunction-sections -fdata-sections

KSU_RUNNER_LIBS :=
ifeq ($(ARCH),arm)
KSU_RUNNER_LIBS := $(shell $(CC) $(KSU_RUNNER_TARGET_FLAGS) -print-libgcc-file-name)
endif

# The runner is exec'd by PID 1, so it has to load on every page size a
# target can use: the kernel rejects a PT_LOAD whose p_offset and p_vaddr
# disagree modulo PAGE_SIZE (elf_map() computes p_offset - ELF_PAGEOFFSET()
# and vm_mmap() returns -EINVAL for an unaligned offset). ld.lld defaults to
# 4K on x86_64 and 64K on arm64, so pin the maximum and request contiguous
# segments when the linker supports it.
KSU_RUNNER_LDFLAGS := -static -nostdlib -e _start --gc-sections -s \
	-z max-page-size=0x10000

# ld.gold doesn't support option 'noseparate-code', fallback to ld.lld or ld.
ifneq ($(shell $(LD) -z noseparate-code -v 2>/dev/null),)
KSU_RUNNER_LD := $(LD)
else ifneq ($(LLVM),)
KSU_RUNNER_LD := ld.lld
else
KSU_RUNNER_LD := $(CROSS_COMPILE)ld
endif

# GNU/Linaro ld defaults .text to 0x8000 on 32-bit ARM, which aligns down to
# 0x0 under 64K max-page-size and fails on kernels with mmap_min_addr > 0.
# Linkers with --image-base (ld.lld) already default to >= 0x10000 and reject
# -Ttext below image-base.
ifneq ($(shell $(KSU_RUNNER_LD) --help 2>&1 | grep -q -- '--image-base' || echo no),)
KSU_RUNNER_LDFLAGS += -Ttext=0x18000
endif

# Older GNU ld can warn about an unknown -z option and still exit successfully.
ifeq ($(shell $(KSU_RUNNER_LD) --fatal-warnings -z noseparate-code --version 2>&1 >/dev/null || echo failed),)
KSU_RUNNER_LDFLAGS += -z noseparate-code
endif

quiet_cmd_ksu_runner = CC      $@
      cmd_ksu_runner = mkdir -p $(dir $@) && \
		$(CC) $(KSU_RUNNER_CFLAGS) -c -o $@.o $< && \
		$(KSU_RUNNER_LD) $(KSU_RUNNER_LDFLAGS) -o $@ $@.o $(KSU_RUNNER_LIBS) && \
		rm -f $@.o

$(KSU_RUNNER_TARGET): $(KSU_RUNNER_SRC)/runner.c \
		$(wildcard $(KSU_RUNNER_SRC)/nolibc/*.h \
			   $(KSU_RUNNER_SRC)/nolibc/sys/*.h \
			   $(KSU_SRC)/include/uapi/*.h) FORCE
	$(call if_changed,ksu_runner)

targets += preinit/runner.elf
$(obj)/preinit/blob.o: $(KSU_RUNNER_TARGET)
asflags-y += -DKSU_PREINIT_RUNNER_BIN=\"$(KSU_RUNNER_BIN)\"
else
$(warning -- $(REPO_NAME): $(KSU_UAPI_INC) not found, preinit disabled)
ccflags-y += -DKSU_NO_PREINIT
endif

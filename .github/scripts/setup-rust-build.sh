# shellcheck shell=bash
TRIPLE=$1
ANDROID_SDK_LEVEL=$2
RUST_TARGET_TRIPLE=${3:-$TRIPLE}
LLVM_PATH="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64"
LLVM_BIN="$LLVM_PATH/bin"
CLANG_PATH="$LLVM_BIN/${TRIPLE}${ANDROID_SDK_LEVEL}-clang"
if [[ "$TRIPLE" == riscv64-linux-android && ! -x "$CLANG_PATH" ]]; then
  # Preview NDKs expose RISC-V at different API levels.
  for candidate in "$LLVM_BIN/${TRIPLE}"[0-9]*-clang; do
    [[ -x "$candidate" ]] || continue
    CLANG_PATH="$candidate"
    candidate_level=${candidate##*/}
    candidate_level=${candidate_level#"$TRIPLE"}
    ANDROID_SDK_LEVEL=${candidate_level%-clang}
    break
  done
fi
UTRIPLE="$(echo $TRIPLE | sed 's/-/_/g')"
UUTRIPLE="$(echo $UTRIPLE | tr a-z A-Z)"

export CC_$UTRIPLE="$CLANG_PATH"
export CXX_$UTRIPLE="${CLANG_PATH}++"
export AR_$UTRIPLE="$LLVM_BIN/llvm-ar"
export CARGO_TARGET_$(echo "$RUST_TARGET_TRIPLE" | tr a-z- A-Z_)_LINKER="$CLANG_PATH"
export BINDGEN_EXTRA_CLANG_ARGS_$UTRIPLE="--target=${TRIPLE}${ANDROID_SDK_LEVEL} --sysroot=$LLVM_PATH/sysroot -I$LLVM_PATH/sysroot/usr/include/$TRIPLE"

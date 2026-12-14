"""Append the target's kernel modules to an already stripped ksud ELF."""

import argparse
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo, is_zipfile


def repack(ksud: Path, modules: Path) -> None:
    files = sorted(modules.glob("*_kernelsu.ko"))
    if not files:
        raise ValueError(f"No kernel modules found in {modules}")
    for module in files:
        if not module.stat().st_size:
            raise ValueError(f"Empty kernel module {module}")
    with ksud.open("rb") as binary:
        if binary.read(4) != b"\x7fELF":
            raise ValueError(f"{ksud} is not an ELF binary")
    if is_zipfile(ksud):
        raise ValueError(f"{ksud} already contains an archive")

    # Append mode preserves the ELF prefix and records absolute ZIP offsets.
    with ZipFile(ksud, "a") as archive:
        for module in files:
            # Use a fixed timestamp so identical inputs produce identical binaries.
            archive.writestr(ZipInfo(module.name), module.read_bytes(), ZIP_DEFLATED, 9)

    with ZipFile(ksud) as archive:
        for module in files:
            if archive.read(module.name) != module.read_bytes():
                raise ValueError(f"Failed to verify {module}")
    print(f"Packed {len(files)} kernel modules into {ksud}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("ksud", type=Path)
    parser.add_argument("modules", type=Path)
    args = parser.parse_args()
    repack(args.ksud, args.modules)

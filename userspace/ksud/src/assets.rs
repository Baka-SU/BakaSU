use anyhow::Result;
use rust_embed::RustEmbed;

#[cfg(target_os = "android")]
mod android {
    use const_format::concatcp;
    use std::path::Path;

    use crate::{
        android::utils::ensure_binary,
        assets::Asset,
        defs::{BINARY_DIR, DAEMON_PATH},
    };

    pub const RESETPROP_PATH: &str = concatcp!(BINARY_DIR, "resetprop");
    pub const KSU_SUSFS: &str = concatcp!(BINARY_DIR, "ksu_susfs");
    pub const BUSYBOX_PATH: &str = concatcp!(BINARY_DIR, "busybox");
    pub const BOOTCTL_PATH: &str = concatcp!(BINARY_DIR, "bootctl");

    fn is_daemon_link(link: &std::path::Path, daemon: &std::path::Path) -> bool {
        use std::os::unix::fs::MetadataExt;

        if std::fs::read_link(link).ok().as_deref() == Some(daemon) {
            return true;
        }

        (|| -> std::io::Result<bool> {
            let link_meta = std::fs::symlink_metadata(link)?;
            let daemon_meta = std::fs::metadata(daemon)?;
            Ok(link_meta.dev() == daemon_meta.dev() && link_meta.ino() == daemon_meta.ino())
        })()
        .unwrap_or(false)
    }

    /// Create the ksu_susfs -> ksud link, falling back to a symlink if hard
    /// linking is not permitted (for example when `/data/adb/ksud` is marked
    /// immutable for a dynamic manager).
    pub fn ensure_susfs_link() -> anyhow::Result<()> {
        let ksu_susfs = std::path::Path::new(KSU_SUSFS);
        let daemon = std::path::Path::new(DAEMON_PATH);

        if is_daemon_link(ksu_susfs, daemon) {
            return Ok(());
        }

        let _ = std::fs::remove_file(ksu_susfs);
        if let Err(err) = std::fs::hard_link(daemon, ksu_susfs) {
            if err.kind() == std::io::ErrorKind::PermissionDenied {
                std::os::unix::fs::symlink(daemon, ksu_susfs)?;
            } else {
                return Err(err.into());
            }
        }
        Ok(())
    }

    /// Remove the ksu_susfs link, but only if it is genuinely a symlink or hard
    /// link to `/data/adb/ksud`. Any other file at that path is left untouched
    /// so a third-party manager's `ksu_susfs` is never clobbered.
    pub fn remove_susfs_link() -> anyhow::Result<()> {
        let ksu_susfs = std::path::Path::new(KSU_SUSFS);
        let daemon = std::path::Path::new(DAEMON_PATH);

        if is_daemon_link(ksu_susfs, daemon) {
            std::fs::remove_file(ksu_susfs)?;
        }
        Ok(())
    }

    /// Align the ksu_susfs hard link with the persisted SUSFS manager state:
    /// create it when management is enabled and SUSFS is available, otherwise
    /// remove it (only when it is genuinely a hard link to ksud). Used after an
    /// explicit state change (enable / disable / restore).
    pub fn reconcile_susfs_link() -> anyhow::Result<()> {
        if crate::android::susfs::config::model::Config::read_or_default().is_enabled() {
            if crate::android::susfs::api::features::show::version().is_ok() {
                ensure_susfs_link()?;
            }
        } else {
            remove_susfs_link()?;
        }
        Ok(())
    }

    pub fn ensure_binaries(ignore_if_exist: bool) -> anyhow::Result<()> {
        for file in Asset::iter() {
            if file == "ksuinit" || file == "waitsys" || file.ends_with(".ko") {
                // don't extract internal executables and kernel modules
                continue;
            }
            let path = format!("{BINARY_DIR}{file}");
            // Asset::get() inflates the embedded file on every call (rust-embed
            // "compression"). Skip it when the binary is already there: this runs
            // at every boot in post-fs-data, before any module script.
            if ignore_if_exist && Path::new(&path).exists() {
                continue;
            }
            let asset =
                Asset::get(&file).ok_or_else(|| anyhow::anyhow!("asset not found: {file}"))?;
            ensure_binary(path, &asset.data, ignore_if_exist)?;
        }

        // Create resetprop -> ksud symlink (resetprop is now built into ksud)
        let resetprop_link = RESETPROP_PATH;
        let _ = std::fs::remove_file(resetprop_link);
        std::os::unix::fs::symlink("/data/adb/ksud", resetprop_link)?;

        // Create the ksu_susfs -> ksud hard link only while the SUSFS manager is
        // enabled. Never remove the link here at boot: it may belong to a
        // third-party manager, and removal only happens when the user explicitly
        // disables the SUSFS manager (see `config disable`).
        if crate::android::susfs::config::model::Config::read_or_default().is_enabled()
            && crate::android::susfs::api::features::show::version().is_ok()
        {
            ensure_susfs_link()?;
        }
        Ok(())
    }
}

#[cfg(target_os = "android")]
pub use android::*;

#[cfg(all(target_arch = "x86_64", target_os = "android"))]
#[derive(RustEmbed)]
#[folder = "bin/x86_64"]
struct Asset;

#[cfg(all(target_arch = "aarch64", target_os = "android"))]
#[derive(RustEmbed)]
#[folder = "bin/aarch64"]
struct Asset;

#[cfg(all(target_arch = "arm", target_os = "android"))]
#[derive(RustEmbed)]
#[folder = "bin/arm"]
struct Asset;

#[cfg(all(target_arch = "arm", target_os = "android"))]
#[derive(RustEmbed)]
#[folder = "bin/aarch64"]
#[include = "*.ko"]
struct AssetAarch64;

#[cfg(all(target_arch = "arm", target_os = "android"))]
fn use_arm64_ko() -> bool {
    rustix::system::uname().machine().to_bytes() == b"armv8l"
}

#[cfg(all(target_arch = "riscv64", target_os = "android"))]
#[derive(RustEmbed)]
#[folder = "bin/riscv64"]
struct Asset;

// If not Android, ie. macos, linux, windows, include all architectures.
#[cfg(not(target_os = "android"))]
#[derive(RustEmbed)]
#[folder = "bin"]
struct Asset;

const LKM_SUFFIX: &str = "_kernelsu.ko";

#[cfg(all(target_os = "android", feature = "repack-lkm"))]
fn repacked_lkms() -> Result<Option<zip::ZipArchive<std::fs::File>>> {
    use anyhow::Context;

    // The ARMv7 build carries AArch64 modules only for devices with a 64-bit kernel.
    #[cfg(target_arch = "arm")]
    if !use_arm64_ko() {
        return Ok(None);
    }

    // Open the running inode even if the manager has replaced its on-disk path.
    let exe = std::fs::File::open("/proc/self/exe")?;
    let archive = zip::ZipArchive::new(exe).context("Failed to open repacked LKM archive")?;
    Ok(Some(archive))
}

pub fn list_supported_kmi() -> Result<Vec<String>> {
    #[cfg(all(target_os = "android", feature = "repack-lkm"))]
    if let Some(archive) = repacked_lkms()? {
        use anyhow::Context;

        let mut list = Vec::new();
        for file in archive.file_names() {
            let file = file.context("Failed to decode repacked LKM archive entry name")?;
            if let Some(kmi) = file.strip_suffix(LKM_SUFFIX) {
                list.push(kmi.to_owned());
            }
        }
        return Ok(list);
    }

    let mut list = Vec::new();
    let assets = <Asset as RustEmbed>::iter();
    #[cfg(all(target_arch = "arm", target_os = "android"))]
    let assets = if use_arm64_ko() {
        <AssetAarch64 as RustEmbed>::iter()
    } else {
        assets
    };
    for file in assets {
        // kmi_name = "xxx_kernelsu.ko"
        if let Some(kmi) = file.strip_suffix(LKM_SUFFIX) {
            list.push(kmi.to_string());
        }
    }
    Ok(list)
}

pub fn get_asset(name: &str) -> Result<std::borrow::Cow<'static, [u8]>> {
    #[cfg(all(target_os = "android", feature = "repack-lkm"))]
    if name.ends_with(LKM_SUFFIX)
        && let Some(mut archive) = repacked_lkms()?
    {
        use std::io::Read;

        let mut data = Vec::new();
        archive.by_name(name)?.read_to_end(&mut data)?;
        return Ok(data.into());
    }

    #[cfg(all(target_arch = "arm", target_os = "android"))]
    let asset = if name.ends_with(".ko") && use_arm64_ko() {
        AssetAarch64::get(name)
    } else {
        Asset::get(name)
    };
    #[cfg(not(all(target_arch = "arm", target_os = "android")))]
    let asset = Asset::get(name);
    let asset = asset.ok_or_else(|| anyhow::anyhow!("asset not found: {name}"))?;
    Ok(asset.data)
}

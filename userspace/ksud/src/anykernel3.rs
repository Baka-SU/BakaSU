use std::{
    ffi::OsString,
    fmt::Display,
    io::{self, BufRead, Write},
    path::Path,
};

use anyhow::{Result, bail};
use clap::ValueEnum;

const UPDATE_BINARY_ENTRY: &str = "META-INF/com/google/android/update-binary";

#[derive(Clone, Copy, Debug, Eq, PartialEq, ValueEnum)]
pub enum Slot {
    A,
    B,
}

impl Slot {
    const fn suffix(self) -> &'static str {
        match self {
            Self::A => "_a",
            Self::B => "_b",
        }
    }
}

enum InstallerOutputLine<'a> {
    UserInterface(&'a [u8]),
    Console(&'a [u8]),
}

fn classify_installer_output(line: &[u8]) -> Option<InstallerOutputLine<'_>> {
    let line = line.strip_suffix(b"\n").unwrap_or(line);
    let line = line.strip_suffix(b"\r").unwrap_or(line);
    let first_non_whitespace = line
        .iter()
        .position(|byte| !byte.is_ascii_whitespace())
        .unwrap_or(line.len());
    let command = &line[first_non_whitespace..];

    if command == b"ui_print" {
        return None;
    }
    if let Some(message) = command.strip_prefix(b"ui_print ") {
        return Some(InstallerOutputLine::UserInterface(message));
    }
    Some(InstallerOutputLine::Console(line))
}

fn write_output_line<W: Write>(writer: &mut W, line: &[u8]) -> io::Result<()> {
    writer.write_all(line)?;
    writer.write_all(b"\n")?;
    writer.flush()
}

fn forward_installer_output<R: BufRead, U: Write, C: Write>(
    mut reader: R,
    mut user_interface: U,
    mut console: C,
) -> io::Result<()> {
    let mut line = Vec::new();
    let mut user_interface_error = None;
    let mut console_error = None;
    loop {
        line.clear();
        if reader.read_until(b'\n', &mut line)? == 0 {
            break;
        }
        let Some(output) = classify_installer_output(&line) else {
            continue;
        };
        match output {
            InstallerOutputLine::UserInterface(message) if user_interface_error.is_none() => {
                user_interface_error = write_output_line(&mut user_interface, message).err();
            }
            InstallerOutputLine::Console(message) if console_error.is_none() => {
                console_error = write_output_line(&mut console, message).err();
            }
            _ => {}
        }
    }
    user_interface_error.or(console_error).map_or(Ok(()), Err)
}

fn select_update_binary<I, S>(entries: I) -> Result<usize>
where
    I: IntoIterator<Item = (usize, S)>,
    S: AsRef<str>,
{
    let matches = entries
        .into_iter()
        .filter_map(|(index, name)| (name.as_ref() == UPDATE_BINARY_ENTRY).then_some(index))
        .collect::<Vec<_>>();
    match matches.as_slice() {
        [index] => Ok(*index),
        [] => bail!("ZIP does not contain {UPDATE_BINARY_ENTRY}"),
        _ => bail!("ZIP contains multiple {UPDATE_BINARY_ENTRY} entries"),
    }
}

fn combine_results(
    primary: Result<()>,
    secondary: Result<()>,
    secondary_label: &str,
) -> Result<()> {
    match (primary, secondary) {
        (Ok(()), Ok(())) => Ok(()),
        (Err(error), Ok(())) => Err(error),
        (Ok(()), Err(error)) => Err(anyhow::anyhow!("{secondary_label}: {error:#}")),
        (Err(primary), Err(secondary)) => Err(anyhow::anyhow!(
            "{primary:#}; additionally, {secondary_label}: {secondary:#}"
        )),
    }
}

fn installer_arguments(zip_path: &Path, slot: Option<Slot>) -> Vec<OsString> {
    let mut arguments = vec![
        OsString::from("3"),
        OsString::from("1"),
        zip_path.as_os_str().to_owned(),
    ];
    if let Some(slot) = slot {
        arguments.push(OsString::from(match slot {
            Slot::A => "a",
            Slot::B => "b",
        }));
    }
    arguments
}

fn ensure_installer_success(success: bool, status: impl Display) -> Result<()> {
    if !success {
        bail!("AnyKernel3 update-binary exited with status {status}");
    }
    Ok(())
}

fn run_then_restore<P, R>(primary: P, restore: R, restore_label: &str) -> Result<()>
where
    P: FnOnce() -> Result<()>,
    R: FnOnce() -> Result<()>,
{
    let primary_result = primary();
    let restore_result = restore();
    combine_results(primary_result, restore_result, restore_label)
}

mod android {
    use std::{
        env,
        ffi::OsString,
        fs::{self, File},
        io::{self, BufReader},
        os::unix::fs::symlink,
        path::{Path, PathBuf},
        process::{Command, Stdio},
    };

    use anyhow::{Context, Result, ensure};
    use tempfile::{Builder, TempDir};

    use crate::{
        android::{resetprop, utils},
        anykernel3::{
            Slot, UPDATE_BINARY_ENTRY, combine_results, ensure_installer_success,
            forward_installer_output, installer_arguments, run_then_restore, select_update_binary,
        },
        assets, banner, defs,
    };

    struct SlotOverride {
        original: String,
        restored: bool,
    }

    impl SlotOverride {
        fn apply(slot: Slot) -> Result<Self> {
            let original = resetprop::get_property_direct("ro.boot.slot_suffix")?
                .filter(|value| !value.is_empty())
                .context("ro.boot.slot_suffix is unavailable; cannot select an A/B slot")?;

            if let Err(set_error) =
                resetprop::set_property_direct("ro.boot.slot_suffix", slot.suffix())
            {
                let restore_result =
                    resetprop::set_property_direct("ro.boot.slot_suffix", &original);
                let set_result: Result<()> =
                    Err(set_error).context("failed to set the target slot");
                combine_results(
                    set_result,
                    restore_result,
                    "failed to restore ro.boot.slot_suffix after setting the target slot",
                )?;
                unreachable!();
            }

            Ok(Self {
                original,
                restored: false,
            })
        }

        fn restore(&mut self) -> Result<()> {
            resetprop::set_property_direct("ro.boot.slot_suffix", &self.original)
                .context("failed to restore ro.boot.slot_suffix")?;
            self.restored = true;
            Ok(())
        }
    }

    impl Drop for SlotOverride {
        fn drop(&mut self) {
            if !self.restored
                && let Err(error) =
                    resetprop::set_property_direct("ro.boot.slot_suffix", &self.original)
            {
                log::error!("failed to restore ro.boot.slot_suffix during drop: {error:#}");
            }
        }
    }

    fn extract_update_binary(temp_dir: &TempDir, zip_path: &Path) -> Result<PathBuf> {
        let file = File::open(zip_path)
            .with_context(|| format!("failed to open {}", zip_path.display()))?;

        let mut archive = zip::ZipArchive::new(file)
            .with_context(|| format!("invalid ZIP archive {}", zip_path.display()))?;

        let mut names = Vec::with_capacity(archive.len());

        for index in 0..archive.len() {
            let entry = archive
                .by_index(index)
                .with_context(|| format!("failed to inspect ZIP entry {index}"))?;

            let name = entry
                .name()
                .with_context(|| format!("failed to decode name of ZIP entry {index}"))?;
            names.push((index, name.into_owned()));
        }

        let index = select_update_binary(names.iter().map(|(index, name)| (*index, name)))?;

        let mut entry = archive
            .by_index(index)
            .context("failed to open AnyKernel3 update-binary")?;

        ensure!(
            !entry.is_dir(),
            "{UPDATE_BINARY_ENTRY} is a directory instead of a script"
        );

        let update_binary = temp_dir.path().join(UPDATE_BINARY_ENTRY);

        fs::create_dir_all(
            update_binary
                .parent()
                .context("update-binary path has no parent")?,
        )
        .context("failed to create update-binary directory")?;

        let mut output = File::create(&update_binary).context("failed to create update-binary")?;

        io::copy(&mut entry, &mut output).context("failed to extract update-binary")?;

        Ok(update_binary)
    }

    fn prepare(temp_dir: &TempDir, zip_path: &Path) -> Result<PathBuf> {
        println!("{}", banner::print_banner());
        println!("- Extracting AnyKernel3");

        fs::create_dir_all(temp_dir.path().join("tmp"))
            .context("failed to create the AnyKernel3 POSTINSTALL tmp directory")?;

        extract_update_binary(temp_dir, zip_path)
    }

    fn prepare_fallback_path(temp_dir: &TempDir) -> Result<OsString> {
        let shim_bin = temp_dir.path().join("bin");
        fs::create_dir_all(&shim_bin).context("failed to create the fallback bin directory")?;
        symlink(assets::BUSYBOX_PATH, shim_bin.join("unzip"))
            .context("failed to create the unzip fallback symlink")?;

        let mut paths =
            env::var_os("PATH").map_or_else(Vec::new, |value| env::split_paths(&value).collect());
        paths.push(shim_bin);
        Ok(env::join_paths(paths)?)
    }

    fn run_installer(
        temp_dir: &TempDir,
        update_binary: &Path,
        zip_path: &Path,
        slot: Option<Slot>,
    ) -> Result<()> {
        println!("- Executing AnyKernel3 installer");
        let path = prepare_fallback_path(temp_dir)?;
        let mut command = Command::new("/system/bin/sh");
        command
            .arg(update_binary)
            .args(installer_arguments(zip_path, slot))
            .env("PATH", path)
            .env("POSTINSTALL", temp_dir.path())
            .env_remove("AKHOME")
            .current_dir(temp_dir.path())
            .stdin(Stdio::inherit())
            .stdout(Stdio::piped())
            .stderr(Stdio::inherit());

        let mut child = command
            .spawn()
            .context("failed to start AnyKernel3 update-binary")?;
        let stdout = child
            .stdout
            .take()
            .context("failed to capture AnyKernel3 update-binary output")?;
        let output_result = forward_installer_output(
            BufReader::new(stdout),
            std::io::stdout().lock(),
            std::io::stderr().lock(),
        )
        .context("failed to forward AnyKernel3 update-binary output");
        let installer_result = child
            .wait()
            .context("failed to wait for AnyKernel3 update-binary")
            .and_then(|status| ensure_installer_success(status.success(), status));
        combine_results(
            installer_result,
            output_result,
            "failed to process AnyKernel3 update-binary output",
        )
    }

    fn flash_inner(temp_dir: &TempDir, zip_path: &Path, slot: Option<Slot>) -> Result<()> {
        let update_binary = prepare(temp_dir, zip_path)?;
        let mut slot_override = slot.map(SlotOverride::apply).transpose()?;
        run_then_restore(
            || run_installer(temp_dir, &update_binary, zip_path, slot),
            || {
                slot_override
                    .as_mut()
                    .map_or_else(|| Ok(()), SlotOverride::restore)
            },
            "failed to restore the original A/B slot",
        )
    }

    pub fn flash(zip_path: &Path, slot: Option<Slot>) -> Result<()> {
        let metadata = fs::metadata(zip_path)
            .with_context(|| format!("failed to stat {}", zip_path.display()))?;
        ensure!(
            metadata.is_file(),
            "{} is not a regular file",
            zip_path.display()
        );
        let zip_path = fs::canonicalize(zip_path)
            .with_context(|| format!("failed to resolve {}", zip_path.display()))?;

        utils::ensure_dir_exists(defs::WORKING_DIR)
            .context("failed to create the KernelSU working directory")?;
        let temp_dir = Builder::new()
            .prefix("anykernel3-")
            .tempdir_in(defs::WORKING_DIR)
            .context("failed to create the AnyKernel3 working directory")?;

        let flash_result = flash_inner(&temp_dir, &zip_path, slot);
        let cleanup_result = temp_dir
            .close()
            .context("failed to remove the AnyKernel3 working directory");
        combine_results(
            flash_result,
            cleanup_result,
            "failed to clean the AnyKernel3 working directory",
        )?;
        println!("- Done!");
        Ok(())
    }
}

pub use android::flash;

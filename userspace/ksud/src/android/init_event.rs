use std::{path::Path, time::Instant};

use anyhow::{Context, Result, bail};
use log::{error, info, warn};

use crate::{
    android::{
        dynamic_manager, feature, ksucalls,
        module::{self, ScriptWait, handle_updated_modules, metamodule, prune_modules},
        restorecon,
        utils::{self, is_safe_mode},
    },
    assets, defs,
};

fn request_fastbootd_reboot() -> bool {
    // Android init uses bootloader fastboot when dynamic partitions are disabled
    if !matches!(
        utils::getprop("ro.boot.dynamic_partitions").as_deref(),
        Some("1" | "y" | "yes" | "on" | "true")
    ) {
        info!("fastbootd rescue skipped: dynamic partitions are not enabled");
        return false;
    }

    // SAFETY: Both C strings are NUL-terminated and valid for this call
    let ret = unsafe {
        libc::__system_property_set(c"sys.powerctl".as_ptr(), c"reboot,fastboot".as_ptr())
    };
    if ret != 0 {
        warn!("failed to request fastbootd reboot ({ret}), continue normal boot");
        return false;
    }

    info!("fastbootd rescue requested, rebooting through Android init");
    true
}

pub fn on_post_fs_data() -> Result<()> {
    if let Err(e) = std::fs::remove_file(LAST_SUCCESS_BOOT_ID_PATH)
        && e.kind() != std::io::ErrorKind::NotFound
    {
        warn!("failed to clear last successful boot id: {e:#}");
    }

    if let Err(e) = ksucalls::ensure_uapi_version_matched() {
        error!("{e:#}, skip on_post_fs_data");
        return Ok(());
    }

    ksucalls::report_post_fs_data();

    if ksucalls::check_kernel_fastbootd() && request_fastbootd_reboot() {
        return Ok(());
    }

    utils::umask(0);

    // Clear all temporary module configs early
    if let Err(e) = crate::android::module::module_config::clear_all_temp_configs() {
        warn!("clear temp configs failed: {e}");
    }

    let _ = catch_bootlog("logcat", &["logcat", "-b", "all"]);
    let _ = catch_bootlog("dmesg", &["dmesg", "-w", "-r"]);

    if utils::has_magisk() {
        warn!("Magisk detected, skip post-fs-data!");
        return Ok(());
    }

    crate::android::module::init_module_dirs();

    let safe_mode = crate::android::utils::is_safe_mode();

    let wait = ScriptWait::Until(Instant::now() + defs::BOOT_STAGE_TIMEOUT);

    if safe_mode {
        // we should still ensure module directory exists in safe mode
        // because we may need to operate the module dir in safe mode
        warn!("safe mode, skip common post-fs-data.d scripts");
    } else {
        // Then exec common post-fs-data scripts
        if let Err(e) = crate::android::module::exec_common_scripts("post-fs-data.d", wait) {
            warn!("exec common post-fs-data scripts failed: {e}");
        }
        if let Err(e) = dynamic_manager::booted_load() {
            warn!("set dynamic manager failed: {e}");
        }
    }

    let module_dir = defs::MODULE_DIR;

    assets::ensure_binaries(true).with_context(|| "Failed to extract bin assets")?;

    crate::android::hot_install::clean_trash();

    // if we are in safe mode, we should disable all modules
    if safe_mode {
        warn!("safe mode, skip post-fs-data scripts and disable all modules!");
        if let Err(e) = module::disable_all_modules() {
            warn!("disable all modules failed: {e}");
        }
        return Ok(());
    }

    if let Err(e) = handle_updated_modules() {
        warn!("handle updated modules failed: {e}");
    }

    if let Err(e) = prune_modules() {
        warn!("prune modules failed: {e}");
    }

    // Refresh /metadata/watchdog/ksu/{modules.rc,preinit/} so the next boot's kernel hook sees the
    // current module set. Acts as a safety net when state was changed outside
    // of ksud's normal mutation commands.
    if let Err(e) = crate::android::module::regenerate_preinit() {
        warn!("regenerate preinit failed: {e}");
    }

    if let Err(e) = restorecon::restorecon() {
        warn!("restorecon failed: {e}");
    }

    // load sepolicy.rule
    if crate::android::module::load_sepolicy_rule().is_err() {
        warn!("load sepolicy.rule failed");
    }

    if let Err(e) = crate::android::profile::apply_sepolies() {
        warn!("apply root profile sepolicy failed: {e}");
    }

    feature::init_forced_features();

    // load feature config
    if is_safe_mode() {
        warn!("safe mode, skip load feature config");
    } else if let Err(e) = crate::android::feature::init_features() {
        warn!("init features failed: {e}");
    }

    // Load susfs config entries that must capture metadata before mounts/overlays.
    crate::android::susfs::init_event::on_post_fs_data();

    // execute metamodule post-fs-data script first (priority)
    if let Err(e) = metamodule::exec_stage_script("post-fs-data", wait) {
        warn!("exec metamodule post-fs-data script failed: {e}");
    }

    // exec modules post-fs-data scripts
    if let Err(e) = module::exec_stage_script("post-fs-data", wait) {
        warn!("exec post-fs-data scripts failed: {e}");
    }

    // load system.prop
    if let Err(e) = module::load_system_prop() {
        warn!("load system.prop failed: {e}");
    }

    // execute metamodule mount script
    if let Err(e) = metamodule::exec_mount_script(module_dir) {
        warn!("execute metamodule mount failed: {e}");
    }

    // Load umount config and apply to kernel
    if let Err(e) = crate::android::umount_config::load_umount_config() {
        warn!("load umount config failed: {e}");
    }

    run_stage("post-mount", wait);

    std::env::set_current_dir("/").with_context(|| "failed to chdir to /")?;

    Ok(())
}

pub fn run_stage(stage: &str, wait: ScriptWait) {
    utils::umask(0);

    if utils::has_magisk() {
        warn!("Magisk detected, skip {stage}");
        return;
    }

    if is_safe_mode() {
        warn!("safe mode, skip {stage} scripts");
        return;
    }

    if let Err(e) = module::exec_common_scripts(&format!("{stage}.d"), wait) {
        warn!("Failed to exec common {stage} scripts: {e}");
    }

    // execute metamodule stage script first (priority)
    if let Err(e) = metamodule::exec_stage_script(stage, wait) {
        warn!("Failed to exec metamodule {stage} script: {e}");
    }

    // execute regular modules stage scripts
    if let Err(e) = module::exec_stage_script(stage, wait) {
        warn!("Failed to exec {stage} scripts: {e}");
    }
}

pub fn on_services() {
    if let Err(e) = ksucalls::ensure_uapi_version_matched() {
        error!("{e:#}, skip on_services");
        return;
    }

    match ksucalls::report_services() {
        Ok(true) => {}
        Ok(false) => {
            info!("services already started, skipping");
            return;
        }
        Err(e) => {
            error!("Failed to report services: {e:#}");
            return;
        }
    }

    info!("on_services triggered!");
    run_stage("service", ScriptWait::NoWait);
}

pub fn on_boot_completed() {
    if let Err(e) = ksucalls::ensure_uapi_version_matched() {
        error!("{e:#}, skip on_boot_completed");
        return;
    }

    ksucalls::report_boot_complete();
    if let Err(e) = write_last_success_boot_id() {
        warn!("failed to write last successful boot id: {e:#}");
    }
    info!("on_boot_completed triggered!");

    crate::android::preinit::on_boot_completed();

    run_stage("boot-completed", ScriptWait::NoWait);
    // Load susfs boot-completed
    if !is_safe_mode() {
        crate::android::susfs::init_event::on_boot_completed();
    }
}

const LAST_SUCCESS_BOOT_ID_PATH: &str =
    const_format::concatcp!(defs::WORKING_DIR, ".last_success_boot_id");

pub(crate) fn write_last_success_boot_id() -> Result<()> {
    let boot_id = std::fs::read_to_string("/proc/sys/kernel/random/boot_id")
        .context("failed to read boot_id device node")?
        .trim()
        .to_owned();
    if boot_id.is_empty() {
        bail!("boot_id device node is empty");
    }

    std::fs::write(LAST_SUCCESS_BOOT_ID_PATH, boot_id.as_bytes())
        .with_context(|| format!("failed to write {LAST_SUCCESS_BOOT_ID_PATH}"))?;

    Ok(())
}

fn catch_bootlog(logname: &str, command: &[&str]) -> Result<()> {
    use std::{os::unix::process::CommandExt, process::Stdio};

    let logdir = Path::new(defs::LOG_DIR);
    utils::ensure_dir_exists(logdir)?;
    let bootlog = logdir.join(format!("{logname}.log"));
    let oldbootlog = logdir.join(format!("{logname}.old.log"));

    if bootlog.exists() {
        std::fs::rename(&bootlog, oldbootlog)?;
    }

    let bootlog = std::fs::File::create(bootlog)?;

    let mut args = vec!["-s", "9", defs::BOOTLOG_TIMEOUT];
    args.extend_from_slice(command);
    // timeout -s 9 30s logcat > boot.log
    let result = unsafe {
        std::process::Command::new("timeout")
            .process_group(0)
            .pre_exec(|| {
                utils::switch_cgroups();
                Ok(())
            })
            .args(args)
            .stdout(Stdio::from(bootlog))
            .spawn()
    };

    if let Err(e) = result {
        warn!("Failed to start logcat: {e:#}");
    }

    Ok(())
}

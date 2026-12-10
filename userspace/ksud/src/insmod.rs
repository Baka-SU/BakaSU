use std::{
    ffi::{CStr, CString},
    fs,
    path::{Path, PathBuf},
};

use anyhow::{Context, Result};

#[derive(clap::Args, Debug)]
pub struct InsmodArgs {
    /// kernel module path
    pub module: PathBuf,
    /// module load parameters (e.g. key=val key2=val2)
    #[arg(trailing_var_arg = true, allow_hyphen_values = true, num_args = 0..)]
    pub params: Vec<String>,
}

#[cfg(target_os = "android")]
fn load_module(module_data: &[u8], cparams: &CStr) -> Result<()> {
    // KSU_IOCTL_LOOKUP_SYMBOLS was introduced in UAPI v6. Prefer resolving the
    // module's undefined (non-exported) symbols through it; older kernels, or a
    // failed lookup, fall back to /proc/kallsyms.
    const LOOKUP_SYMBOL_UAPI_VERSION: u32 = 6;

    if crate::android::ksucalls::get_info().uapi_version >= LOOKUP_SYMBOL_UAPI_VERSION {
        ksuinit::load_module_with_resolver(module_data, cparams, |names| {
            crate::android::ksucalls::lookup_symbols(names).or_else(|e| {
                log::warn!("kernel symbol lookup failed: {e:#}, using /proc/kallsyms");
                ksuinit::resolve_kallsyms(names)
            })
        })
    } else {
        log::info!("kernel symbol lookup unsupported, using /proc/kallsyms");
        ksuinit::load_module(module_data, cparams)
    }
}

#[cfg(not(target_os = "android"))]
fn load_module(module_data: &[u8], cparams: &CStr) -> Result<()> {
    ksuinit::load_module(module_data, cparams)
}

pub fn insmod(module: &Path, params: &[String]) -> Result<()> {
    let module = module
        .canonicalize()
        .with_context(|| format!("resolve module path failed: {}", module.display()))?;
    let cparams = CString::new(params.join(" "))?;
    let module_data =
        fs::read(&module).with_context(|| format!("read module failed: {}", module.display()))?;

    load_module(&module_data, &cparams)
        .with_context(|| format!("load module failed: {}", module.display()))?;

    println!("Loaded kernel module: {}", module.display());
    Ok(())
}

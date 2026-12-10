use anyhow::Result;
use clap::Parser;

#[cfg(target_os = "linux")]
use crate::insmod::InsmodArgs;
use crate::{
    apk_sign,
    boot_patch::{BootPatchArgs, BootRestoreArgs},
    defs,
    lkm_image::BootPatchV2Args,
};

/// KernelSU cli for non-android
#[derive(Parser, Debug)]
#[command(author, version = defs::VERSION_NAME, about, long_about = None)]
struct Args {
    #[command(subcommand)]
    command: Commands,
}

#[derive(clap::Subcommand, Debug)]
enum Commands {
    /// Patch boot or init_boot images to apply KernelSU
    BootPatch(BootPatchArgs),

    /// Restore boot or init_boot images patched by KernelSU
    BootRestore(BootRestoreArgs),

    /// Patch KernelSU into a boot image
    ///
    /// Always operates on a boot image; never selects init_boot or vendor_boot.
    BootPatchV2(BootPatchV2Args),

    /// Get apk size and hash
    GetSign {
        /// apk path
        apk: String,
    },

    /// show supported kmi versions
    SupportedKmis,

    /// Load a kernel module with kallsyms access
    #[cfg(target_os = "linux")]
    Insmod(InsmodArgs),
}

pub fn run() -> Result<()> {
    env_logger::init();

    let cli = Args::parse();

    log::info!("command: {:?}", cli.command);

    let result = match cli.command {
        Commands::GetSign { apk } => {
            let sign = apk_sign::get_apk_signature(&apk)?;
            println!("size: {:#x}, hash: {}", sign.0, sign.1);
            Ok(())
        }

        Commands::BootPatch(boot_patch) => crate::boot_patch::patch(boot_patch),

        Commands::BootRestore(boot_restore) => crate::boot_patch::restore(boot_restore),

        Commands::BootPatchV2(patch) => crate::lkm_image::patch_boot(&patch),

        Commands::SupportedKmis => {
            let kmi = crate::assets::list_supported_kmi()?;
            for kmi in &kmi {
                println!("{kmi}");
            }
            Ok(())
        }

        #[cfg(target_os = "linux")]
        Commands::Insmod(args) => crate::insmod::insmod(&args.module, &args.params),
    };

    if let Err(e) = &result {
        log::error!("Error: {e:?}");
    }
    result
}

use anyhow::{Context, Result};

pub fn unload() -> Result<()> {
    rustix::system::delete_module(c"kernelsu", 0).context(
        "Failed to unload kernelsu. Make sure KernelSU was loaded with unloadable=1 and all KernelSU descriptors are closed",
    )?;
    println!("KernelSU unloaded");
    Ok(())
}

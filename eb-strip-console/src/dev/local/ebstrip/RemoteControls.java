package dev.local.ebstrip;

import java.io.File;

/**
 * Default remote-control pages for the EB devices. Bitwig looks for a device's "Default.bwremotecontrols" in the user's
 * library first and then in its own device-settings/&lt;device UUID&gt; folder. For an EB device, answer the second with the
 * folder this mod brings (package/remote-controls, written by gen_remote_pages.py), so pages a user saved still win.
 */
final class RemoteControls {
    private RemoteControls() {}

    /** The folder that holds the device's default pages: ours when we have one, else Bitwig's. */
    static File folder(File bitwigs, String device) {
        if (device == null || !device.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) return bitwigs;
        File ours = Strip.MOD.resource("remote_controls").resolveSibling(device).toFile();
        return new File(ours, "Default.bwremotecontrols").isFile() ? ours : bitwigs;
    }
}

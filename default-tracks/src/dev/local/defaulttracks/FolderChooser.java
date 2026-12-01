package dev.local.defaulttracks;

import bml.notifications.Notifications;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * A folder picker for the preset location (Bitwig's Settings has no text field). Bitwig runs with AWT headless,
 * so the dialog is the system's own: macOS's through osascript, Windows' through PowerShell.
 */
final class FolderChooser {
    private FolderChooser() {}

    static void choose() {
        // The dialog waits for the user, so keep it off Bitwig's UI thread.
        Thread thread = new Thread(FolderChooser::run, "default-tracks-folder");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run() {
        try {
            File start = PresetFinder.searchRoot();
            if (!start.isDirectory()) start = PresetFinder.userLibrary();
            String out = WINDOWS ? chooseOnWindows(start) : chooseOnMac(start);
            if (out == null) return;
            File folder = new File(out);
            Settings.setCustomFolder(folder.getPath());
            Settings.setLocation(1);
            DefaultTracks.MOD.log("preset folder set to " + folder);
            Notifications.toast("Default Tracks: using " + folder.getPath());
        } catch (Throwable t) {
            DefaultTracks.MOD.log("folder dialog failed", t);
            Notifications.toast("Default Tracks: could not open the folder dialog");
        }
    }

    private static final boolean WINDOWS =
            System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows");

    /** The chosen folder, or null when the dialog was cancelled or couldn't open. */
    private static String chooseOnMac(File start) throws Exception {
        String script = "tell application \"System Events\"\n"
                + "activate\n"
                + "set f to choose folder with prompt \"Choose the folder with your Default track presets\""
                + (start.isDirectory() ? " default location (POSIX file \"" + start.getPath().replace("\"", "\\\"") + "\")" : "")
                + "\nend tell\n"
                + "POSIX path of f";
        return run(List.of("osascript", "-e", script));
    }

    private static String chooseOnWindows(File start) throws Exception {
        String script = "[Console]::OutputEncoding = [System.Text.Encoding]::UTF8; "
                + "Add-Type -AssemblyName System.Windows.Forms; "
                + "$d = New-Object System.Windows.Forms.FolderBrowserDialog; "
                + "$d.Description = 'Choose the folder with your Default track presets'; "
                + (start.isDirectory() ? "$d.SelectedPath = '" + start.getPath().replace("'", "''") + "'; " : "")
                + "$owner = New-Object System.Windows.Forms.Form -Property @{TopMost = $true}; "
                + "if ($d.ShowDialog($owner) -eq [System.Windows.Forms.DialogResult]::OK) { [Console]::Out.Write($d.SelectedPath) } else { exit 1 }";
        return run(List.of("powershell.exe", "-NoProfile", "-STA", "-ExecutionPolicy", "Bypass", "-Command", script));
    }

    private static String run(List<String> command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        if (process.waitFor() != 0 || out.isEmpty()) {
            DefaultTracks.MOD.log("folder dialog ended: " + out);   // cancelled, or no dialog possible
            return null;
        }
        return out;
    }
}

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

    static void choose() { choose(false); }

    /** fromSettings: opened by picking Custom folder in Bitwig's Settings rather than from the Commander. */
    static void choose(boolean fromSettings) {
        // The dialog waits for the user, so keep it off Bitwig's UI thread.
        Thread thread = new Thread(() -> run(fromSettings), "default-tracks-folder");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run(boolean fromSettings) {
        try {
            File start = PresetFinder.searchRoot();
            if (!start.isDirectory()) start = PresetFinder.userLibrary();
            String out = WINDOWS ? chooseOnWindows(start) : chooseOnMac(start);
            if (out == FAILED) {
                Notifications.toast("Default Tracks: the folder dialog couldn't open (see the log)");
                return;
            }
            if (out == null) {
                if (fromSettings && Settings.customFolder().isBlank()) {
                    Notifications.toast("Default Tracks: no folder chosen, so your user library is still used");
                }
                return;
            }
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

    /** Returned (by identity) when the dialog couldn't open at all, as opposed to being cancelled (null). */
    private static final String FAILED = new String("failed");

    /**
     * The chosen folder, null when cancelled, or {@link #FAILED}. The dialog is osascript's own: until 0.1.0-dev.15
     * it was System Events', which needs the Automation permission; once that was denied the dialog never opened.
     * "activate" brings osascript itself to the front, so the dialog isn't hidden behind Bitwig.
     */
    private static String chooseOnMac(File start) throws Exception {
        String script = "activate\n"
                + "set f to choose folder with prompt \"Choose the folder with your Default track presets\""
                + (start.isDirectory() ? " default location (POSIX file \"" + start.getPath().replace("\\", "\\\\").replace("\"", "\\\"") + "\")" : "")
                + "\nPOSIX path of f";
        return run(List.of("/usr/bin/osascript", "-e", script));
    }

    /** Marks the chosen folder in the output, which can also hold PowerShell's own messages. */
    private static final String MARK = "DEFAULT-TRACKS-FOLDER:";

    private static String chooseOnWindows(File start) throws Exception {
        // FolderBrowserDialog needs PowerShell in single-threaded apartment mode (-STA). The output is UTF-8 without
        // a byte-order mark, the progress stream is silenced (PowerShell writes it as "#< CLIXML" when redirected),
        // and the chosen folder is marked so nothing else in the output can be mistaken for it.
        String script = "$ProgressPreference = 'SilentlyContinue'; "
                + "[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding $false; "
                + "Add-Type -AssemblyName System.Windows.Forms; "
                + "[System.Windows.Forms.Application]::EnableVisualStyles(); "
                + "$d = New-Object System.Windows.Forms.FolderBrowserDialog; "
                + "$d.Description = 'Choose the folder with your Default track presets'; "
                + "$d.ShowNewFolderButton = $true; "
                + (start.isDirectory() ? "$d.SelectedPath = '" + start.getPath().replace("'", "''") + "'; " : "")
                // an invisible always-on-top owner, so the dialog opens in front of Bitwig rather than behind it
                + "$owner = New-Object System.Windows.Forms.Form -Property @{TopMost = $true; ShowInTaskbar = $false}; "
                + "$result = $d.ShowDialog($owner); $owner.Dispose(); "
                + "if ($result -eq [System.Windows.Forms.DialogResult]::OK) { [Console]::Out.Write('" + MARK + "' + $d.SelectedPath) } "
                + "else { exit 1 }";
        String out = run(List.of(powershell(), "-NoProfile", "-NonInteractive", "-STA", "-Command", script));
        if (out == null || out == FAILED) return out;
        int at = out.lastIndexOf(MARK);
        if (at < 0) {
            DefaultTracks.MOD.log("folder dialog gave no folder: " + out);
            return null;
        }
        String folder = out.substring(at + MARK.length()).trim();
        return folder.isEmpty() ? null : folder;
    }

    /** Windows PowerShell from its fixed place in Windows, so a changed PATH can't hide or replace it. */
    private static String powershell() {
        String root = System.getenv("SystemRoot");
        if (root != null) {
            File exe = new File(root, "System32\\WindowsPowerShell\\v1.0\\powershell.exe");
            if (exe.isFile()) return exe.getPath();
        }
        return "powershell.exe";
    }

    private static String run(List<String> command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        process.getOutputStream().close();   // nothing to send; an open input can keep PowerShell waiting
        String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8)
                .replace("\uFEFF", "").trim();
        int code = process.waitFor();
        if (code != 0 || out.isEmpty()) {
            DefaultTracks.MOD.log("folder dialog ended (" + code + "): " + out);
            // osascript reports a cancel as error -128; the Windows script exits with 1 on cancel and prints nothing
            boolean cancelled = out.contains("-128") || (code == 1 && out.isEmpty());
            return cancelled ? null : FAILED;
        }
        return out;
    }
}

package dev.local.defaulttracks;

/** The mod's saved settings. */
final class Settings {
    private Settings() {}

    static int location() { return DefaultTracks.MOD.settings().getInt("location", 0); }          // 0 user library, 1 custom folder
    static void setLocation(int n) { DefaultTracks.MOD.settings().putInt("location", n); }
    /**
     * The Preset location choice in Bitwig's Settings. Switching to Custom folder opens the folder dialog, so the
     * folder doesn't have to be chosen separately from the Commander.
     */
    static void chooseLocation(int n) {
        int before = location();
        setLocation(n);
        if (n == 1 && before != 1) FolderChooser.choose(true);
    }

    static boolean useCustomFolder() { return location() == 1; }
    static String customFolder() { return DefaultTracks.MOD.settings().get("folder", ""); }
    static void setCustomFolder(String path) { DefaultTracks.MOD.settings().put("folder", path); }
}

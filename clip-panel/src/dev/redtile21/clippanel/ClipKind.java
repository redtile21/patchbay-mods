package dev.redtile21.clippanel;

/**
 * Native Bitwig 6 clip categories shown as filter buttons in Clip Panel.
 */
public enum ClipKind {
    ALL("All", "browser/all.svg"),
    NOTE("Note", "browser/note_clip.svg"),
    AUDIO("Audio", "browser/audio_clip.svg"),
    AUTOMATION("Auto", "browser/automation_clip.svg");

    private final String label;
    private final String iconPath;

    ClipKind(String label, String iconPath) {
        this.label = label;
        this.iconPath = iconPath;
    }

    public String label() {
        return label;
    }

    public String iconPath() {
        return iconPath;
    }
}

package dev.local.arrangements;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Puts a finished temporary file in place of the target. macOS replaces a file that is open; Windows refuses while
 * anything (a sync client like OneDrive or Dropbox, a virus scanner) has it open, so this retries for about a second
 * and then copies over the target. Plain Java, no Bitwig names.
 */
final class Replace {
    private Replace() {}

    static void file(File temp, File target) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                try {
                    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            } catch (IOException e) {
                last = e;
                try {
                    Thread.sleep(200);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        Fields.MOD.log("could not move " + temp.getName() + " into place (" + last + "); copying over it instead");
        Files.copy(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        if (!temp.delete()) temp.deleteOnExit();
    }
}

package island.wardrobe;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

public final class StandaloneUpdate {
    private StandaloneUpdate() {}

    public static void main(String[] args) throws Exception {
        long process = Long.parseLong(args[0]);
        Path installed = Path.of(args[1]);
        Path downloaded = Path.of(args[2]);
        if (ProcessHandle.of(process).isPresent()) {
            ProcessHandle.of(process).ifPresent(handle -> handle.onExit().orTimeout(12, TimeUnit.HOURS).join());
        }
        if (Files.isSymbolicLink(installed) || !matches(installed, args[3]) || !matches(downloaded, args[4])) {
            throw new IllegalStateException("The installed jar or downloaded update changed while waiting for Minecraft");
        }
        Path staged = Files.createTempFile(installed.getParent(), "wardrobe-update-", ".tmp");
        try {
            Files.copy(downloaded, staged, StandardCopyOption.REPLACE_EXISTING);
            if (!matches(staged, args[4])) throw new IllegalStateException("The staged update changed");
            Files.move(staged, installed, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(staged);
        }
        try (var paths = Files.walk(downloaded.getParent())) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
                try {
                    Files.deleteIfExists(path);
                } catch (java.io.IOException ordinaryCleanupFailure) {
                    path.toFile().deleteOnExit();
                }
            }
        }
    }

    private static boolean matches(Path path, String expected) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        try (var input = new DigestInputStream(Files.newInputStream(path), digest)) {
            input.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest()).equals(expected);
    }
}

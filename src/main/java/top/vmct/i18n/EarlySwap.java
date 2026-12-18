package top.vmct.i18n;

import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Standalone JDK-only worker so Windows can release the mod file before replacement. */
public final class EarlySwap {
    static String hash(Path path) throws Exception {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Not a regular file: " + path);
        var digest = MessageDigest.getInstance("SHA-256");
        try (var stream = Files.newInputStream(path)) {
            byte[] block = new byte[65536];
            for (int n; (n = stream.read(block)) != -1;) digest.update(block, 0, n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    public static void main(String[] args) throws Exception {
        var parent = ProcessHandle.of(Long.parseLong(args[0]));
        if (parent.isPresent()) parent.get().onExit().get(120, java.util.concurrent.TimeUnit.SECONDS);
        Path target = Path.of(args[1]);
        Path staged = Path.of(args[2]);
        Path backup = Path.of(args[5]);
        if (!hash(backup).equals(args[6]) || !hash(staged).equals(args[4]) || !hash(target).equals(args[3]))
            throw new IOException("File changed after staging. Skipping replacement.");
        Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        // Deleting a running JAR may be denied on Windows. The replacement is already complete.
        try {
            Files.delete(staged.resolveSibling("worker.jar"));
            Files.delete(staged.getParent());
        } catch (IOException ignored) {}
        System.out.println("Installed " + args[4] + " in " + target);
    }
}

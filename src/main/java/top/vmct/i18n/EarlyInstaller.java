package top.vmct.i18n;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.*;

/** Offline installation only. Forge has already created its window by locator discovery. */
public final class EarlyInstaller {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Expected original.jar output.jar");
        Path source = Path.of(args[0]);
        Path output = Path.of(args[1]).toAbsolutePath();
        var resource = EarlyInstaller.class.getResourceAsStream("/super-early.zip");
        if (resource == null) throw new IOException("Build with --super-early first");
        Path temp = Files.createTempFile(output.getParent(), ".vmct-", ".tmp");
        try (var patch = new ZipInputStream(resource); var original = new ZipFile(source.toFile())) {
            var header = patch.getNextEntry();
            String renderer = "com/bawnorton/super_early/StartupScreenRenderer.class";
            var entry = original.getEntry(renderer);
            if (header == null || !header.getName().equals("renderer.sha256") || entry == null)
                throw new IOException("Expected Super Early 1.1.0");
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(original.getInputStream(entry).readAllBytes());
            if (!HexFormat.of().formatHex(digest).equals(new String(patch.readAllBytes(), java.nio.charset.StandardCharsets.US_ASCII)))
                throw new IOException("Unsupported or already patched Super Early renderer");
            try (var jar = new ZipOutputStream(Files.newOutputStream(temp))) {
                var entries = original.entries();
                while (entries.hasMoreElements()) {
                    var item = entries.nextElement();
                    if (item.getName().equals(renderer)) continue;
                    jar.putNextEntry(new ZipEntry(item.getName()));
                    try (var stream = original.getInputStream(item)) {
                        stream.transferTo(jar);
                    }
                }
                boolean replaced = false;
                for (ZipEntry item; (item = patch.getNextEntry()) != null;) {
                    replaced |= item.getName().equals(renderer);
                    jar.putNextEntry(new ZipEntry(item.getName()));
                    patch.transferTo(jar);
                }
                if (!replaced) throw new IOException("Incomplete Super Early patch");
            }
            Files.move(temp, output);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}

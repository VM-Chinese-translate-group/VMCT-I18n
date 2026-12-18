package top.vmct.i18n;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Match the signed catalog against the original, even after a managed update. */
record EarlyUpdate(Path target, Path original, Path folder, String currentHash,
                   String originalHash, String installedPatch) {
    private static final String ID = "super_early";
    private static final String RENDERER = "com/bawnorton/super_early/StartupScreenRenderer.class";

    static EarlyUpdate find(Path instance, Catalog.Target game) {
        if (game.side() != Catalog.Side.CLIENT || !game.loader().equals("forge")
                || !game.minecraft().equals("1.20.1") || !game.loaderVersion().equals("47.4.10")) return null;
        Path mods = instance.toAbsolutePath().normalize().resolve("mods");
        Path folder = mods.resolveSibling("vmct-i18n").resolve("early").resolve(ID);
        try {
            Path target = game.modFiles().get(ID);
            // Transformation services may not be included in Forge's discovered mod list.
            if (target == null) {
                try (var paths = Files.list(mods)) {
                    var found = paths.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)
                            .matches("super[_-]?early.*\\.jar")).toList();
                    if (found.size() != 1) return null;
                    target = found.get(0);
                }
            }
            target = target.toAbsolutePath().normalize();
            if (!mods.equals(target.getParent()) || !target.toString().endsWith(".jar")
                    || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) return null;
            try (var jar = new ZipFile(target.toFile())) {
                if (jar.getEntry(RENDERER) == null) return null;
            }
            String hash = EarlySwap.hash(target);
            Path state = folder.resolve(hash + ".state");
            if (!Files.isRegularFile(state)) return new EarlyUpdate(target, target, folder, hash, hash, "");
            var lines = Files.readAllLines(state);
            if (lines.size() != 2 || !lines.get(0).matches("[a-f0-9]{64}")) return null;
            Path backup = folder.resolve(lines.get(0) + ".original.jar");
            if (!EarlySwap.hash(backup).equals(lines.get(0))) throw new IOException("Invalid backup");
            return new EarlyUpdate(target, backup, folder, hash, lines.get(0), lines.get(1));
        } catch (Exception e) {
            PatchRepository.info("Cannot inspect Super Early: " + e);
            return null;
        }
    }

    Catalog.Target withOriginal(Catalog.Target game) {
        var versions = new HashMap<>(game.installed());
        var files = new HashMap<>(game.modFiles());
        versions.putIfAbsent(ID, "1.1.0");
        files.put(ID, original);
        return new Catalog.Target(game.minecraft(), game.loader(), game.loaderVersion(), game.side(), versions, files);
    }

    boolean schedule(Catalog.Patch patch, byte[] archive) {
        try {
            boolean restore = Files.exists(folder.resolve("disable"));
            if (restore && installedPatch.isEmpty()) return false;
            if (!restore && installedPatch.equals(patch.digest())) return true;
            Files.createDirectories(folder);
            Path backup = folder.resolve(originalHash + ".original.jar");
            if (!Files.exists(backup)) {
                Path copy = Files.createTempFile(folder, "original-", ".tmp");
                try {
                    Files.copy(original, copy, StandardCopyOption.REPLACE_EXISTING);
                    if (!EarlySwap.hash(copy).equals(originalHash)) throw new IOException("Source changed");
                    Files.move(copy, backup);
                } finally {
                    Files.deleteIfExists(copy);
                }
            }
            if (!EarlySwap.hash(backup).equals(originalHash)) throw new IOException("Invalid backup");
            Path work = Files.createTempDirectory(folder, "pending-");
            Path staged = work.resolve("replacement.tmp");
            if (restore) Files.copy(backup, staged);
            else EarlyInstaller.apply(backup, staged, new ByteArrayInputStream(archive));
            String nextHash = EarlySwap.hash(staged);
            if (!restore) PatchRepository.write(folder.resolve(nextHash + ".state"),
                    (originalHash + "\n" + patch.digest() + "\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            String worker = EarlySwap.class.getName();
            String file = worker.replace('.', '/') + ".class";
            Path helper = work.resolve("worker.jar");
            try (var input = EarlySwap.class.getResourceAsStream("/" + file);
                 var jar = new ZipOutputStream(Files.newOutputStream(helper))) {
                jar.putNextEntry(new ZipEntry(file));
                Objects.requireNonNull(input).transferTo(jar);
            }
            String workerDigest = EarlySwap.hash(helper);
            String exe = File.separatorChar == '\\' ? "javaw.exe" : "java";
            var command = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", exe).toString(),
                    "-cp", helper.toString(), worker, Long.toString(ProcessHandle.current().pid()),
                    target.toString(), staged.toString(), currentHash, nextHash, backup.toString(), originalHash)
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(folder.resolve("install.log").toFile()));
            // Launch only during orderly shutdown, after the game has finished using this session's mod.
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    if (!workerDigest.equals(EarlySwap.hash(helper))) throw new IOException("Changed worker");
                    command.start();
                } catch (Exception e) { System.err.println("VMCT Super Early: " + e); }
            }, "VMCT Super Early"));
            PatchRepository.info("Super Early " + (restore ? "restore" : "update") + " staged for game exit.");
        } catch (Exception e) {
            PatchRepository.info("Skipping Super Early update: " + e);
        }
        return false;
    }
}

package top.vmct.i18n;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class PatchRepository {
    private final Path folder;
    private final PublicKey publicKey;
    private final Downloads downloads;
    private final Function<Catalog.Patch, DownloadProgress> progress;

    PatchRepository(Path folder, PublicKey publicKey, Downloads downloads,
                    Function<Catalog.Patch, DownloadProgress> progress) {
        this.folder = folder;
        this.publicKey = publicKey;
        this.downloads = downloads;
        this.progress = progress;
    }

    interface Downloads {
        byte[] read(boolean github, String name, int maximum, int exact, DownloadProgress observer) throws IOException;
    }

    interface OpenPatch<T> {
        T open(Path file, Catalog.Patch patch, byte[] verifiedArchive) throws IOException;
    }

    private record SignedCatalog(Catalog catalog, byte[] bytes) {}

    <T> List<T> resolve(Catalog.Target game, LocalDate today, OpenPatch<T> open) throws IOException {
        Files.createDirectories(folder);
        try (var channel = FileChannel.open(folder.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.tryLock()) {
            SignedCatalog cached = loadCatalog();
            if (lock == null) return useLocal(game, cached, open);
            return resolveLocked(game, today, cached, open);
        } catch (OverlappingFileLockException e) {
            return useLocal(game, loadCatalog(), open);
        }
    }

    private <T> List<T> resolveLocked(Catalog.Target game, LocalDate today, SignedCatalog cached, OpenPatch<T> open)
            throws IOException {
        Map<String, T> local = new HashMap<>();
        List<Catalog.Patch> previous = cached == null ? List.of() : cached.catalog.matching(game);
        for (var patch : previous) {
            T mod = openLocal(patch, open);
            if (mod != null) local.put(patch.id(), mod);
        }

        Path checked = folder.resolve("checked-day");
        String day = today.toString();
        // Check for updates once per local day. Repair missing JARs using the signed catalog already on disk.
        if (cached != null && Files.isRegularFile(checked) && day.equals(Files.readString(checked))) {
            return activate(game, cached, cached, previous, local, open);
        }
        write(checked, day.getBytes(StandardCharsets.US_ASCII));
        SignedCatalog updated;
        try {
            updated = fetchCatalog(cached);
        } catch (IOException e) {
            info("Catalog unavailable. Using compatible cached patches. " + e.getMessage());
            return List.copyOf(local.values());
        }

        return activate(game, updated, cached, previous, local, open);
    }

    private <T> List<T> activate(Catalog.Target game, SignedCatalog updated, SignedCatalog cached,
                                 List<Catalog.Patch> previous, Map<String, T> local, OpenPatch<T> open) throws IOException {
        boolean ready = true;
        List<T> result = new ArrayList<>();
        for (var patch : updated.catalog.matching(game)) {
            T loaded = previous.contains(patch) ? local.get(patch.id()) : openLocal(patch, open);
            if (loaded == null) {
                try {
                    loaded = download(patch, open);
                } catch (IOException | RuntimeException e) {
                    ready = false;
                    loaded = local.get(patch.id());
                    info("Patch unavailable for " + patch.target() + ". " + e.getMessage());
                }
            }
            if (loaded != null) result.add(loaded);
        }
        if (ready && (cached == null || updated.catalog.sequence() != cached.catalog.sequence())) {
            write(folder.resolve("catalog.signed"), updated.bytes);
        }
        return List.copyOf(result);
    }

    private SignedCatalog loadCatalog() {
        Path path = folder.resolve("catalog.signed");
        try {
            if (!Files.isRegularFile(path) || Files.size(path) > Catalog.MAX_CATALOG_BYTES) return null;
            byte[] bytes = Files.readAllBytes(path);
            return new SignedCatalog(Catalog.verify(bytes, publicKey), bytes);
        } catch (IOException e) {
            info("Ignoring invalid cached catalog: " + e.getMessage());
            return null;
        }
    }

    private SignedCatalog fetchCatalog(SignedCatalog local) throws IOException {
        IOException last = null;
        for (boolean github : new boolean[]{false, true}) {
            try {
                byte[] bytes = downloads.read(github, "catalog.signed", Catalog.MAX_CATALOG_BYTES, 0, DownloadProgress.NONE);
                Catalog catalog = Catalog.verify(bytes, publicKey);
                if (local != null && (catalog.sequence() < local.catalog.sequence()
                        || (catalog.sequence() == local.catalog.sequence() && !Arrays.equals(bytes, local.bytes)))) {
                    throw new IOException("Stale catalog");
                }
                return new SignedCatalog(catalog, bytes);
            } catch (IOException e) {
                last = e;
                info("Catalog check failed via " + (github ? "GitHub" : "ESA") + ": " + e.getMessage());
            }
        }
        throw last;
    }

    private <T> List<T> useLocal(Catalog.Target game, SignedCatalog cached, OpenPatch<T> open) {
        if (cached == null) return List.of();
        List<T> result = new ArrayList<>();
        for (var patch : cached.catalog.matching(game)) {
            T mod = openLocal(patch, open);
            if (mod != null) result.add(mod);
        }
        return List.copyOf(result);
    }

    private <T> T openLocal(Catalog.Patch patch, OpenPatch<T> open) {
        Path jar = folder.resolve(patch.filename());
        try {
            if (Files.isRegularFile(jar) && Files.size(jar) == patch.bytes()) {
                byte[] bytes = Files.readAllBytes(jar);
                if (verified(patch, bytes)) return open.open(jar, patch, bytes);
            }
        } catch (IOException | RuntimeException e) {
            info("Ignoring invalid cache entry " + patch.filename() + ": " + e.getMessage());
        }
        return null;
    }

    private <T> T download(Catalog.Patch patch, OpenPatch<T> open) throws IOException {
        info("Downloading " + patch.target() + " " + patch.targetVersion() + ", " + patch.bytes() + " bytes");
        IOException last = null;
        try (DownloadProgress status = progress.apply(patch)) {
            for (boolean github : new boolean[]{false, true}) {
                try {
                    byte[] bytes = downloads.read(github, patch.filename(), patch.bytes(), patch.bytes(), status);
                    status.verifying();
                    if (!verified(patch, bytes)) throw new IOException("Patch size or SHA-256 mismatch");
                    Path jar = folder.resolve(patch.filename());
                    write(jar, bytes);
                    T result = open.open(jar, patch, bytes);
                    info("Verified " + patch.id() + " " + patch.patchVersion() + " via " + (github ? "GitHub" : "ESA"));
                    return result;
                } catch (IOException e) {
                    last = e;
                    info("Patch transfer failed via " + (github ? "GitHub" : "ESA") + ": " + e.getMessage());
                }
            }
        }
        throw last;
    }

    private static boolean verified(Catalog.Patch patch, byte[] bytes) {
        try {
            return bytes.length == patch.bytes() && patch.digest().equals(
                    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static void write(Path destination, byte[] bytes) throws IOException {
        Path temporary = Files.createTempFile(destination.getParent(), ".patch-", ".part");
        try {
            Files.write(temporary, bytes);
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    static void info(String message) {
        System.out.println("[VMCT i18n] " + message);
    }
}

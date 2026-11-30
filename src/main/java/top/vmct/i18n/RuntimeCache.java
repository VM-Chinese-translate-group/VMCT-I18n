package top.vmct.i18n;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

final class RuntimeCache {
    private static final Pattern RUNTIME_NAME = Pattern.compile("vmct-i18n-runtime-([0-9a-f]{8})[0-9a-f]{56}\\.jar");
    private static final Map<Path, RuntimeCache> CACHES = new HashMap<>();

    private final FileChannel leases;
    private final Map<Long, FileLock> inUse = new HashMap<>();

    private RuntimeCache(Path directory) throws IOException {
        // Keep one channel per directory for the JVM lifetime. Closing another channel
        // to the same file can release this process's locks on some file systems.
        leases = FileChannel.open(directory.resolve(".runtime-leases"), StandardOpenOption.CREATE,
                StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
    }

    static synchronized RuntimeCache retain(Path runtime) throws IOException {
        Path directory = runtime.getParent().toRealPath();
        RuntimeCache cache = CACHES.get(directory);
        if (cache == null) {
            cache = new RuntimeCache(directory);
            CACHES.put(directory, cache);
        }
        cache.retainLease(leasePosition(runtime));
        return cache;
    }

    private synchronized void retainLease(long position) throws IOException {
        if (!inUse.containsKey(position)) {
            inUse.put(position, leases.lock(position, 1, true));
        }
    }

    synchronized void prune(Path current) {
        try (var candidates = Files.newDirectoryStream(current.getParent())) {
            for (Path candidate : candidates) {
                long position = leasePosition(candidate);
                if (position < 0 || inUse.containsKey(position)) continue;
                if (!Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) continue;
                try (var unused = leases.tryLock(position, 1, false)) {
                    if (unused != null) Files.deleteIfExists(candidate);
                } catch (OverlappingFileLockException e) {
                    // Another loader in this JVM has a lease.
                } catch (IOException e) {
                    PatchRepository.info("Could not remove old localization runtime " + candidate.getFileName()
                            + ". " + e.getMessage());
                }
            }
        } catch (IOException | DirectoryIteratorException e) {
            PatchRepository.info("Could not list old localization runtimes. " + e.getMessage());
        }
    }

    private static long leasePosition(Path runtime) {
        // A digest prefix selects a byte range in one persistent lock file. A
        // collision keeps both JARs until there is no active lease for that range.
        var name = RUNTIME_NAME.matcher(runtime.getFileName().toString());
        return name.matches() ? Long.parseLong(name.group(1), 16) : -1;
    }
}

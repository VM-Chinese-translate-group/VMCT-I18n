package top.vmct.i18n;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.spec.X509EncodedKeySpec;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

final class PatchBootstrap {
    private PatchBootstrap() {}

    static String version() throws IOException {
        try (var input = PatchBootstrap.class.getResourceAsStream("/vmct-entry-version.txt")) {
            if (input == null) throw new IOException("Entry version is missing");
            return new String(input.readAllBytes(), StandardCharsets.US_ASCII).strip();
        }
    }

    private record Loaded(RuntimeMod.Patch mod, byte[] early) {}

    static List<RuntimeMod.Patch> resolve(Path instance, Catalog.Target target, Map<String, String> displayNames) {
        try (var input = PatchBootstrap.class.getResourceAsStream("/vmct-catalog-public.der")) {
            if (input == null) throw new IOException("Catalog public key is missing");
            var publicKey = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(input.readAllBytes()));
            var repository = new PatchRepository(instance.resolve("vmct-i18n"), publicKey, new ReleaseDownloads(),
                    // Dedicated servers report downloads only in the startup log.
                    patch -> target.side() == Catalog.Side.CLIENT
                            ? DownloadProgress.Dialog.open(instance, patch.target() + " " + patch.targetVersion())
                            : DownloadProgress.NONE);
            var early = EarlyUpdate.find(instance, target);
            var game = early == null ? target : early.withOriginal(target);
            var loaded = repository.resolve(game, LocalDate.now(), (patch, archive) -> {
                if (patch.distribution() == Catalog.Distribution.EARLY) {
                    if (early == null || !patch.id().equals("vmct_i18n_super_early")
                            || !patch.targetDigest().equals(early.originalHash()))
                        throw new IOException("Unrecognized early patch target");
                    return new Loaded(new RuntimeMod.Patch(patch, "Super Early", "VM汉化组",
                            List.of(), Map.of()), archive);
                }
                var mod = RuntimeMod.Patch.read(patch, displayNames.get(patch.target()), archive);
                if (patch.distribution() == Catalog.Distribution.RESOURCE && (!mod.mixins().isEmpty()
                        || mod.resources().keySet().stream().anyMatch(name -> name.endsWith(".class")
                        || !(name.startsWith("assets/") || name.startsWith("licenses/"))))) {
                    throw new IOException("Invalid resource-only patch: " + patch.id());
                }
                return new Loaded(mod, null);
            });
            // Only schedule the final selection, never a cached candidate superseded by an update.
            var mods = new java.util.ArrayList<RuntimeMod.Patch>();
            for (var item : loaded) {
                if (item.early() == null || early.schedule(item.mod().metadata(), item.early()))
                    mods.add(item.mod());
            }
            return List.copyOf(mods);
        } catch (Exception e) {
            PatchRepository.info("Continuing without downloaded patches. " + e.getMessage());
            return List.of();
        }
    }
}

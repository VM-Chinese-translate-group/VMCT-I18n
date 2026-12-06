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

    static List<RuntimeMod.Patch> resolve(Path instance, Catalog.Target target, Map<String, String> displayNames) {
        try (var input = PatchBootstrap.class.getResourceAsStream("/vmct-catalog-public.der")) {
            if (input == null) throw new IOException("Catalog public key is missing");
            var publicKey = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(input.readAllBytes()));
            var repository = new PatchRepository(instance.resolve("vmct-i18n"), publicKey, new ReleaseDownloads(),
                    // Dedicated servers report downloads only in the startup log.
                    patch -> target.side() == Catalog.Side.CLIENT
                            ? DownloadProgress.Dialog.open(instance, patch.target() + " " + patch.targetVersion())
                            : DownloadProgress.NONE);
            return repository.resolve(target, LocalDate.now(), (patch, archive) ->
                    RuntimeMod.Patch.read(patch, displayNames.get(patch.target()), archive));
        } catch (Exception e) {
            PatchRepository.info("Continuing without downloaded patches. " + e.getMessage());
            return List.of();
        }
    }
}

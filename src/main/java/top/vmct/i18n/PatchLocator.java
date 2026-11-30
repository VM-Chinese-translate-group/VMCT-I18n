package top.vmct.i18n;

import java.io.IOException;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.spec.X509EncodedKeySpec;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.moddiscovery.AbstractJarFileDependencyLocator;
import net.minecraftforge.forgespi.locating.IDependencyLocator;
import net.minecraftforge.forgespi.locating.IModFile;

public final class PatchLocator extends AbstractJarFileDependencyLocator implements IDependencyLocator {
    @Override
    public String name() {
        return "VMCT i18n";
    }

    @Override
    public void initArguments(Map<String, ?> arguments) {}

    @Override
    public List<IModFile> scanMods(Iterable<IModFile> discovered) {
        var version = FMLLoader.versionInfo();
        if (!"1.20.1".equals(version.mcVersion()) || !"47.4.10".equals(version.forgeVersion())) return List.of();

        Map<String, String> installed = new HashMap<>();
        Map<String, Path> files = new HashMap<>();
        for (IModFile file : discovered) {
            if (file.getModFileInfo() == null) continue;
            for (var mod : file.getModInfos()) {
                installed.put(mod.getModId(), mod.getVersion().toString());
                files.put(mod.getModId(), file.getFilePath());
            }
        }
        if (installed.isEmpty()) return List.of();
        boolean client = FMLLoader.getDist() == Dist.CLIENT;
        var target = new Catalog.Target(version.mcVersion(), "forge", version.forgeVersion(),
                client ? Catalog.Side.CLIENT : Catalog.Side.SERVER, Map.copyOf(installed), files);
        Path instance = FMLPaths.GAMEDIR.get();
        try (var input = PatchLocator.class.getResourceAsStream("/vmct-catalog-public.der")) {
            if (input == null) throw new IOException("Catalog public key is missing");
            var publicKey = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(input.readAllBytes()));
            var repository = new PatchRepository(instance.resolve("vmct-i18n"), publicKey, new ReleaseDownloads(),
                    // Dedicated servers report downloads only in the startup log.
                    patch -> client ? DownloadProgress.Dialog.open(instance, patch.target() + " " + patch.targetVersion())
                            : DownloadProgress.NONE);
            return repository.resolve(target, LocalDate.now(), this::openPatch);
        } catch (Exception e) {
            PatchRepository.info("Continuing without downloaded patches. " + e.getMessage());
            return List.of();
        }
    }

    private IModFile openPatch(Path jar, Catalog.Patch patch) throws IOException {
        IModFile mod = createMod(jar).file();
        if (mod == null || mod.getModInfos().size() != 1
                || !patch.id().equals(mod.getModInfos().get(0).getModId())
                || !patch.patchVersion().equals(mod.getModInfos().get(0).getVersion().toString())) {
            throw new IOException("Unexpected Forge metadata in " + patch.filename());
        }
        return mod;
    }
}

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
        Map<String, String> displayNames = new HashMap<>();
        Map<String, Path> files = new HashMap<>();
        for (IModFile file : discovered) {
            if (file.getModFileInfo() == null) continue;
            for (var mod : file.getModInfos()) {
                installed.put(mod.getModId(), mod.getVersion().toString());
                displayNames.put(mod.getModId(), mod.getDisplayName());
                files.put(mod.getModId(), file.getFilePath());
            }
        }
        if (installed.isEmpty()) return List.of();
        boolean client = FMLLoader.getDist() == Dist.CLIENT;
        var target = new Catalog.Target(version.mcVersion(), "forge", version.forgeVersion(),
                client ? Catalog.Side.CLIENT : Catalog.Side.SERVER, Map.copyOf(installed), files);
        Path instance = FMLPaths.GAMEDIR.get();
        Path patchFolder = instance.resolve("vmct-i18n");
        List<RuntimeMod.Patch> patches = List.of();
        try (var input = PatchLocator.class.getResourceAsStream("/vmct-catalog-public.der")) {
            if (input == null) throw new IOException("Catalog public key is missing");
            var publicKey = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(input.readAllBytes()));
            var repository = new PatchRepository(patchFolder, publicKey, new ReleaseDownloads(),
                    // Dedicated servers report downloads only in the startup log.
                    patch -> client ? DownloadProgress.Dialog.open(instance, patch.target() + " " + patch.targetVersion())
                            : DownloadProgress.NONE);
            patches = repository.resolve(target, LocalDate.now(), (jar, patch, archive) ->
                    openPatch(jar, patch, archive, displayNames.get(patch.target())));
        } catch (Exception e) {
            PatchRepository.info("Continuing without downloaded patches. " + e.getMessage());
        }
        try {
            String versionName = PatchLocator.class.getPackage().getImplementationVersion();
            Path runtime = RuntimeMod.assemble(patchFolder.resolve("runtime"), versionName, patches);
            IModFile mod = createMod(runtime).file();
            if (mod != null) return List.of(mod);
            PatchRepository.info("Forge could not open the localization runtime.");
        } catch (IOException | RuntimeException e) {
            PatchRepository.info("Could not load the localization runtime. " + e.getMessage());
        }
        return List.of();
    }

    private RuntimeMod.Patch openPatch(Path jar, Catalog.Patch patch, byte[] archive, String displayName)
            throws IOException {
        IModFile mod = createMod(jar).file();
        if (mod == null || mod.getModInfos().size() != 1
                || !patch.id().equals(mod.getModInfos().get(0).getModId())
                || !patch.patchVersion().equals(mod.getModInfos().get(0).getVersion().toString())) {
            throw new IOException("Unexpected Forge metadata in " + patch.filename());
        }
        return RuntimeMod.Patch.read(patch, displayName, archive);
    }
}

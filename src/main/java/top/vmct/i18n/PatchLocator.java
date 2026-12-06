package top.vmct.i18n;

import java.io.IOException;
import java.nio.file.Path;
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
        List<RuntimeMod.Patch> patches = PatchBootstrap.resolve(instance, target, displayNames);
        try {
            Path runtime = RuntimeMod.assemble(instance.resolve("vmct-i18n/runtime"), PatchBootstrap.version(), patches, "forge");
            IModFile mod = createMod(runtime).file();
            if (mod != null) return List.of(mod);
            PatchRepository.info("Forge could not open the localization runtime.");
        } catch (IOException | RuntimeException e) {
            PatchRepository.info("Could not load the localization runtime. " + e.getMessage());
        }
        return List.of();
    }
}

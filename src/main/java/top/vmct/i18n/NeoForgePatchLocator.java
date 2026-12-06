package top.vmct.i18n;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.locating.IDependencyLocator;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFile;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;

public final class NeoForgePatchLocator implements IDependencyLocator {
    @Override
    public void scanMods(List<IModFile> discovered, IDiscoveryPipeline pipeline) {
        var version = FMLLoader.versionInfo();
        if (!"1.21.8".equals(version.mcVersion()) || !"21.8.2-beta".equals(version.neoForgeVersion())) return;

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
        if (installed.isEmpty()) return;

        Catalog.Side side = FMLLoader.getDist() == Dist.CLIENT ? Catalog.Side.CLIENT : Catalog.Side.SERVER;
        var target = new Catalog.Target(version.mcVersion(), "neoforge", version.neoForgeVersion(),
                side, Map.copyOf(installed), files);
        Path instance = FMLPaths.GAMEDIR.get();
        try {
            var patches = PatchBootstrap.resolve(instance, target, displayNames);
            Path runtime = RuntimeMod.assemble(instance.resolve("vmct-i18n/runtime"), PatchBootstrap.version(),
                    patches, target.loader());
            if (pipeline.addPath(runtime, ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.IGNORE).isEmpty()) {
                PatchRepository.info("NeoForge could not open the localization runtime.");
            }
        } catch (IOException | RuntimeException e) {
            PatchRepository.info("Could not load the localization runtime. " + e.getMessage());
        }
    }
}

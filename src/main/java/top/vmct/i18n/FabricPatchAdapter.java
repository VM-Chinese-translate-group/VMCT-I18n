package top.vmct.i18n;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.LanguageAdapterException;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModEnvironment;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.fabricmc.loader.impl.ModContainerImpl;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import net.fabricmc.loader.impl.metadata.LoaderModMetadata;

public final class FabricPatchAdapter implements LanguageAdapter {
    private static final String MOD_ID = "vmct_i18n";
    private static final String SUPPORTED_LOADER = "0.18.4";
    private static final String VANILLA_PACK_CONFIG = "vmct_i18n_fabric_vanilla_pack.mixins.json";

    // Fabric constructs language adapters after discovery and before reading Mixin configurations.
    public FabricPatchAdapter() {
        try {
            initialize(FabricLoader.getInstance());
        } catch (Exception | LinkageError error) {
            PatchRepository.info("Continuing without Fabric localization patches. " + error);
        }
    }

    private static void initialize(FabricLoader loader) throws Exception {
        String loaderVersion = version(loader, "fabricloader");
        if (!SUPPORTED_LOADER.equals(loaderVersion)) {
            PatchRepository.info("Fabric localization patches require Fabric Loader " + SUPPORTED_LOADER
                    + " (found " + loaderVersion + ").");
            return;
        }
        var installed = new HashMap<String, String>();
        var names = new HashMap<String, String>();
        var files = new HashMap<String, Path>();
        for (var mod : loader.getAllMods()) {
            var metadata = mod.getMetadata();
            String id = metadata.getId();
            installed.put(id, metadata.getVersion().getFriendlyString());
            names.put(id, metadata.getName());
            var origin = mod.getOrigin();
            if (origin.getKind() == ModOrigin.Kind.PATH && origin.getPaths().size() == 1) {
                files.put(id, origin.getPaths().get(0));
            }
        }
        var environment = loader.getEnvironmentType();
        String minecraftVersion = version(loader, "minecraft");
        var target = new Catalog.Target(minecraftVersion, "fabric", loaderVersion,
                environment == EnvType.CLIENT ? Catalog.Side.CLIENT : Catalog.Side.SERVER, installed, files);
        var patches = PatchBootstrap.resolve(loader.getGameDir(), target, names);
        var owner = (ModContainerImpl) loader.getModContainer(MOD_ID).orElseThrow();
        if (patches.isEmpty()) {
            updateDescription(owner, patches);
            return;
        }
        var launcher = FabricLauncherBase.getLauncher();
        var mixinConfigs = new HashSet<String>();
        mixinConfigs.add(VANILLA_PACK_CONFIG);
        for (var mod : loader.getAllMods()) {
            if (mod.getMetadata() instanceof LoaderModMetadata metadata) {
                mixinConfigs.addAll(metadata.getMixinConfigs(environment));
            }
        }
        var selected = new ArrayList<RuntimeMod.Patch>();
        for (var patch : patches.stream().sorted(Comparator.comparing(p -> p.metadata().target())).toList()) {
            var conflict = patch.resources().keySet().stream()
                    .filter(name -> !allowedEntry(name))
                    .findFirst();
            boolean conflictingConfig = patch.mixins().stream()
                    .anyMatch(mixinConfigs::contains);
            if (conflict.isPresent() || conflictingConfig) {
                PatchRepository.info("Skipping " + patch.metadata().target() + " Fabric patch with a reserved or conflicting entry"
                        + conflict.map(name -> " " + name).orElse("."));
                continue;
            }
            selected.add(patch);
        }
        if (selected.isEmpty()) {
            updateDescription(owner, selected);
            return;
        }
        var runtime = RuntimeMod.assembleBundle(loader.getGameDir().resolve("vmct-i18n/fabric-runtime"),
                PatchBootstrap.version(), selected, "fabric");
        boolean hasAssets = runtime.patches().stream().flatMap(patch -> patch.resources().keySet().stream())
                .anyMatch(name -> name.startsWith("assets/") || name.startsWith("data/"));
        boolean needsNativePack = hasAssets && !loader.isModLoaded("fabric-resource-loader-v1");
        boolean nativePack = needsNativePack && minecraftVersion.equals("1.21.11")
                && loader.getMappingResolver().getCurrentRuntimeNamespace().equals("intermediary");
        if (needsNativePack && !nativePack) {
            PatchRepository.info("Fabric localization resources need a supported vanilla pack adapter or Fabric Resource Loader.");
        }
        mount(owner, launcher, runtime, nativePack);
        for (var patch : runtime.patches()) {
            PatchRepository.info("Loaded Fabric localization patch " + patch.metadata().target()
                    + " " + patch.metadata().patchVersion());
        }
    }

    private static String version(FabricLoader loader, String id) {
        return loader.getModContainer(id).orElseThrow().getMetadata().getVersion().getFriendlyString();
    }

    private static boolean allowedEntry(String name) {
        return !name.equals("fabric.mod.json") && !name.equals(VANILLA_PACK_CONFIG);
    }

    private static void updateDescription(ModContainerImpl mod, List<RuntimeMod.Patch> patches)
            throws ReflectiveOperationException {
        var metadata = mod.getMetadata();
        var description = metadata.getClass().getDeclaredField("description");
        description.setAccessible(true);
        description.set(metadata, RuntimeMod.description(patches));
    }

    private static void mount(ModContainerImpl mod, FabricLauncher launcher, RuntimeMod.Assembly runtime,
                              boolean nativePack) throws Exception {
        // Fabric Loader 0.18.4 reads this metadata after adapter setup and uses the container's roots for mod resources.
        var rootsField = ModContainerImpl.class.getDeclaredField("roots");
        rootsField.setAccessible(true);
        var metadata = mod.getMetadata();
        var mixinsField = metadata.getClass().getDeclaredField("mixins");
        mixinsField.setAccessible(true);
        var descriptionField = metadata.getClass().getDeclaredField("description");
        descriptionField.setAccessible(true);
        Object oldDescription = descriptionField.get(metadata);
        var mixinClass = Class.forName(metadata.getClass().getName() + "$MixinEntry");
        var mixinEntry = mixinClass.getDeclaredConstructor(String.class, ModEnvironment.class);
        mixinEntry.setAccessible(true);
        var oldMixins = (Collection<?>) mixinsField.get(metadata);
        var mixins = new ArrayList<Object>(oldMixins);
        for (String config : runtime.mixins().stream().distinct().toList()) {
            mixins.add(mixinEntry.newInstance(config, ModEnvironment.UNIVERSAL));
        }
        if (nativePack) mixins.add(mixinEntry.newInstance(VANILLA_PACK_CONFIG, ModEnvironment.UNIVERSAL));

        var filesystem = FileSystems.newFileSystem(runtime.path());
        var oldRoots = mod.getRootPaths();
        var roots = new ArrayList<>(oldRoots);
        roots.add(filesystem.getPath("/"));
        try {
            rootsField.set(mod, List.copyOf(roots));
            mixinsField.set(metadata, List.copyOf(mixins));
            descriptionField.set(metadata, RuntimeMod.description(runtime.patches()));
            launcher.addToClassPath(runtime.path());
            if (nativePack) FabricVanillaResources.use(runtime.path());
        } catch (Exception | LinkageError error) {
            rootsField.set(mod, oldRoots);
            mixinsField.set(metadata, oldMixins);
            descriptionField.set(metadata, oldDescription);
            filesystem.close();
            throw error;
        }
    }

    @Override
    public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
        return LanguageAdapter.getDefault().create(mod, value, type);
    }
}

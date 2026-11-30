package top.vmct.i18n;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.TreeMap;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

final class RuntimeMod {
    private static final String MANIFEST = "META-INF/MANIFEST.MF";
    private static final String LOGO = "vmct-i18n-logo.png";

    private RuntimeMod() {}

    record Patch(Catalog.Patch metadata, String displayName, String author, List<String> mixins,
                 Map<String, byte[]> resources) {
        static Patch read(Catalog.Patch metadata, String displayName, byte[] archive) throws IOException {
            Map<String, byte[]> resources = new TreeMap<>();
            Properties descriptor = null;
            try (var input = new ZipInputStream(new ByteArrayInputStream(archive))) {
                ZipEntry entry;
                while ((entry = input.getNextEntry()) != null) {
                    String name = entry.getName();
                    if (name.equals("patch.properties")) {
                        if (descriptor != null) throw new IOException("Duplicate patch descriptor");
                        descriptor = new Properties();
                        descriptor.load(new InputStreamReader(input, StandardCharsets.UTF_8));
                    } else if (name.startsWith("META-INF/") || name.equals("pack.mcmeta") || name.equals(LOGO)
                            || name.equals("LICENSE")) {
                        throw new IOException("Reserved runtime entry " + name);
                    } else if (!entry.isDirectory() && !name.equals("compatibility.json")) {
                        if (name.contains("\\") || Arrays.stream(name.split("/", -1))
                                .anyMatch(part -> part.isEmpty() || part.equals(".") || part.equals(".."))) {
                            throw new IOException("Invalid patch entry " + name);
                        }
                        if (resources.putIfAbsent(name, input.readAllBytes()) != null) {
                            throw new IOException("Duplicate patch entry " + name);
                        }
                    }
                }
            }
            // Dedicated ZIP packages describe their identity independently of Forge mod metadata.
            if (descriptor == null || !"1".equals(descriptor.getProperty("format"))
                    || !metadata.target().equals(descriptor.getProperty("target"))
                    || !metadata.id().equals(descriptor.getProperty("id"))
                    || !metadata.patchVersion().equals(descriptor.getProperty("patchVersion"))) {
                throw new IOException("Patch descriptor does not match the signed catalog: " + metadata.filename());
            }
            if (resources.isEmpty()) throw new IOException("Empty patch package");
            String declared = descriptor.getProperty("mixins", "");
            List<String> mixins = declared.isEmpty() ? List.of()
                    : Arrays.stream(declared.split(",", -1)).map(String::strip).toList();
            for (String mixin : mixins) {
                if (!mixin.endsWith(".json") || !resources.containsKey(mixin)) {
                    throw new IOException("Missing patch Mixin configuration " + mixin);
                }
            }
            return new Patch(metadata, displayName, descriptor.getProperty("author", "").strip(), mixins, resources);
        }

        String detail() {
            String target = metadata.target();
            String name = displayName == null || displayName.isBlank() ? target : displayName
                    .replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]", " ").strip();
            // Display the author declared by this patch ZIP.
            String credit = author.isEmpty() ? "" : " By " + author;
            return "- " + name + " " + metadata.targetVersion() + " (patch " + metadata.patchVersion() + ")" + credit;
        }
    }

    // Register only the English-named VMCT mod and list the patches included in this launch in its details.
    // After validating the current JAR, remove older generated runtimes that no running instance is using.
    static Path assemble(Path directory, String version, List<Patch> patches) throws IOException {
        var included = new ArrayList<Patch>();
        var resources = new LinkedHashMap<String, byte[]>();
        var mixins = new ArrayList<String>();
        for (Patch patch : patches.stream().sorted(Comparator.comparing(p -> p.metadata.target())).toList()) {
            String conflict = patch.resources.keySet().stream().filter(resources::containsKey).findFirst().orElse(null);
            if (conflict != null) {
                PatchRepository.info("Skipping " + patch.metadata.target() + " patch with conflicting entry " + conflict);
                continue;
            }
            resources.putAll(patch.resources);
            mixins.addAll(patch.mixins);
            included.add(patch);
        }

        byte[] bytes = archive(version, included, resources, mixins);
        Files.createDirectories(directory);
        Path runtime = directory.resolve("vmct-i18n-runtime-" + digest(bytes) + ".jar");
        RuntimeCache cache = RuntimeCache.retain(runtime);
        if (!matches(runtime, bytes)) {
            try {
                PatchRepository.write(runtime, bytes);
            } catch (IOException e) {
                // Another instance can assemble the same runtime before this write finishes.
                if (!matches(runtime, bytes)) throw e;
            }
        }
        cache.prune(runtime);
        return runtime;
    }

    private static byte[] archive(String version, List<Patch> included, Map<String, byte[]> resources,
                                  List<String> mixins) throws IOException {
        var manifest = new Manifest();
        var attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("Automatic-Module-Name", "top.vmct.i18n.runtime");
        if (!mixins.isEmpty()) attributes.putValue("MixinConfigs", String.join(",", mixins));

        var data = new ByteArrayOutputStream();
        try (var jar = new ZipOutputStream(data);
             var logo = Objects.requireNonNull(RuntimeMod.class.getResourceAsStream("/" + LOGO));
             var license = Objects.requireNonNull(RuntimeMod.class.getResourceAsStream("/LICENSE"))) {
            jar.putNextEntry(entry(MANIFEST));
            manifest.write(jar);
            jar.closeEntry();
            write(jar, "META-INF/mods.toml", modInfo(version, included).getBytes(StandardCharsets.UTF_8));
            write(jar, "pack.mcmeta", """
                    {"pack":{"pack_format":15,"description":"VMCT Localization Patches"}}
                    """.getBytes(StandardCharsets.UTF_8));
            write(jar, LOGO, logo.readAllBytes());
            write(jar, "LICENSE", license.readAllBytes());
            for (var resource : resources.entrySet()) write(jar, resource.getKey(), resource.getValue());
        }
        return data.toByteArray();
    }

    private static String modInfo(String version, List<Patch> patches) {
        String description = "Adds localization support to Minecraft mods.\n\nLoaded patches\n";
        description += patches.isEmpty() ? "No compatible patches loaded."
                : String.join("\n", patches.stream().map(Patch::detail).toList());
        return """
                modLoader = "lowcodefml"
                loaderVersion = "[47,48)"
                license = "MIT"

                [[mods]]
                modId = "vmct_i18n"
                version = "%s"
                displayName = "VMCT Localization Patches"
                # Credit Maxing first and the VM translation group second for the entry mod.
                authors = "Maxing, VM汉化组"
                displayURL = "https://www.vmct.top"
                # Use the VM translation group's shared badge for the banner and Catalogue list icon.
                logoFile = "vmct-i18n-logo.png"
                logoBlur = false
                displayTest = "IGNORE_ALL_VERSION"
                description = "%s"

                [modproperties.vmct_i18n]
                catalogueImageIcon = "vmct-i18n-logo.png"
                """.formatted(version, description.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n"));
    }

    private static ZipEntry entry(String name) {
        var entry = new ZipEntry(name);
        entry.setTimeLocal(LocalDateTime.of(2020, 1, 1, 0, 0));
        return entry;
    }

    private static void write(ZipOutputStream jar, String name, byte[] bytes) throws IOException {
        jar.putNextEntry(entry(name));
        jar.write(bytes);
        jar.closeEntry();
    }

    private static boolean matches(Path runtime, byte[] bytes) throws IOException {
        return Files.isRegularFile(runtime) && Files.size(runtime) == bytes.length
                && Arrays.equals(Files.readAllBytes(runtime), bytes);
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}

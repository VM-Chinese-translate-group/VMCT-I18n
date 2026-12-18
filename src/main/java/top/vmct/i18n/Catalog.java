package top.vmct.i18n;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

record Catalog(long sequence, List<Patch> patches) {
    static final int MAX_CATALOG_BYTES = 256 * 1024;
    static final int MAX_PATCH_BYTES = 16 * 1024 * 1024;
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.+-]{0,127}");
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z][a-z0-9_]{1,63}");
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    enum Distribution { RUNTIME, RESOURCE, EARLY }

    enum Side { CLIENT, SERVER, BOTH }

    record Patch(String target, String targetVersion, String minecraft, String loader, String loaderVersion, Side side,
                 String id, String patchVersion, String digest, int bytes, String targetDigest, Distribution distribution) {
        // Include the target and patch version in the downloaded filename.
        String filename() {
            return "vmct-i18n-" + target + "-" + patchVersion + "-" + digest.substring(0, 12) + ".zip";
        }
    }

    record Target(String minecraft, String loader, String loaderVersion, Side side, Map<String, String> installed,
                  Map<String, Path> modFiles) {}

    List<Patch> matching(Target g) {
        // Several builds can report the same mod version. Read each candidate JAR only once.
        Map<String,String> digests = new HashMap<>();
        return patches.stream()
                .filter(p -> p.minecraft.equals(g.minecraft) && p.loader.equals(g.loader)
                        && p.loaderVersion.equals(g.loaderVersion))
                .filter(p -> p.side == Side.BOTH || p.side == g.side)
                .filter(p -> p.targetVersion.equals(g.installed.get(p.target)))
                .filter(p -> p.targetDigest.isEmpty() || p.targetDigest.equals(
                        digests.computeIfAbsent(p.target, id -> targetDigest(g.modFiles.get(id)))))
                .toList();
    }

    private static String targetDigest(Path source) {
        if (source == null || !Files.isRegularFile(source)) return "";
        try (var input = Files.newInputStream(source)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[32 * 1024];
            int length;
            while ((length = input.read(buffer)) != -1) digest.update(buffer, 0, length);
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | GeneralSecurityException e) {
            return "";
        }
    }

    static Catalog verify(byte[] envelope, PublicKey key) throws IOException {
        try {
            String[] lines = new String(envelope, StandardCharsets.US_ASCII).strip().split("\\R");
            if (lines.length != 2 || envelope.length > MAX_CATALOG_BYTES) throw new IOException("Invalid catalog envelope");
            byte[] payload = Base64.getDecoder().decode(lines[0]);
            byte[] detached = Base64.getDecoder().decode(lines[1]);
            Signature signature = Signature.getInstance("Ed25519");
            signature.initVerify(key);
            signature.update(payload);
            if (!signature.verify(detached)) throw new IOException("Invalid catalog signature");

            Properties properties = new Properties();
            properties.load(new ByteArrayInputStream(payload));
            if (!"2".equals(properties.getProperty("format"))) throw new IOException("Unsupported catalog format");
            long sequence = Long.parseLong(properties.getProperty("sequence", ""));
            int count = Integer.parseInt(properties.getProperty("count", ""));
            int variants = Integer.parseInt(properties.getProperty("variantCount", "0"));
            if (sequence < 1 || count < 0 || count > 256 || variants < 0 || variants > 256 - count)
                throw new IOException("Invalid catalog fields");
            var patches = new ArrayList<Patch>();
            var combinations = new HashMap<List<String>, Set<String>>();
            for (int i = 0; i < count + variants; ++i) {
                String prefix = "patch." + i + ".";
                String target = read(properties, prefix + "target", IDENTIFIER);
                // Format 2 catalogs issued before distribution was signed omitted this field.
                String kind = properties.getProperty(prefix + "distribution",
                        target.equals("super_early") ? "early" : "runtime");
                Patch patch = new Patch(
                        target,
                        read(properties, prefix + "targetVersion", TOKEN),
                        read(properties, prefix + "minecraft", TOKEN),
                        read(properties, prefix + "loader", TOKEN),
                        // Catalog format 2 uses the forge field for the selected loader's version.
                        read(properties, prefix + "forge", TOKEN),
                        Side.valueOf(read(properties, prefix + "side", TOKEN)),
                        read(properties, prefix + "id", IDENTIFIER),
                        read(properties, prefix + "patchVersion", TOKEN),
                        read(properties, prefix + "sha256", DIGEST),
                        Integer.parseInt(read(properties, prefix + "bytes", TOKEN)),
                        properties.containsKey(prefix + "targetSha256") ? read(properties, prefix + "targetSha256", DIGEST) : "",
                        Distribution.valueOf(kind.toUpperCase(java.util.Locale.ROOT))
                );
                if ((patch.distribution == Distribution.EARLY) != target.equals("super_early")
                        || (patch.distribution == Distribution.EARLY && (patch.side != Side.CLIENT || patch.targetDigest.isEmpty()))) {
                    throw new IOException("Invalid early patch declaration");
                }
                if (patch.bytes <= 0 || patch.bytes > MAX_PATCH_BYTES || patch.id.equals(patch.target)) {
                    throw new IOException("Invalid patch entry " + i);
                }
                for (Side s : patch.side == Side.BOTH ? Set.of(Side.CLIENT, Side.SERVER) : Set.of(patch.side)) {
                    var keyFields = List.of(patch.target, patch.targetVersion, patch.minecraft,
                            patch.loader, patch.loaderVersion, s.name());
                    var hashes = combinations.computeIfAbsent(keyFields, ignored -> new HashSet<>());
                    if ((!hashes.isEmpty() && (patch.targetDigest.isEmpty() || hashes.contains("")))
                            || !hashes.add(patch.targetDigest)) {
                        throw new IOException("Overlapping compatibility entries");
                    }
                }
                patches.add(patch);
            }
            return new Catalog(sequence, List.copyOf(patches));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IOException("Cannot verify signed catalog", e);
        }
    }

    private static String read(Properties p, String key, Pattern allowed) throws IOException {
        String value = p.getProperty(key, "");
        if (!allowed.matcher(value).matches()) throw new IOException("Invalid catalog field " + key);
        return value;
    }
}

package top.vmct.i18n;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

final class CacheSmoke {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    private static final byte[] PATCH = "checked patch bytes".getBytes(StandardCharsets.UTF_8);

    public static void main(String[] args) throws Exception {
        Path work = Path.of(args[0]);
        KeyPair key = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(PATCH));
        byte[] signed = catalog(key, digest);
        List<String> calls = new ArrayList<>();
        int[] progressWindows = {0};
        PatchRepository repository = new PatchRepository(work, key.getPublic(), (github, name, limit, exact, progress) -> {
            calls.add((github ? "github/" : "esa/") + name);
            if (name.equals("catalog.signed")) {
                if (!github) throw new IOException("ESA unavailable");
                return signed;
            }
            if (!github) return new byte[PATCH.length];
            progress.transfer(PATCH.length, PATCH.length);
            return PATCH;
        }, patch -> {
            ++progressWindows[0];
            return DownloadProgress.NONE;
        });
        Map<String, String> mods = Map.of("example", "2.0");
        var client = new Catalog.Target("1.20.1", "forge", "47.4.10", Catalog.Side.CLIENT, mods, Map.of());
        var server = new Catalog.Target("1.20.1", "forge", "47.4.10", Catalog.Side.SERVER, mods, Map.of());
        PatchRepository.OpenPatch<Path> useJar = (patch, bytes) -> {
            require(java.util.Arrays.equals(bytes, PATCH), "verified archive passed to runtime");
            return work.resolve(patch.filename());
        };
        String filename = "vmct-i18n-example-1.0.0-" + digest.substring(0, 12) + ".zip";

        require(repository.resolve(client, DAY, useJar).equals(List.of(work.resolve(filename))), "cold load");
        require(calls.equals(List.of("esa/catalog.signed", "github/catalog.signed", "esa/" + filename,
                "github/" + filename)), "ESA failure and corrupt artifact fall back to GitHub");
        require(progressWindows[0] == 1, "popup only for artifact transfer");
        calls.clear();

        require(repository.resolve(client, DAY, useJar).size() == 1 && calls.isEmpty(), "same-day reusable cache");
        require(repository.resolve(client, DAY.plusDays(1), useJar).size() == 1, "daily refresh");
        require(calls.equals(List.of("esa/catalog.signed", "github/catalog.signed")) && progressWindows[0] == 1,
                "new day checks metadata without a second window");
        require(repository.resolve(server, DAY.plusDays(1), useJar).isEmpty(), "client patch excluded on server");
        require(progressWindows[0] == 1, "server never opened window");

        Files.write(work.resolve(filename), new byte[PATCH.length]);
        calls.clear();
        require(repository.resolve(client, DAY.plusDays(1), useJar).size() == 1, "same-day repair of damaged cache");
        require(calls.equals(List.of("esa/" + filename, "github/" + filename)),
                "corruption is repaired without rechecking today's catalog");
        var next = new Catalog.Target("1.20.1", "forge", "47.4.10", Catalog.Side.CLIENT,
                Map.of("example", "2.1"), Map.of());
        var unknown = new Catalog.Target("1.20.1", "forge", "47.4.10", Catalog.Side.CLIENT,
                Map.of("example", "2.2"), Map.of());
        calls.clear();
        require(repository.resolve(next, DAY.plusDays(1), useJar).size() == 1 && calls.isEmpty(),
                "second supported version reuses the verified ZIP");
        require(repository.resolve(unknown, DAY.plusDays(1), useJar).isEmpty() && calls.isEmpty(),
                "unlisted version never inherits a series match");
        require(Catalog.verify(signed, key.getPublic()).matching(next).get(0).distribution()
                == Catalog.Distribution.RESOURCE, "signed resource distribution");
        checkVariants(work, key, digest);
        System.out.println("VMCT cache acceptance passed");
    }

    private static void checkVariants(Path work, KeyPair key, String digest) throws Exception {
        Path jar = work.resolve("renamed.jar");
        var game = new Catalog.Target("1.20.1", "forge", "47.4.10", Catalog.Side.CLIENT,
                Map.of("example", "2.0"), Map.of("example", jar));
        var sha = MessageDigest.getInstance("SHA-256");
        String first = HexFormat.of().formatHex(sha.digest(new byte[]{1}));
        String second = HexFormat.of().formatHex(sha.digest(new byte[]{2}));
        var verified = Catalog.verify(catalog(key, digest, first, second), key.getPublic());
        for (byte b : new byte[]{1, 2, 3}) {
            Files.write(jar, new byte[]{b});
            var matches = verified.matching(game);
            if (b == 3) require(matches.isEmpty(), "unknown digest");
            else require(matches.size() == 1 && matches.get(0).patchVersion().equals("1.0." + (b-1)),
                    "select exact build " + b);
        }
        for (String[] pair : List.of(new String[]{first, first}, new String[]{"", second}, new String[]{first, ""})) {
            try {
                Catalog.verify(catalog(key, digest, pair), key.getPublic());
                throw new AssertionError("ambiguous entry accepted");
            } catch (java.io.IOException expected) {
                require(expected.getMessage().contains("Overlapping"), "reject ambiguous digest");
            }
        }
    }

    private static byte[] catalog(KeyPair keys, String digest, String... hashes) throws Exception {
        String row = """
                patch.0.target=example
                patch.0.targetVersion=2.0
                patch.0.minecraft=1.20.1
                patch.0.loader=forge
                patch.0.forge=47.4.10
                patch.0.side=CLIENT
                patch.0.id=vmct_test
                patch.0.patchVersion=1.0.0
                patch.0.sha256=%s
                patch.0.bytes=%d
                patch.0.distribution=resource
                """.formatted(digest, PATCH.length);
        String payload;
        if (hashes.length == 0) {
            payload = "format=2\nsequence=1\ncount=2\n" + row
                    + row.replace("patch.0.", "patch.1.").replace("targetVersion=2.0", "targetVersion=2.1");
        } else {
            payload = "format=2\nsequence=1\ncount=1\nvariantCount=1\n" + row
                    + row.replace("patch.0.", "patch.1.").replace("patchVersion=1.0.0", "patchVersion=1.0.1");
            for (int i=0; i<hashes.length; i++)
                if (!hashes[i].isEmpty()) payload += "patch." + i + ".targetSha256=" + hashes[i] + "\n";
        }
        byte[] body = payload.getBytes(StandardCharsets.US_ASCII);
        Signature sign = Signature.getInstance("Ed25519");
        sign.initSign(keys.getPrivate());
        sign.update(body);
        var base64 = Base64.getEncoder();
        return (base64.encodeToString(body) + "\n" + base64.encodeToString(sign.sign()) + "\n")
                .getBytes(StandardCharsets.US_ASCII);
    }

    private static void require(boolean condition, String scenario) {
        if (!condition) throw new AssertionError(scenario);
    }
}

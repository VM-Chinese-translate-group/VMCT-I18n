package top.vmct.i18n;

import java.nio.file.*;
import java.util.Map;

public class EarlySmoke {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]).toAbsolutePath();
        var game = new Catalog.Target("1.20.1","forge","47.4.10",Catalog.Side.CLIENT, Map.of(), Map.of());
        var early = EarlyUpdate.find(root, game);
        if (early == null) throw new AssertionError("No early mod");
        var mods = PatchBootstrap.resolve(root, game, Map.of());
        if (mods.size() != Integer.parseInt(args[1])) throw new AssertionError(mods);
        if (!EarlySwap.hash(early.target()).equals(early.currentHash())) throw new AssertionError("Premature swap");
        if (args.length > 2 && args[2].equals("change"))
            Files.writeString(early.target(), "changed", StandardOpenOption.APPEND);
    }
}

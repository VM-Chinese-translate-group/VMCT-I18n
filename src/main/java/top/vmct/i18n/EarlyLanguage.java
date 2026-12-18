package top.vmct.i18n;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;

final class EarlyLanguage {
    private static final Pattern LANGUAGE_CODE = Pattern.compile("[a-z]{2,3}(?:_[a-z0-9]{2,8})*");

    static String requestedLanguage(Path instance) {
        try (var lines = Files.lines(instance.resolve("options.txt"), StandardCharsets.UTF_8)) {
            String selected = lines.filter(line -> line.startsWith("lang:"))
                    .map(line -> line.substring(5).strip().toLowerCase(Locale.ROOT))
                    .filter(code -> LANGUAGE_CODE.matcher(code).matches())
                    .findFirst().orElse(null);
            if (selected != null) return selected;
        } catch (IOException ignored) {
            // A fresh instance may not have written options.txt yet.
        }
        Locale system = Locale.getDefault();
        String code = (system.getLanguage() + "_" + system.getCountry()).toLowerCase(Locale.ROOT);
        return LANGUAGE_CODE.matcher(code).matches() ? code : "en_us";
    }
}

package top.vmct.i18n;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Pattern;

final class EarlyTexts {
    private static final Pattern LANGUAGE_CODE = Pattern.compile("[a-z]{2,3}(?:_[a-z0-9]{2,8})*");
    private final String language;
    private final Properties entries;

    EarlyTexts(Path instance) throws IOException {
        String requested = requestedLanguage(instance);
        entries = new Properties();
        if (!load("en_us")) throw new IOException("English bootstrap catalog is missing");
        language = !requested.equals("en_us") && load(requested) ? requested : "en_us";

    }

    private static String requestedLanguage(Path instance) {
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

    private boolean load(String locale) throws IOException {
        try (var stream = EarlyTexts.class.getResourceAsStream("/top/vmct/i18n/lang/" + locale + ".properties")) {
            if (stream == null) return false;
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                entries.load(reader);
            }
            return true;
        }
    }

    String get(String key, Object... arguments) {
        String pattern = entries.getProperty(key, key);
        return new MessageFormat(pattern, Locale.forLanguageTag(language.replace('_', '-'))).format(arguments);
    }
}

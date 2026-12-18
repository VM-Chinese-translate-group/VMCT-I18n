package top.vmct.i18n;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Properties;

final class EarlyTexts {
    private final String language;
    private final Properties entries;

    EarlyTexts(Path instance) throws IOException {
        String requested = EarlyLanguage.requestedLanguage(instance);
        entries = new Properties();
        if (!load("en_us")) throw new IOException("English bootstrap catalog is missing");
        language = !requested.equals("en_us") && load(requested) ? requested : "en_us";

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

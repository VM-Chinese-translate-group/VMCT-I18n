package top.vmct.i18n;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Set;

final class ReleaseDownloads implements PatchRepository.Downloads {
    private static final Set<String> REDIRECT_HOSTS = Set.of(
            "files.vmct.top", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com");
    private static final URI ESA = URI.create("https://files.vmct.top/vmct-i18n/");
    private static final URI GITHUB = URI.create(
            "https://github.com/VM-Chinese-translate-group/VMCT-I18n-Metadata/releases/download/data/");

    @Override
    public byte[] read(boolean github, String name, int maximum, int exact, DownloadProgress observer) throws IOException {
        URI uri = (github ? GITHUB : ESA).resolve(name);
        long deadline = System.nanoTime() + 12_000_000_000L;
        for (int redirects = 0; redirects <= 4; ++redirects) {
            if (!"https".equals(uri.getScheme()) || uri.getUserInfo() != null || !REDIRECT_HOSTS.contains(uri.getHost())) {
                throw new IOException("Untrusted download redirect");
            }
            var connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(3500);
            connection.setRequestProperty("Accept", "application/octet-stream");
            connection.setRequestProperty("User-Agent", "VMCT-I18n/1");
            if (name.equals("catalog.signed")) connection.setRequestProperty("Cache-Control", "no-cache");
            try {
                int response = connection.getResponseCode();
                if (response == 301 || response == 302 || response == 303 || response == 307 || response == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("Missing redirect destination");
                    try {
                        uri = uri.resolve(location);
                    } catch (IllegalArgumentException invalid) {
                        throw new IOException("Invalid download redirect", invalid);
                    }
                    continue;
                }
                if (response != 200) throw new IOException("HTTP " + response + " at " + uri.getHost());
                long length = connection.getContentLengthLong();
                if (length > maximum || (exact > 0 && length >= 0 && length != exact)) {
                    throw new IOException("Invalid response size");
                }
                var result = new ByteArrayOutputStream(length > 0 ? (int) length : 8192);
                try (var input = connection.getInputStream()) {
                    byte[] buffer = new byte[32 * 1024];
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        if (result.size() + read > maximum || System.nanoTime() > deadline) {
                            throw new IOException("Download limit exceeded");
                        }
                        result.write(buffer, 0, read);
                        if (exact > 0) observer.transfer(result.size(), exact);
                    }
                }
                return result.toByteArray();
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many download redirects");
    }
}

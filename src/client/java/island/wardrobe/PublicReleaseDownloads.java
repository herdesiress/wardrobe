package island.wardrobe;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import javax.net.ssl.HttpsURLConnection;

final class PublicReleaseDownloads {
    private static final Set<String> HOSTS = Set.of("api.github.com", "github.com",
            "release-assets.githubusercontent.com", "objects.githubusercontent.com");

    private PublicReleaseDownloads() {}

    static String json(URI uri) throws IOException {
        var result = new ByteArrayOutputStream();
        if (!copy(uri, result, 256 * 1024, "application/vnd.github+json", 20)) return null;
        return result.toString(StandardCharsets.UTF_8);
    }

    static void download(URI uri, Path destination, long size) throws IOException {
        try (var output = Files.newOutputStream(destination)) {
            if (!copy(uri, output, size, "application/octet-stream", 90)) {
                throw new IOException("GitHub release asset unavailable");
            }
        }
    }

    private static boolean copy(URI address, OutputStream destination, long limit, String accept, int seconds)
            throws IOException {
        long end = System.nanoTime() + java.time.Duration.ofSeconds(seconds).toNanos();
        for (int redirect = 0; redirect <= 4; redirect++) {
            if (!"https".equals(address.getScheme()) || address.getHost() == null || !HOSTS.contains(address.getHost())
                    || address.getUserInfo() != null || (address.getPort() != -1 && address.getPort() != 443)) {
                throw new IOException("Release URL is outside GitHub's allowed HTTPS hosts");
            }
            var request = (HttpsURLConnection) address.toURL().openConnection();
            request.setConnectTimeout(8_000);
            request.setReadTimeout(12_000);
            request.setInstanceFollowRedirects(false);
            request.setRequestProperty("User-Agent", "Island-Wardrobe-Updater");
            request.setRequestProperty("Accept", accept);
            try {
                int code = request.getResponseCode();
                if (code == 404) return false;
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String next = request.getHeaderField("Location");
                    if (next == null || System.nanoTime() >= end) throw new IOException("Invalid GitHub redirect");
                    address = address.resolve(next);
                    continue;
                }
                if (code != 200 || request.getContentLengthLong() > limit) {
                    throw new IOException("GitHub returned an invalid release response (" + code + ")");
                }
                try (InputStream input = request.getInputStream()) {
                    byte[] buffer = new byte[16 * 1024];
                    long written = 0;
                    for (int count; (count = input.read(buffer)) >= 0;) {
                        if (System.nanoTime() >= end || (written += count) > limit) {
                            throw new IOException("GitHub release response exceeded its download limit");
                        }
                        destination.write(buffer, 0, count);
                    }
                }
                return true;
            } finally {
                request.disconnect();
            }
        }
        throw new IOException("Too many GitHub redirects");
    }

    static String sha256(Path file) throws IOException {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (var input = new DigestInputStream(Files.newInputStream(file), digest)) {
                input.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}

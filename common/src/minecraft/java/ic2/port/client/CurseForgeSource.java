package ic2.port.client;

import com.google.gson.JsonParser;
import ic2.port.assets.LegacyAssets;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;

/** The key belongs to the local integration. Never persist, log or forward it to a redirect. */
public final class CurseForgeSource {
    public static final URI PAGE = URI.create("https://www.curseforge.com/minecraft/mc-mods/industrial-craft/files/3838713");
    private static final URI API = URI.create("https://api.curseforge.com/v1/mods/242638/files/3838713/download-url");
    private static final Set<String> HOSTS = Set.of("edge.forgecdn.net", "media.forgecdn.net", "mediafilez.forgecdn.net");
    private static final String PATH = "/files/3838/713/" + LegacyAssets.FILENAME;

    private CurseForgeSource() {}

    public static LegacyAssets.Download configured() {
        String key = System.getenv("IC2_CURSEFORGE_API_KEY");
        return key == null || key.isBlank() ? null : () -> download(key);
    }

    private static byte[] download(String key) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
        // A missing download-url (including an author opt-out) always means manual installation.
        HttpsURLConnection api = open(API, key);
        URI file;
        try {
            if (api.getResponseCode() != 200) throw new IOException("CurseForge API unavailable");
            String json = new String(read(api, 8192, deadline), StandardCharsets.UTF_8);
            file = URI.create(JsonParser.parseString(json).getAsJsonObject().get("data").getAsString());
        } finally {
            api.disconnect();
        }
        for (int step = 0; step < 3; step++) {
            if (!permitted(file)) throw new IOException("Unexpected IC2 download location");
            var cdn = open(file, step == 0 && "edge.forgecdn.net".equals(file.getHost()) ? key : null);
            try {
                int status = cdn.getResponseCode();
                if (status == 200) return read(cdn, LegacyAssets.LENGTH, deadline);
                String redirect = cdn.getHeaderField("Location");
                if (redirect == null || !Set.of(301, 302, 303, 307, 308).contains(status))
                    throw new IOException("IC2 download unavailable");
                file = file.resolve(redirect);
            } finally {
                cdn.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static boolean permitted(URI url) {
        return "https".equals(url.getScheme()) && url.getUserInfo() == null && url.getPort() == -1
                && url.getHost() != null && HOSTS.contains(url.getHost()) && PATH.equals(url.getRawPath());
    }

    private static HttpsURLConnection open(URI url, String key) throws IOException {
        var connection = (HttpsURLConnection) url.toURL().openConnection();
        connection.setUseCaches(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(6000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "IC2-Resource-Import/26.4");
        if (key != null) connection.setRequestProperty("x-api-key", key);
        return connection;
    }

    private static byte[] read(HttpsURLConnection connection, int limit, long deadline) throws IOException {
        if (connection.getContentLengthLong() > limit) throw new IOException("Oversized response");
        try (InputStream in = connection.getInputStream()) {
            byte[] data = new byte[limit + 1];
            int offset = 0;
            while (offset < data.length) {
                if (System.nanoTime() >= deadline) throw new IOException("Download timed out");
                int count = in.read(data, offset, data.length - offset);
                if (count < 0) return java.util.Arrays.copyOf(data, offset);
                offset += count;
            }
            throw new IOException("Oversized response");
        }
    }
}

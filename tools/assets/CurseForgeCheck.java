package ic2.port.client;

import ic2.port.assets.LegacyAssets;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.Certificate;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Queue;
import javax.net.ssl.HttpsURLConnection;

import static ic2.port.assets.LegacyAssets.Result.*;

/** Run only as a standalone JVM. All HTTPS requests get local, predetermined responses. */
public final class CurseForgeCheck {
    private static final String API = "https://api.curseforge.com/v1/mods/242638/files/3838713/download-url";
    private static final String EDGE = "https://edge.forgecdn.net/files/3838/713/" + LegacyAssets.FILENAME;
    private static final String CDN = EDGE.replace("edge.", "mediafilez.") + "?example=1";
    private static final Queue<Reply> replies = new ArrayDeque<>();

    private record Reply(String url, int status, String redirect, byte[] body) {}
    private static void check(boolean pass, String issue) {
        if (!pass) throw new AssertionError(issue);
    }
    private static void metadata(String address) {
        replies.add(new Reply(API, 200, null, ("{\"data\":\"" + address + "\"}").getBytes()));
    }
    private static final class Local extends HttpsURLConnection {
        private final Reply reply;
        Local(URL url) {
            super(url);
            reply = replies.poll();
            check(reply != null && reply.url.equals(url.toString()), "unexpected request");
        }
        @Override public int getResponseCode() throws IOException {
            boolean authorized = reply.url.equals(API) || reply.url.equals(EDGE);
            check(authorized ? "fixture".equals(getRequestProperty("x-api-key"))
                    : getRequestProperty("x-api-key") == null, "key scope");
            check(!getInstanceFollowRedirects() && !getUseCaches(), "redirect or cache");
            check(getConnectTimeout() > 0 && getReadTimeout() > 0, "timeouts");
            if (reply.status == -1) throw new SocketTimeoutException("offline");
            return reply.status;
        }
        @Override public String getHeaderField(String name) { return "Location".equals(name) ? reply.redirect : null; }
        @Override public long getContentLengthLong() { return reply.body.length; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(reply.body); }
        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() {}
        @Override public String getCipherSuite() { return null; }
        @Override public Certificate[] getLocalCertificates() { return null; }
        @Override public Certificate[] getServerCertificates() { return null; }
    }

    public static void main(String[] args) throws Exception {
        check("fixture".equals(System.getenv("IC2_CURSEFORGE_API_KEY")), "expected offline fixture");
        URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new URLStreamHandler() {
            protected URLConnection openConnection(URL url) { return new Local(url); }
        } : null);
        var original = Files.readAllBytes(Path.of(args[0]));
        var home = Files.createTempDirectory(Path.of(args[1]), "cf-stub-");
        var importer = new LegacyAssets(home);
        var source = CurseForgeSource.configured();
        for (int status : new int[]{401, 403, 404, 429, 503, -1}) {
            replies.add(new Reply(API, status, null, new byte[0]));
            check(importer.prepare(source) == UNAVAILABLE && replies.isEmpty(), "API error " + status);
        }
        for (String body : new String[]{"{}", "{\"data\":null}", "not json"}) {
            replies.add(new Reply(API, 200, null, body.getBytes()));
            check(importer.prepare(source) == UNAVAILABLE && replies.isEmpty(), "unavailable URL");
        }
        for (String url : new String[]{"https://example.invalid/other.jar", EDGE.replace("https:", "http:"),
                EDGE.replace("3838/713", "3838/999")}) {
            metadata(url);
            check(importer.prepare(source) == UNAVAILABLE && replies.isEmpty(), "unexpected download URL");
        }
        metadata(EDGE);
        replies.add(new Reply(EDGE, 302, "https://example.invalid/other.jar", new byte[0]));
        check(importer.prepare(source) == UNAVAILABLE && replies.isEmpty(), "unexpected redirect");
        metadata(EDGE);
        replies.add(new Reply(EDGE, 200, null, Arrays.copyOf(original, original.length + 1)));
        check(importer.prepare(source) == UNAVAILABLE && replies.isEmpty(), "size check");
        metadata(EDGE);
        replies.add(new Reply(EDGE, 200, null, new byte[original.length]));
        check(importer.prepare(source) == WRONG_FILE && !Files.exists(importer.pack), "modified body");
        System.out.println("PASS 15 offline failures, manual import available, no incomplete pack");
        metadata(EDGE);
        replies.add(new Reply(EDGE, 302, CDN, new byte[0]));
        replies.add(new Reply(CDN, 200, null, original));
        check(importer.prepare(source) == READY && replies.isEmpty(), "download and import");
        check(new LegacyAssets(home).prepare(source) == READY, "cache hit must make no requests");
        try (var files = Files.walk(home)) {
            check(files.filter(Files::isRegularFile).toList().equals(java.util.List.of(importer.pack)), "unexpected file");
        }
        check(importer.snapshot().paths().size() == 457, "IC2 server data");
        System.out.println("PASS simulated API redirect, SHA-256, resources, no JAR on disk, offline cache");
    }
}

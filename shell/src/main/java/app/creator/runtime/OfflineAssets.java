package app.creator.runtime;

import android.content.res.AssetManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class OfflineAssets {
  private static final String SNAPSHOT_POLICY =
      "connect-src 'self'; form-action 'none'; worker-src 'self' blob:; frame-src 'self'";
  private static final String HYBRID_POLICY =
      "default-src 'self'; connect-src 'self'; form-action 'self'; object-src 'none'; "
          + "base-uri 'self'; frame-src 'self'; worker-src 'none'; script-src 'self' 'unsafe-inline' 'unsafe-eval'; "
          + "style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; media-src 'self' blob:; "
          + "font-src 'self' data:";
  private final AssetManager assets;
  private boolean snapshot, hybrid;
  private final Map<String, String[]> index = new HashMap<>();

  OfflineAssets(AssetManager assets, URI start) {
    this.assets = assets;
    try {
      snapshot = hasIndex(assets.list("offline"));
      if (!snapshot) return;
      try (InputStream mode = assets.open("offline/hybrid.txt")) {
        hybrid = mode.read() == '1' && mode.read() == -1;
      } catch (IOException ignored) {
        // Old snapshots keep their original, strict policy.
      }
      String manifest = readText(assets, "offline/index.tsv", 256 * 1024);
      for (String line : manifest.split("\\r?\\n")) {
        String[] parts = line.split("\\t", -1);
        if (parts.length != 3 || index.size() >= 512) continue;
        URI uri = SiteOrigin.parse(parts[0]);
        if (!SiteOrigin.same(start, uri) || uri.getRawFragment() != null
            || !parts[1].matches("[A-Za-z0-9!#$&^_.+-]+/[A-Za-z0-9!#$&^_.+-]+")
            || !parts[2].matches("files/[A-Za-z0-9_.-]+")
            || parts[2].endsWith("/..") || parts[2].endsWith("/.")) continue;
        index.put(SiteOrigin.key(uri), new String[] {parts[1], parts[2]});
      }
    } catch (IOException ignored) {
      // The offline snapshot is optional.
    }
  }

  static boolean hasIndex(String[] entries) {
    if (entries == null) return false;
    for (String entry : entries) if ("index.tsv".equals(entry)) return true;
    return false;
  }

  boolean isSnapshot() { return snapshot; }

  boolean isHybrid() { return hybrid; }

  static boolean canReplay(String method, Map<String, String> headers) {
    if (!"GET".equals(method)) return false;
    for (String name : headers.keySet()) {
      if ("Authorization".equalsIgnoreCase(name) || "Range".equalsIgnoreCase(name)) return false;
    }
    return true;
  }

  static WebResourceResponse missing() {
    return new WebResourceResponse("text/plain", "UTF-8", 404, "Offline resource missing",
        Collections.singletonMap("Cache-Control", "no-store"),
        new ByteArrayInputStream(
            "Ресурс не сохранён. Для сайта с входом или сервером создайте онлайн-версию."
                .getBytes(StandardCharsets.UTF_8)));
  }

  WebResourceResponse intercept(WebResourceRequest request) {
    if (!canReplay(request.getMethod(), request.getRequestHeaders())) return null;
    String[] entry = index.get(SiteOrigin.key(SiteOrigin.parse(request.getUrl().toString())));
    if (entry == null) return null;
    String mime = entry[0];
    String encoding = mime.startsWith("text/") || mime.endsWith("javascript")
        || mime.endsWith("json") || mime.endsWith("xml") ? "UTF-8" : null;
    try {
      Map<String, String> headers = new HashMap<>();
      headers.put("Cache-Control", "no-store");
      headers.put("Content-Security-Policy", hybrid ? HYBRID_POLICY : SNAPSHOT_POLICY);
      return new WebResourceResponse(mime, encoding, 200, "OK",
          headers,
          assets.open("offline/" + entry[1]));
    } catch (IOException ex) {
      return null;
    }
  }

  static String readText(AssetManager assets, String name, int maximum) throws IOException {
    try (InputStream input = assets.open(name)) {
      ByteArrayOutputStream data = new ByteArrayOutputStream();
      byte[] block = new byte[4096];
      int read;
      while ((read = input.read(block)) > 0) {
        if (read > maximum - data.size()) throw new IOException("Asset too large");
        data.write(block, 0, read);
      }
      return new String(data.toByteArray(), StandardCharsets.UTF_8);
    }
  }
}

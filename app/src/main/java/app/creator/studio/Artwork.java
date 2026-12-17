package app.creator.studio;

import android.graphics.*;
import app.creator.pack.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

final class Artwork {
  private static final Pattern LINK = Pattern.compile("(?is)<link(?=\\s)([^>]{1,2048})>");
  private static final Pattern ATTR =
      Pattern.compile("(?is)([a-z][a-z0-9-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'<>]+))");

  static class Art {
    final byte[] png;
    final boolean downloaded;

    Art(byte[] p, boolean d) {
      png = p;
      downloaded = d;
    }
  }

  static Art get(Site site, boolean useNetwork) throws IOException {
    Bitmap found = null;
    long until = android.os.SystemClock.elapsedRealtime() + 6500;
    if (useNetwork)
      try {
        URI input = new URI(site.url);
        URI origin = new URI("https", input.getAuthority(), "/", null, null);
        LinkedHashSet<URI> candidates = new LinkedHashSet<>();
        try {
          String h = new String(fetch(origin, 128 * 1024, true, until), StandardCharsets.UTF_8);
          Matcher tags = LINK.matcher(h);
          while (tags.find() && candidates.size() < 3) {
            Map<String, String> a = new HashMap<>();
            Matcher m = ATTR.matcher(tags.group(1));
            while (m.find())
              a.put(
                  m.group(1).toLowerCase(Locale.ROOT),
                  m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4));
            String rel = a.get("rel"), href = a.get("href");
            if (rel != null
                && href != null
                && Arrays.asList(rel.toLowerCase(Locale.ROOT).split("\\s+")).stream()
                    .anyMatch(x -> x.equals("icon") || x.equals("apple-touch-icon"))) {
              try {
                URI u = origin.resolve(href.replace("&amp;", "&"));
                if (same(origin, u)) candidates.add(u);
              } catch (IllegalArgumentException ignored) {
              }
            }
          }
        } catch (IOException ignored) {
        }
        candidates.add(origin.resolve("/favicon.ico"));
        candidates.add(origin.resolve("/favicon.png"));
        for (URI u : candidates) {
          if (android.os.SystemClock.elapsedRealtime() >= until) break;
          try {
            byte[] b = fetch(u, 512 * 1024, false, until);
            found = decode(b);
            if (found != null) break;
          } catch (IOException | RuntimeException ignored) {
          }
        }
      } catch (Exception ignored) {
      }
    int n = 256;
    Bitmap canvas = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(canvas);
    Paint p = new Paint(3);
    int[] colors = {0xff305852, 0xff3d5068, 0xff714c43, 0xff5d536b};
    p.setColor(colors[(site.host.hashCode() & 0x7fffffff) % colors.length]);
    c.drawRoundRect(4, 4, 252, 252, 56, 56, p);
    if (found != null) {
      int w = found.getWidth(), h = found.getHeight();
      float s = 178f / Math.max(w, h);
      int dx = (int) (w * s / 2), dy = (int) (h * s / 2);
      c.drawBitmap(found, null, new Rect(128 - dx, 128 - dy, 128 + dx, 128 + dy), new Paint(3));
      found.recycle();
    } else {
      p.setColor(0xfff0f3db);
      p.setTextAlign(Paint.Align.CENTER);
      p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
      p.setTextSize(128);
      String letter =
          site.host.substring(0, site.host.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
      c.drawText(letter, 128, 128 - (p.ascent() + p.descent()) / 2, p);
    }
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    if (!canvas.compress(Bitmap.CompressFormat.PNG, 100, o)) throw new IOException();
    canvas.recycle();
    return new Art(o.toByteArray(), found != null);
  }

  private static boolean same(URI a, URI b) {
    return b != null
        && "https".equalsIgnoreCase(b.getScheme())
        && a.getHost().equalsIgnoreCase(b.getHost())
        && b.getUserInfo() == null
        && (a.getPort() == -1 ? 443 : a.getPort()) == (b.getPort() == -1 ? 443 : b.getPort());
  }

  private static byte[] fetch(URI first, int max, boolean prefix, long until) throws IOException {
    URI u = first;
    for (int hop = 0; hop < 3; hop++) {
      long left = until - android.os.SystemClock.elapsedRealtime();
      if (left <= 0) throw new IOException();
      HttpsURLConnection c = (HttpsURLConnection) u.toURL().openConnection();
      c.setRequestMethod("GET");
      c.setConnectTimeout((int) Math.min(1700, left));
      c.setReadTimeout((int) Math.min(1700, left));
      c.setInstanceFollowRedirects(false);
      c.setUseCaches(false);
      c.setRequestProperty("User-Agent", "CreatorApp/0.1 (site icon)");
      try {
        int code = c.getResponseCode();
        if (code / 100 == 3) {
          String loc = c.getHeaderField("Location");
          if (loc == null) throw new IOException();
          URI to = u.resolve(loc);
          if (!same(first, to)) throw new IOException();
          u = to;
          continue;
        }
        if (code / 100 != 2) throw new IOException();
        try (InputStream in = c.getInputStream()) {
          ByteArrayOutputStream o = new ByteArrayOutputStream();
          byte[] b = new byte[4096];
          while (o.size() < max) {
            if (android.os.SystemClock.elapsedRealtime() >= until) throw new IOException();
            int n = in.read(b, 0, Math.min(max - o.size(), b.length));
            if (n < 0) break;
            o.write(b, 0, n);
          }
          if (!prefix && o.size() == max && in.read() != -1) throw new IOException();
          return o.toByteArray();
        }
      } finally {
        c.disconnect();
      }
    }
    throw new IOException();
  }

  private static int u16(byte[] b, int p) {
    return (b[p] & 255) | ((b[p + 1] & 255) << 8);
  }

  private static int i32(byte[] b, int p) {
    return u16(b, p) | (u16(b, p + 2) << 16);
  }

  private static Bitmap decode(byte[] b) {
    if (b.length < 8) return null;
    if (u16(b, 0) == 0 && u16(b, 2) == 1) {
      int count = u16(b, 4);
      if (count < 1 || count > 128 || 6 + 16 * count > b.length) return null;
      List<Integer> ids = new ArrayList<>();
      for (int i = 0; i < count; i++) ids.add(6 + 16 * i);
      ids.sort(
          (x, y) ->
              Integer.compare(
                  (b[y] & 255) == 0 ? 256 : b[y] & 255, (b[x] & 255) == 0 ? 256 : b[x] & 255));
      for (int p : ids) {
        int offset = i32(b, p + 12), size = i32(b, p + 8);
        if (size < 8 || offset < 0 || offset > b.length - size) continue;
        if ((b[offset] & 255) == 0x89) {
          Bitmap icon = bounded(b, offset, size);
          if (icon != null) return icon;
        }
        if (size < 40 || i32(b, offset) != 40 || i32(b, offset + 16) != 0) continue;
        int w = i32(b, offset + 4), h = i32(b, offset + 8) / 2, depth = u16(b, offset + 14);
        if (w < 1 || h < 1 || w > 256 || h > 256 || (depth != 32 && depth != 24)) continue;
        int pitch = ((w * depth + 31) / 32) * 4;
        int maskPitch = ((w + 31) / 32) * 4;
        if (40 + pitch * h > size) continue;
        int[] pix = new int[w * h];
        boolean alpha = false;
        for (int y = 0; y < h; y++)
          for (int x = 0; x < w; x++) {
            int ix = offset + 40 + (h - y - 1) * pitch + x * (depth / 8);
            int a = depth == 32 ? (b[ix + 3] & 255) : 0;
            alpha |= a != 0;
            pix[y * w + x] = Color.argb(a, b[ix + 2] & 255, b[ix + 1] & 255, b[ix] & 255);
          }
        if (!alpha) {
          boolean hasMask = 40 + pitch * h + maskPitch * h <= size;
          for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
              int i = y * w + x;
              boolean clear =
                  hasMask
                      && (b[offset + 40 + pitch * h + (h - y - 1) * maskPitch + x / 8]
                              & (128 >> (x % 8)))
                          != 0;
              if (!clear) pix[i] |= 0xff000000;
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888);
      }
      return null;
    }
    return bounded(b, 0, b.length);
  }

  private static Bitmap bounded(byte[] b, int off, int len) {
    BitmapFactory.Options o = new BitmapFactory.Options();
    o.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(b, off, len, o);
    if (o.outWidth <= 0 || o.outHeight <= 0 || o.outWidth > 4096 || o.outHeight > 4096) return null;
    o.inJustDecodeBounds = false;
    o.inSampleSize = 1;
    while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 512) o.inSampleSize *= 2;
    return BitmapFactory.decodeByteArray(b, off, len, o);
  }
}

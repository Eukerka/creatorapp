package app.creator.pack;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Locale;

/** Only explicit HTTPS, without credentials or a non-web scheme; caller can omit the scheme. */
public final class Site {
  public final String url, label, packageName, host;

  private Site(Site site,String suffix){
    url=site.url;label=site.label;host=site.host;
    packageName=site.packageName+suffix;
  }
  public Site offlineVariant(){return new Site(this,".offline");}

  public Site hybridVariant(){return new Site(this,".hybrid");}

  public Site(String raw, String name) {
    URI u;
    try {
      String s = raw == null ? "" : raw.trim();
      if (s.isEmpty()
          || s.length() > 2048
          || s.indexOf('\\') >= 0
          || s.matches(".*[\\p{Cntrl}\\s].*")) throw new Exception();
      if (!s.contains("://")) s = "https://" + s;
      URI x = new URI(s).parseServerAuthority();
      if (!"https".equalsIgnoreCase(x.getScheme())
          || x.getHost() == null
          || x.getUserInfo() != null
          || x.getPort() > 65535
          || x.getPort() == 0) throw new Exception();
      host = x.getHost().toLowerCase(Locale.ROOT);
      // Normalize host and default port, preserve escaped path, query and fragment as-is.
      String authority = host + (x.getPort() < 0 || x.getPort() == 443 ? "" : ":" + x.getPort());
      u =
          URI.create(
              "https://"
                  + authority
                  + (x.getRawPath().isEmpty() ? "/" : x.getRawPath())
                  + (x.getRawQuery() == null ? "" : "?" + x.getRawQuery())
                  + (x.getRawFragment() == null ? "" : "#" + x.getRawFragment()));
      if (u.toASCIIString().length() > 2048) throw new Exception();
    } catch (Exception e) {
      throw new IllegalArgumentException("Введите HTTPS-ссылку на сайт без логина и пароля.");
    }
    url = u.toASCIIString();
    String n = name == null ? "" : name.trim();
    if (n.isEmpty()) n = host;
    if (n.codePointCount(0, n.length()) > 48
        || n.codePoints()
            .anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT))
      throw new IllegalArgumentException("Название: до 48 знаков без управляющих символов.");
    label = n;
    try {
      byte[] d = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
      StringBuilder b = new StringBuilder("app.creator.site.s");
      for (int i = 0; i < 12; i++) b.append(String.format(Locale.ROOT, "%02x", d[i] & 255));
      packageName = b.toString();
    } catch (NoSuchAlgorithmException e) {
      throw new AssertionError(e);
    }
  }
}

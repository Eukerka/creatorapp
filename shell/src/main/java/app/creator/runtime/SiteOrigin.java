package app.creator.runtime;

import java.net.URI;

/** Shared origin checks for navigations and snapshot indexes. */
final class SiteOrigin {
  static URI parse(String value) {
    if (value == null) return null;
    try {
      return URI.create(value);
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  static boolean valid(URI uri) {
    return uri != null && "https".equalsIgnoreCase(uri.getScheme())
        && uri.getHost() != null && uri.getUserInfo() == null;
  }

  static boolean same(URI base, URI uri) {
    return valid(base) && valid(uri) && base.getHost().equalsIgnoreCase(uri.getHost())
        && (base.getPort() < 0 ? 443 : base.getPort()) == (uri.getPort() < 0 ? 443 : uri.getPort());
  }
  /** Match the exporter key: HTTPS origin, non-empty raw path and exact query; ignore fragment. */
  static String key(URI uri) {
    if (!valid(uri)) return "";
    URI u=uri.normalize();String path=u.getRawPath();
    return "https://"+u.getHost().toLowerCase(java.util.Locale.ROOT)
        +(u.getPort()<0||u.getPort()==443?"":":"+u.getPort())
        +(path==null||path.isEmpty()?"/":path)
        +(u.getRawQuery()==null?"":"?"+u.getRawQuery());
  }
}

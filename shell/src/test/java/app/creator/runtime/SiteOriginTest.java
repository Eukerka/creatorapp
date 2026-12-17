package app.creator.runtime;

import java.net.URI;
import org.junit.Test;
import static org.junit.Assert.*;

public class SiteOriginTest {
  private final URI root = URI.create("https://example.org/app");

  @Test public void acceptsOnlyExactHttpsOrigin() {
    assertTrue(SiteOrigin.same(root, SiteOrigin.parse("HTTPS://EXAMPLE.ORG:443/x")));
    assertFalse(SiteOrigin.same(root, SiteOrigin.parse("https://example.org:444/x")));
    assertFalse(SiteOrigin.same(root, SiteOrigin.parse("https://sub.example.org/x")));
    assertFalse(SiteOrigin.same(root, SiteOrigin.parse("http://example.org/x")));
    assertFalse(SiteOrigin.same(root, SiteOrigin.parse("https://a@example.org/x")));
    assertFalse(SiteOrigin.same(root, SiteOrigin.parse("https://example.org.example/x")));
    assertFalse(SiteOrigin.same(root, SiteOrigin.parse("file:///example.org/x")));
    assertFalse(SiteOrigin.same(root, SiteOrigin.parse(null)));
  }
  @Test public void keysNormalizeDefaultPortsAndFragmentsButKeepQuery() {
    assertEquals("https://example.org/",SiteOrigin.key(SiteOrigin.parse("HTTPS://EXAMPLE.ORG:443#top")));
    assertEquals("https://example.org/calc/data.json?v=2",SiteOrigin.key(SiteOrigin.parse("https://example.org:443/calc/./data.json?v=2#x")));
    assertEquals("",SiteOrigin.key(SiteOrigin.parse("http://example.org/")));
  }
}

package app.creator.pack;

import static org.junit.Assert.*;

import org.junit.Test;

public class PackTest {
  @Test
  public void stableOriginAndDistinctApplications() {
    Site a = new Site("Example.com:443/demo", "A");
    assertEquals("https://example.com/demo", a.url);
    assertEquals(a.packageName, new Site(a.url, "Б").packageName);
    assertNotEquals(a.packageName, new Site("example.com/other", "A").packageName);
  }

  @Test
  public void specialCharactersStayData() {
    Site s = new Site("https://example.com/%22?q=a%26b#x", "🐈 & Компания");
    assertEquals("🐈 & Компания", s.label);
    assertTrue(s.url.contains("%22"));
  }

  @Test
  public void rejectsUnsafeSchemesAndCredentials() {
    for (String s :
        new String[] {
          "file:///a",
          "http://example.org",
          "https://name:password@a.org",
          "intent://bad",
          "javascript:alert(1)",
          "https://example.org\\@x",
          "https://example.org/\nabc",
          "https://example.org:65536",
          ""
        }) {
      try {
        new Site(s, null);
        fail(s);
      } catch (IllegalArgumentException ok) {
      }
    }
  }

  @Test
  public void rejectsMisleadingNames() {
    for (String n : new String[] {"wrong\u202edoc", "n\u0001m"}) {
      try {
        new Site("example.com", n);
        fail(n);
      } catch (IllegalArgumentException ok) {
      }
    }
  }
}

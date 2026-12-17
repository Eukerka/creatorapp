import app.creator.pack.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;

/**
 * Desktop harness executes the same export code as the Android buttons; uses a temporary test key.
 */
public class ExportFixture {
  public static void main(String[] a) throws Exception {
    KeyStore ks = KeyStore.getInstance("PKCS12");
    try (InputStream f = Files.newInputStream(Paths.get(a[3]))) {
      ks.load(f, "fixture-only".toCharArray());
    }
    PrivateKey key = (PrivateKey) ks.getKey("fixture", "fixture-only".toCharArray());
    X509Certificate cert = (X509Certificate) ks.getCertificate("fixture");
    byte[] icon = Files.readAllBytes(Paths.get(a[2]));
    File dir = new File(a[4]);
    for (String[] data :
        new String[][] {
          {"https://example.com/", "Мой сайт 🐈"}, {"https://example.org/other", "Second site"}
        }) {
      Site s = new Site(data[0], data[1]);
      try (InputStream f = new FileInputStream(a[0])) {
        Exporter.android(f, s, icon, dir, new File(dir, s.packageName + ".apk"), key, cert);
      }
      try (InputStream f = new FileInputStream(a[1]);
          OutputStream o = new FileOutputStream(new File(dir, s.packageName + ".zip"))) {
        Exporter.windows(f, s, icon, o);
      }
      System.out.println(s.packageName + " | " + s.label + " | " + s.url);
    }
  }
}

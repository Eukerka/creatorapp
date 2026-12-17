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
    Site calc = new Site("https://example.net/calculator/", "Офлайн-калькулятор");
    OfflineSnapshot snapshot = new OfflineSnapshot(calc);
    add(snapshot,calc.url,"text/html","<html><head><link rel=stylesheet href=style.css></head><body><a href=help.html>Help</a><script src=calc.js></script></body></html>");
    add(snapshot,calc.url+"help.html","text/html","<html><head></head><body><a href=./>Back</a><script src=calc.js></script></body></html>");
    add(snapshot,calc.url+"style.css","text/css","body { background:#eee; }");
    add(snapshot,calc.url+"calc.js","application/javascript","window.answer=20+22; fetch('./values.json').then(r=>r.json()).then(x=>window.data=x);");
    add(snapshot,calc.url+"values.json","application/json","{\"answer\":42}");
    String css="html>body:nth-child(2){color:#9466ff !important;}\n";
    String offlineName=calc.offlineVariant().packageName;
    try(InputStream f=new FileInputStream(a[0])){
      Exporter.android(f,calc,icon,dir,new File(dir,offlineName+".apk"),key,cert,css,snapshot);
    }
    try(InputStream f=new FileInputStream(a[1]);
        OutputStream o=new FileOutputStream(new File(dir,offlineName+".zip"))){
      Exporter.windows(f,calc,icon,o,css,snapshot);
    }
    System.out.println(offlineName+" | "+calc.label+" | "+calc.url);
  }
  static void add(OfflineSnapshot s,String url,String mime,String text){
    if(!s.add(java.net.URI.create(url),mime,text.getBytes(java.nio.charset.StandardCharsets.UTF_8)))throw new AssertionError(url);
  }
}

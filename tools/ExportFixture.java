package app.creator.pack;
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
    Site hybrid = new Site("https://example.net/alpha/", "Гибридный калькулятор");
    for (int beta : new int[]{3,4}) {
      int[] sharedReads = {0};
      OfflineSnapshot captured = StaticCapture.capture(hybrid, u -> {
        switch(u.getPath()) {
          case "/alpha/":
          case "/beta/":
            return resource("text/html", "<a href='/alpha/'>Alpha</a><a href='/beta/'>Beta</a>"
              + "<img src='/image.png'><input id='retain' type='checkbox'><input id='n' value='7'>"
              + "<button id='eq'>=</button><output id='answer'></output>"
              + "<script src='/shared.js'></script>");
          case "/shared.js":
            sharedReads[0]++;
            return resource("application/javascript",
              "retain.checked=localStorage.getItem('retain')==='1';"
              + "retain.onchange=()=>localStorage.setItem('retain',retain.checked?'1':'0');"
              + "eq.onclick=async()=>{answer.value=n.value*(await (await fetch('rates.json?v=2')).json()).factor;};");
          case "/alpha/rates.json":
          case "/beta/rates.json":
            if(!"v=2".equals(u.getQuery()))throw new IOException("Missing version query");
            return resource("application/json","{\"factor\":"+(u.getPath().startsWith("/alpha")?2:beta)+"}");
          case "/image.png":
            return new StaticCapture.Resource("image/png",icon);
          default: throw new IOException("Missing "+u);
        }
      });
      if(sharedReads[0]!=1||captured.fileCount()!=6||captured.omittedCount()!=0)
        throw new AssertionError("Wrong saved resource set: "+captured.fileCount());
      try(InputStream f=new FileInputStream(a[0])){
        Exporter.androidHybrid(f,hybrid,icon,dir,new File(dir,"hybrid-"+beta+".apk"),key,cert,captured);
      }
    }
  }
  static StaticCapture.Resource resource(String mime,String body){
    return new StaticCapture.Resource(mime,body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }
  static void add(OfflineSnapshot s,String url,String mime,String text){
    if(!s.add(java.net.URI.create(url),mime,text.getBytes(java.nio.charset.StandardCharsets.UTF_8)))throw new AssertionError(url);
  }
}

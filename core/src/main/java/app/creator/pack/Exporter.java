package app.creator.pack;

import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.zip.*;

/**
 * Inputs are the app's two fixed, bundled templates. There is deliberately no import/repackage API.
 */
public final class Exporter {
  private Exporter() {}

  public static byte[] read(InputStream in, int max) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] b = new byte[8192];
    int n;
    while ((n = in.read(b)) != -1) {
      if (out.size() + n > max) throw new IOException("Файл слишком большой.");
      out.write(b, 0, n);
    }
    return out.toByteArray();
  }

  private static final class Count extends FilterOutputStream {
    long n;

    Count(OutputStream out) {
      super(out);
    }

    public void write(int a) throws IOException {
      out.write(a);
      n++;
    }

    public void write(byte[] b, int off, int len) throws IOException {
      out.write(b, off, len);
      n += len;
    }
  }

  private static void stored(ZipOutputStream zip, Count out, String name, byte[] data)
      throws IOException {
    ZipEntry e = new ZipEntry(name);
    e.setTime(1704067200000L);
    e.setMethod(ZipEntry.STORED);
    e.setSize(data.length);
    e.setCompressedSize(data.length);
    CRC32 crc = new CRC32();
    crc.update(data);
    e.setCrc(crc.getValue());
    int rem = (int) ((out.n + 30 + name.getBytes(StandardCharsets.UTF_8).length) & 3);
    if (rem != 0) {
      int k = 4 - rem;
      byte[] pad = new byte[4 + k];
      pad[0] = (byte) 0xd9;
      pad[1] = (byte) 0xfe;
      pad[2] = (byte) k;
      e.setExtra(pad);
    }
    zip.putNextEntry(e);
    zip.write(data);
    zip.closeEntry();
  }

  public static void android(
      InputStream template,
      Site site,
      byte[] iconPng,
      File cache,
      File output,
      PrivateKey key,
      X509Certificate cert)
      throws Exception {
    android(template,site,iconPng,cache,output,key,cert,null,null);
  }

  public static void android(InputStream template,Site site,byte[] iconPng,File cache,File output,
      PrivateKey key,X509Certificate cert,String css,OfflineSnapshot snapshot)throws Exception {
    androidInternal(template,site,iconPng,cache,output,key,cert,css,snapshot,false);
  }

  public static void androidHybrid(InputStream template,Site site,byte[] iconPng,File cache,File output,
      PrivateKey key,X509Certificate cert,OfflineSnapshot snapshot)throws Exception {
    androidInternal(template,site,iconPng,cache,output,key,cert,null,snapshot,snapshot!=null);
  }

  private static void androidInternal(InputStream template,Site site,byte[] iconPng,File cache,File output,
      PrivateKey key,X509Certificate cert,String css,OfflineSnapshot snapshot,boolean hybrid)throws Exception {
    byte[] colors=colors(css);
    validateSnapshot(site,snapshot);
    if(snapshot!=null)site=hybrid?site.hybridVariant():site.offlineVariant();
    File tmp = File.createTempFile("unsigned-wrapper-", ".apk", cache);
    try {
      int bits = 0;
      try (ZipInputStream in = new ZipInputStream(template);
          Count enc = new Count(new FileOutputStream(tmp));
          ZipOutputStream out = new ZipOutputStream(enc)) {
        for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
          String n = e.getName();
          if (e.isDirectory() || n.startsWith("META-INF/")) continue;
          byte[] b = read(in, 8 * 1024 * 1024);
          if (n.equals("AndroidManifest.xml")) {
            b = AndroidTemplate.manifest(b, site, snapshot != null && !hybrid);
            bits |= 1;
          } else if (n.equals("resources.arsc")) {
            b = AndroidTemplate.resources(b, site);
            bits |= 2;
          } else if (n.startsWith("res/") && n.endsWith(".png")) {
            b = iconPng;
            bits |= 4;
          } else if (n.equals("classes.dex")) bits |= 8;
          stored(out, enc, n, b);
        }
        if (bits != 15) throw new IOException("Неполный APK-шаблон.");
        stored(out, enc, "assets/start-url.txt", site.url.getBytes(StandardCharsets.UTF_8));
        if(colors.length>0)stored(out,enc,"assets/site-colors.css",colors);
        if(hybrid)stored(out,enc,"assets/offline/hybrid.txt",new byte[]{49});
        if(snapshot!=null)for(Map.Entry<String,byte[]> e:snapshot.assets().entrySet())
          stored(out,enc,"assets/"+e.getKey(),e.getValue());
      }
      ApkSigner.SignerConfig signer =
          new ApkSigner.SignerConfig.Builder("site", key, Collections.singletonList(cert)).build();
      new ApkSigner.Builder(Collections.singletonList(signer))
          .setInputApk(tmp)
          .setOutputApk(output)
          .setMinSdkVersion(26)
          .setV1SigningEnabled(false)
          .setV2SigningEnabled(true)
          .setV3SigningEnabled(false)
          .setV4SigningEnabled(false)
          .build()
          .sign();
      ApkVerifier.Result result =
          new ApkVerifier.Builder(output).setMinCheckedPlatformVersion(26).build().verify();
      if (!result.isVerified()
          || !result.isVerifiedUsingV2Scheme()
          || !result.getSignerCertificates().contains(cert))
        throw new IOException("Проверка подписи APK не пройдена.");
    } finally {
      if (!tmp.delete()) tmp.deleteOnExit();
    }
  }

  public static void windows(InputStream stub, Site site, byte[] png, OutputStream dest)
      throws IOException {
    windows(stub,site,png,dest,null,null);
  }

  public static void windows(InputStream stub,Site site,byte[] png,OutputStream dest,
      String css, OfflineSnapshot snapshot)throws IOException {
    byte[] colors=colors(css);
    validateSnapshot(site,snapshot);
    if(snapshot==null&&colors.length>0)throw new IOException("Цвета Windows можно применить только к офлайн-копии.");
    try (ZipOutputStream z = new ZipOutputStream(dest)) {
      z.putNextEntry(new ZipEntry("OpenSite.exe"));
      z.write(WindowsIcon.apply(read(stub, 8 * 1024 * 1024), png));
      byte[] u = site.url.getBytes(StandardCharsets.UTF_8);
      z.write(u);
      writeLE(z, u.length, 4);
      z.write((snapshot==null?"SITEURL1":"SITEOFF1").getBytes(StandardCharsets.US_ASCII));
      z.closeEntry();
      if(snapshot!=null){
        for(Map.Entry<String,byte[]> e:snapshot.assets().entrySet()){
          z.putNextEntry(new ZipEntry(e.getKey()));z.write(e.getValue());z.closeEntry();
        }
        if(colors.length>0){z.putNextEntry(new ZipEntry("offline/colors.css"));z.write(colors);z.closeEntry();}
      }
      z.putNextEntry(new ZipEntry("Site.ico"));
      writeLE(z, 0, 2);
      writeLE(z, 1, 2);
      writeLE(z, 1, 2);
      z.write(0);
      z.write(0);
      z.write(0);
      z.write(0);
      writeLE(z, 1, 2);
      writeLE(z, 32, 2);
      writeLE(z, png.length, 4);
      writeLE(z, 22, 4);
      z.write(png);
      z.closeEntry();
      z.putNextEntry(new ZipEntry("Go-LICENSE.txt"));
      try (InputStream license =
          Exporter.class.getResourceAsStream("/creator-notices/Go-LICENSE.txt")) {
        if (license == null) throw new IOException("Отсутствует лицензия шаблона.");
        z.write(read(license, 16384));
      }
      z.closeEntry();
      z.putNextEntry(new ZipEntry("README.txt"));
      z.write(
          ("\ufeff"
                  + site.label
                  + "\r\n"
                  + site.url
                  + "\r\n\r\n"
                  + "Распакуйте ZIP и откройте OpenSite.exe (Windows x64, Microsoft Edge или Google"
                  + " Chrome).\r\n"
                  + "Это не установщик; файл не подписан Authenticode. Не обходите предупреждения"
                  + " для незнакомых файлов.\r\n"
                  + (snapshot==null?"":"Для офлайн-режима распакуйте всю папку offline рядом с OpenSite.exe.\r\n")
                  + "Для обычного ярлыка можно выбрать Site.ico.\r\n")
              .getBytes(StandardCharsets.UTF_8));
      z.closeEntry();
    }
  }

  private static void validateSnapshot(Site site,OfflineSnapshot snapshot)throws IOException{
    if(snapshot!=null&&!snapshot.contains(site))throw new IOException("В офлайн-копии нет начальной страницы.");
  }
  private static byte[] colors(String css)throws IOException{
    byte[] b=css==null?new byte[0]:css.getBytes(StandardCharsets.UTF_8);
    if(b.length>32768)throw new IOException("Настройки цветов слишком большие.");
    // Style definitions must not load other resources or terminate a style element.
    if(css!=null&&(css.indexOf('<')>=0||css.indexOf('\\')>=0||css.indexOf('@')>=0||
        css.toLowerCase(Locale.ROOT).contains("url(")))throw new IOException("Недопустимый стиль цветов.");
    return b;
  }

  static void writeLE(OutputStream o, int n, int bytes) throws IOException {
    for (int i = 0; i < bytes; i++) o.write(n >>> (i * 8));
  }
}

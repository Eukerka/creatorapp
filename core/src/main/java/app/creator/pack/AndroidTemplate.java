package app.creator.pack;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;

/**
 * Rebuild the generated template's Android binary XML string pool without changing string indices.
 */
final class AndroidTemplate {
  static final String OLD = "app.creator.shelltemplate", TITLE = "SITEFRAME_TITLE_TOKEN";

  static int u16(byte[] b, int i) {
    return (b[i] & 255) | ((b[i + 1] & 255) << 8);
  }

  static int i32(byte[] b, int i) {
    return u16(b, i) | (u16(b, i + 2) << 16);
  }

  static void put32(byte[] b, int i, int v) {
    for (int n = 0; n < 4; n++) b[i + n] = (byte) (v >>> (8 * n));
  }

  static void check(boolean ok) throws IOException {
    if (!ok) throw new IOException("Повреждён шаблон приложения.");
  }

  static int length(byte[] b, int[] at, boolean utf8) {
    if (utf8) {
      int n = b[at[0]++] & 255;
      return (n & 128) == 0 ? n : (n & 127) << 8 | b[at[0]++] & 255;
    }
    int n = u16(b, at[0]);
    at[0] += 2;
    if ((n & 32768) == 0) return n;
    int k = u16(b, at[0]);
    at[0] += 2;
    return (n & 32767) << 16 | k;
  }

  static void writeLength(ByteArrayOutputStream o, int n, boolean utf8) throws IOException {
    if (utf8) {
      check(n <= 32767);
      if (n >= 128) o.write(128 | (n >> 8));
      o.write(n);
    } else {
      check(n < 32768);
      o.write(n);
      o.write(n >>> 8);
    }
  }

  static byte[] manifest(byte[] orig, Site site) throws IOException {
    return manifest(orig,site,false);
  }

  private static String poolString(byte[] p,int i)throws IOException{
    int head=u16(p,2), count=i32(p,8), start=i32(p,20);
    if(i<0||i>=count)return "";
    boolean utf8=(i32(p,16)&256)!=0;
    int[] at={start+i32(p,head+4*i)};
    check(at[0]>=start&&at[0]<p.length-2);
    int units=length(p,at,utf8), n=utf8?length(p,at,true):units*2;
    check(n>=0&&n<=p.length-at[0]);
    return new String(p,at[0],n,utf8?StandardCharsets.UTF_8:StandardCharsets.UTF_16LE);
  }

  static byte[] manifest(byte[] orig,Site site,boolean offline)throws IOException{
    check(orig.length>=12&&u16(orig,0)==3);
    ByteArrayOutputStream all=new ByteArrayOutputStream();
    int h=u16(orig,2);all.write(orig,0,h);
    byte[] strings=null;
    boolean skipping=false,removed=false;
    for(int off=h;off<orig.length;){
      int size=i32(orig,off+4), type=u16(orig,off);
      check(size>=8&&size<=orig.length-off);
      if(type==1){
        check(strings==null);
        strings=Arrays.copyOfRange(orig,off,off+size);
        all.write(pool(strings,site));
      }else if(skipping){
        check(type==0x103&&size>=24&&"uses-permission".equals(poolString(strings,i32(orig,off+20))));
        skipping=false;removed=true;
      }else{
        boolean target=false;
        if(offline&&type==0x102&&size>=36&&strings!=null&&"uses-permission".equals(poolString(strings,i32(orig,off+20)))){
          int start=16+u16(orig,off+24), width=u16(orig,off+26), count=u16(orig,off+28);
          check(start>=36&&width>=20&&count<100&&start+width*count<=size);
          for(int i=0;i<count;i++){
            int p=off+start+i*width;
            if("name".equals(poolString(strings,i32(orig,p+4)))&&u16(orig,p+14)==0x300
                &&"android.permission.INTERNET".equals(poolString(strings,i32(orig,p+16))))target=true;
          }
        }
        if(target)skipping=true;
        else all.write(orig,off,size);
      }
      off+=size;
    }
    check(strings!=null&&!skipping&&(!offline||removed));
    byte[] out=all.toByteArray();put32(out,4,out.length);return out;
  }

  static byte[] pool(byte[] p, Site site) throws IOException {
    int head = u16(p, 2), count = i32(p, 8), flags = i32(p, 16), start = i32(p, 20);
    boolean utf8 = (flags & 256) != 0;
    check(
        head == 28 && count > 0 && count <= 10000 && i32(p, 12) == 0 && start == head + 4 * count);
    byte[] prefix = Arrays.copyOf(p, start);
    put32(prefix, 16, flags & ~1);
    ByteArrayOutputStream data = new ByteArrayOutputStream();
    boolean pkg = false, label = false;
    Charset enc = utf8 ? StandardCharsets.UTF_8 : StandardCharsets.UTF_16LE;
    for (int i = 0; i < count; i++) {
      int[] at = {start + i32(p, head + 4 * i)};
      int units = length(p, at, utf8), n = utf8 ? length(p, at, true) : units * 2;
      check(n >= 0 && n <= p.length - at[0]);
      String s = new String(p, at[0], n, enc);
      if (s.equals(OLD)) {
        s = site.packageName;
        pkg = true;
      } else if (s.equals(TITLE)) {
        s = site.label;
        label = true;
      }
      byte[] bytes = s.getBytes(enc);
      put32(prefix, head + i * 4, data.size());
      writeLength(data, s.length(), utf8);
      if (utf8) writeLength(data, bytes.length, true);
      data.write(bytes);
      data.write(0);
      if (!utf8) data.write(0);
    }
    check(pkg && label);
    while ((data.size() & 3) != 0) data.write(0);
    put32(prefix, 4, prefix.length + data.size());
    ByteArrayOutputStream result = new ByteArrayOutputStream();
    result.write(prefix);
    result.write(data.toByteArray());
    return result.toByteArray();
  }

  static byte[] resources(byte[] input, Site site) throws IOException {
    byte[] out = input.clone();
    check(u16(out, 0) == 2);
    int p = u16(out, 2);
    boolean seen = false;
    while (p < out.length) {
      int n = i32(out, p + 4);
      check(n >= 8 && n <= out.length - p);
      if (u16(out, p) == 0x200) {
        check(n >= 268);
        int end = p + 12;
        while (end < p + 268 && u16(out, end) != 0) end += 2;
        String old = new String(out, p + 12, end - p - 12, StandardCharsets.UTF_16LE);
        if (OLD.equals(old)) {
          Arrays.fill(out, p + 12, p + 268, (byte) 0);
          byte[] name = site.packageName.getBytes(StandardCharsets.UTF_16LE);
          System.arraycopy(name, 0, out, p + 12, name.length);
          seen = true;
        }
      }
      p += n;
    }
    check(seen);
    return out;
  }
}

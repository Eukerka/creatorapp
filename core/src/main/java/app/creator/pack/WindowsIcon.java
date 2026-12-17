package app.creator.pack;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Adds a single launcher icon to our own unsigned Go AMD64 template. No custom executable is
 * accepted.
 */
final class WindowsIcon {
  private static int u16(byte[] b, int n) {
    return AndroidTemplate.u16(b, n);
  }

  private static int u32(byte[] b, int n) {
    return AndroidTemplate.i32(b, n);
  }

  private static void i32(byte[] b, int n, int v) {
    AndroidTemplate.put32(b, n, v);
  }

  private static void i16(byte[] b, int n, int v) {
    b[n] = (byte) v;
    b[n + 1] = (byte) (v >> 8);
  }

  private static void require(boolean valid) throws IOException {
    if (!valid) throw new IOException("Некорректный шаблон Windows.");
  }

  private static int align(int n, int alignment) {
    return (n + alignment - 1) & -alignment;
  }

  private static void dir(byte[] b, int at, int... pairs) {
    i16(b, at + 14, pairs.length / 2);
    for (int i = 0; i < pairs.length; i++) i32(b, at + 16 + 4 * i, pairs[i]);
  }

  static byte[] apply(byte[] input, byte[] png) throws IOException {
    require(
        input.length >= 512
            && input[0] == 'M'
            && input[1] == 'Z'
            && png.length > 8
            && png.length <= 512 * 1024);
    int pe = u32(input, 0x3c);
    require(
        pe > 0
            && pe + 272 < input.length
            && u32(input, pe) == 0x4550
            && u16(input, pe + 4) == 0x8664);
    int n = u16(input, pe + 6),
        opt = pe + 24,
        section = opt + u16(input, pe + 20),
        slot = section + 40 * n;
    require(
        n < 48
            && u16(input, opt) == 0x20b
            && u32(input, opt + 108) > 2
            && u32(input, opt + 128) == 0
            && slot + 40 <= u32(input, opt + 60));
    int fa = u32(input, opt + 36), sa = u32(input, opt + 32);
    require(
        fa >= 512
            && fa <= 65536
            && (fa & (fa - 1)) == 0
            && sa >= fa
            && (sa & (sa - 1)) == 0
            && sa <= 65536);
    int imageEnd = u32(input, opt + 56),
        rva = align(imageEnd, sa),
        raw = align(input.length, fa),
        real = 180 + png.length,
        padded = align(real, fa);
    require(imageEnd > 0 && imageEnd < 128 * 1024 * 1024);
    byte[] out = Arrays.copyOf(input, raw + padded);
    i16(out, pe + 6, n + 1);
    System.arraycopy(".rsrc".getBytes(StandardCharsets.US_ASCII), 0, out, slot, 5);
    i32(out, slot + 8, real);
    i32(out, slot + 12, rva);
    i32(out, slot + 16, padded);
    i32(out, slot + 20, raw);
    i32(out, slot + 36, 0x40000040);
    i32(out, opt + 8, u32(input, opt + 8) + padded);
    i32(out, opt + 56, align(rva + real, sa));
    i32(out, opt + 64, 0);
    i32(out, opt + 128, rva);
    i32(out, opt + 132, real);
    int d = 0x80000000;
    dir(out, raw, 3, d | 32, 14, d | 56);
    dir(out, raw + 32, 1, d | 80);
    dir(out, raw + 56, 1, d | 104);
    dir(out, raw + 80, 0x409, 128);
    dir(out, raw + 104, 0x409, 144);
    i32(out, raw + 128, rva + 180);
    i32(out, raw + 132, png.length);
    i32(out, raw + 144, rva + 160);
    i32(out, raw + 148, 20);
    int g = raw + 160;
    i16(out, g + 2, 1);
    i16(out, g + 4, 1);
    i16(out, g + 10, 1);
    i16(out, g + 12, 32);
    i32(out, g + 14, png.length);
    i16(out, g + 18, 1);
    System.arraycopy(png, 0, out, raw + 180, png.length);
    return out;
  }
}

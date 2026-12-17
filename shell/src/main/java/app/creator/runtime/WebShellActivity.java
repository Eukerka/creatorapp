package app.creator.runtime;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * A standalone HTTPS wrapper. No native JS interfaces, downloads, file access or intent://
 * dispatch.
 */
public final class WebShellActivity extends Activity {
  WebView page;
  URI start;

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    try (InputStream f = getAssets().open("start-url.txt")) {
      byte[] b = new byte[2049];
      int count = 0, n;
      while (count < b.length && (n = f.read(b, count, b.length - count)) > 0) count += n;
      if (count > 2048) throw new IOException();
      start = new URI(new String(b, 0, count, StandardCharsets.UTF_8));
      if (!valid(start)) throw new IOException();
    } catch (Exception e) {
      Toast.makeText(this, "Некорректный адрес", Toast.LENGTH_LONG).show();
      finish();
      return;
    }
    page = new WebView(this);
    FrameLayout frame = new FrameLayout(this);
    frame.addView(page);
    frame.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              i.getSystemWindowInsetLeft(),
              i.getSystemWindowInsetTop(),
              i.getSystemWindowInsetRight(),
              i.getSystemWindowInsetBottom());
          return i;
        });
    setContentView(frame);
    WebSettings w = page.getSettings();
    w.setJavaScriptEnabled(true);
    w.setDomStorageEnabled(true);
    w.setAllowFileAccess(false);
    w.setAllowContentAccess(false);
    w.setAllowFileAccessFromFileURLs(false);
    w.setAllowUniversalAccessFromFileURLs(false);
    w.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    w.setSafeBrowsingEnabled(true);
    w.setJavaScriptCanOpenWindowsAutomatically(false);
    w.setSupportMultipleWindows(false);
    CookieManager.getInstance().setAcceptThirdPartyCookies(page, false);
    page.setWebViewClient(
        new WebViewClient() {
          @Override
          public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            String s = r.getUrl().toString();
            URI u = parse(s);
            if (!valid(u)) return true;
            if (!r.isForMainFrame()) return false;
            if (same(u)) return false;
            if (r.hasGesture()) external(u);
            else
              Toast.makeText(
                      WebShellActivity.this,
                      "Переход на другой сайт заблокирован",
                      Toast.LENGTH_SHORT)
                  .show();
            return true;
          }

          @Override
          public void onPageStarted(WebView v, String url, android.graphics.Bitmap img) {
            if (!same(parse(url))) v.stopLoading();
          }

          @Override
          public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            String scheme = r.getUrl().getScheme();
            if ("https".equalsIgnoreCase(scheme)) return null;
            return new WebResourceResponse(
                "text/plain",
                "utf-8",
                403,
                "Blocked",
                Collections.emptyMap(),
                new ByteArrayInputStream(new byte[0]));
          }
        });
    page.loadUrl(start.toASCIIString());
  }

  private static URI parse(String s) {
    try {
      return URI.create(s);
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  private static boolean valid(URI u) {
    return u != null
        && "https".equalsIgnoreCase(u.getScheme())
        && u.getHost() != null
        && u.getUserInfo() == null;
  }

  private boolean same(URI u) {
    return valid(u)
        && start.getHost().equalsIgnoreCase(u.getHost())
        && (u.getPort() < 0 ? 443 : u.getPort()) == (start.getPort() < 0 ? 443 : start.getPort());
  }

  private void external(URI u) {
    new AlertDialog.Builder(this)
        .setTitle("Открыть в браузере?")
        .setMessage(u.getHost())
        .setNegativeButton("Отмена", null)
        .setPositiveButton(
            "Открыть",
            (d, w) -> {
              try {
                startActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse(u.toASCIIString()))
                        .addCategory(Intent.CATEGORY_BROWSABLE));
              } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "Нет браузера", Toast.LENGTH_SHORT).show();
              }
            })
        .show();
  }

  @Override
  public void onBackPressed() {
    if (page != null && page.canGoBack()) page.goBack();
    else super.onBackPressed();
  }

  @Override
  public void onDestroy() {
    if (page != null) {
      ViewParent parent = page.getParent();
      if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(page);
      page.destroy();
    }
    super.onDestroy();
  }
}

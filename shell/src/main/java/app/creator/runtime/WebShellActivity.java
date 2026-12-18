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
import org.json.JSONObject;
import static app.creator.runtime.SiteOrigin.parse;
import static app.creator.runtime.SiteOrigin.valid;
import java.util.*;

/**
 * A standalone HTTPS wrapper. No native JS interfaces, downloads, file access or intent://
 * dispatch.
 */
public final class WebShellActivity extends Activity {
  WebView page;
  URI start;
  FrameLayout frame;
  View fullscreen;
  WebChromeClient.CustomViewCallback fullscreenCallback;
  int savedSystemUi;
  AlertDialog loadError;
  String css = "";

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    try {
      start = new URI(OfflineAssets.readText(getAssets(), "start-url.txt", 2048));
      if (!valid(start)) throw new IOException();
    } catch (Exception e) {
      Toast.makeText(this, "Некорректный адрес", Toast.LENGTH_LONG).show();
      finish();
      return;
    }
    OfflineAssets offline = new OfflineAssets(getAssets(), start);
    boolean snapshot = offline.isSnapshot();
    boolean hybrid = offline.isHybrid();
    page = new WebView(this);
    frame = new FrameLayout(this);
    try {
      css = OfflineAssets.readText(getAssets(), "site-colors.css", 64 * 1024);
    } catch (IOException ignored) {
    }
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
    // The exported offline APK has a distinct package ID and storage sandbox.
    w.setDomStorageEnabled(true);
    w.setAllowFileAccess(false);
    w.setAllowContentAccess(false);
    w.setAllowFileAccessFromFileURLs(false);
    w.setAllowUniversalAccessFromFileURLs(false);
    w.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    w.setSafeBrowsingEnabled(true);
    w.setJavaScriptCanOpenWindowsAutomatically(false);
    w.setSupportMultipleWindows(false);
    w.setMediaPlaybackRequiresUserGesture(true);
    w.setSaveFormData(false);
    page.setImportantForAutofill(snapshot
        ? View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS : View.IMPORTANT_FOR_AUTOFILL_YES);
    CookieManager.getInstance().setAcceptCookie(!snapshot);
    if (snapshot) {
      // Service worker requests are not necessarily routed through WebViewClient.
      ServiceWorkerController workers = ServiceWorkerController.getInstance();
      workers.getServiceWorkerWebSettings().setBlockNetworkLoads(true);
      workers.getServiceWorkerWebSettings().setAllowFileAccess(false);
      workers.getServiceWorkerWebSettings().setAllowContentAccess(false);
      workers.setServiceWorkerClient(new ServiceWorkerClient() {
        @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) {
          WebResourceResponse saved = offline.intercept(request);
          return saved == null ? OfflineAssets.missing() : saved;
        }
      });
    }
    CookieManager.getInstance().setAcceptThirdPartyCookies(page, false);
    page.setWebChromeClient(new WebChromeClient() {
      @Override public void onShowCustomView(View view, CustomViewCallback callback) {
        if (fullscreen != null || view.getParent() != null) {
          callback.onCustomViewHidden();
          return;
        }
        fullscreen = view;
        fullscreenCallback = callback;
        savedSystemUi = getWindow().getDecorView().getSystemUiVisibility();
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        view.setBackgroundColor(android.graphics.Color.BLACK);
        frame.addView(view, new FrameLayout.LayoutParams(-1, -1));
        page.setVisibility(View.INVISIBLE);
      }

      @Override public void onHideCustomView() {
        hideFullscreen();
      }
    });
    page.setWebViewClient(
        new WebViewClient() {
          @Override
          public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            String s = r.getUrl().toString();
            URI u = parse(s);
            if (!valid(u)) return true;
            if (!r.isForMainFrame()) return hybrid && !same(u);
            if (same(u)) return false;
            if (!snapshot && r.hasGesture()) external(u);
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

          @Override public void onPageFinished(WebView view, String url) {
            if (css.isEmpty() || !same(parse(url)) || !same(parse(view.getUrl()))) return;
            String origin = start.getScheme().toLowerCase(Locale.ROOT) + "://" + start.getRawAuthority();
            view.evaluateJavascript("(function(){if(location.origin!==new URL("
                + JSONObject.quote(origin) + ").origin)return;const s=document.createElement('style');"
                + "const d=document.getElementById('creator-export-appearance');if(d)d.remove();"
                + "s.id='creator-export-appearance';s.textContent=" + JSONObject.quote(css)
                + ";(document.head||document.documentElement).appendChild(s);})();", null);
          }

          @Override public void onReceivedError(WebView view, WebResourceRequest request,
              WebResourceError error) {
            if (isFinishing() || !request.isForMainFrame()
                || !same(parse(request.getUrl().toString())) || loadError != null) return;
            String url = request.getUrl().toString();
            loadError = new AlertDialog.Builder(WebShellActivity.this)
                .setMessage(snapshot && !hybrid ? "Эта страница не сохранена в офлайн-копии." : "Не удалось открыть страницу. Проверьте подключение и повторите.")
                .setNegativeButton("Закрыть", null)
                .setPositiveButton("Повторить", (dialog, button) -> view.loadUrl(url))
                .create();
            loadError.setOnDismissListener(dialog -> loadError = null);
            loadError.show();
          }

          @Override
          public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            String scheme = r.getUrl().getScheme();
            if ("https".equalsIgnoreCase(scheme)) {
              if (!snapshot) return null;
              if (!same(parse(r.getUrl().toString()))) return OfflineAssets.missing();
              WebResourceResponse saved = offline.intercept(r);
              if (saved != null) return saved;
              // Let WebView perform the actual request, including POST body, TLS and CORS.
              // Never replay a local GET for a write, an authenticated GET or a range request.
              return hybrid ? null : OfflineAssets.missing();
            }
            return new WebResourceResponse(
                "text/plain",
                "utf-8",
                403,
                "Blocked",
                Collections.emptyMap(),
                new ByteArrayInputStream(new byte[0]));
          }
        });
    if (state == null || page.restoreState(state) == null) page.loadUrl(start.toASCIIString());
  }

  private boolean same(URI uri) {
    return SiteOrigin.same(start, uri);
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
    if (fullscreen != null) hideFullscreen();
    else if (page != null && page.canGoBack()) page.goBack();
    else super.onBackPressed();
  }

  private void hideFullscreen() {
    if (fullscreen == null) return;
    frame.removeView(fullscreen);
    fullscreen = null;
    page.setVisibility(View.VISIBLE);
    getWindow().getDecorView().setSystemUiVisibility(savedSystemUi);
    WebChromeClient.CustomViewCallback callback = fullscreenCallback;
    fullscreenCallback = null;
    callback.onCustomViewHidden();
  }

  @Override public void onResume() {
    super.onResume();
    if (page != null) page.onResume();
  }

  @Override public void onPause() {
    hideFullscreen();
    if (page != null) {
      page.onPause();
      // WebView.onPause does not necessarily pause a page's media elements.
      page.evaluateJavascript("document.querySelectorAll('video,audio').forEach(e=>e.pause())", null);
      CookieManager.getInstance().flush();
    }
    super.onPause();
  }

  @Override public void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    if (page != null) page.saveState(state);
  }

  @Override
  public void onDestroy() {
    hideFullscreen();
    if (loadError != null) loadError.dismiss();
    if (page != null) {
      ViewParent parent = page.getParent();
      if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(page);
      page.destroy();
    }
    super.onDestroy();
  }
}

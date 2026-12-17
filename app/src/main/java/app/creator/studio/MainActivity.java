package app.creator.studio;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.util.Log;
import android.view.*;
import android.widget.*;
import app.creator.pack.*;
import java.io.*;
import java.util.concurrent.*;

/**
 * Exactly one explicit export at a time; the user names the destination in Android's document
 * picker.
 */
public final class MainActivity extends Activity {
  static final int EXPORT = 41;
  final ExecutorService worker = Executors.newSingleThreadExecutor();
  EditText url, title;
  TextView status;
  CheckBox remote;
  Button apk, windows;
  ProgressBar spinner;
  boolean busy;
  Site pending;
  boolean wantApk, wantIcon;
  LinearLayout body;

  private int dp(int x) {
    return Math.round(getResources().getDisplayMetrics().density * x);
  }

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setBackgroundColor(0xfff4f4ee);
    body = new LinearLayout(this);
    body.setOrientation(1);
    body.setPadding(dp(24), dp(26), dp(24), dp(24));
    scroll.addView(body);
    scroll.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              i.getSystemWindowInsetLeft(),
              i.getSystemWindowInsetTop(),
              i.getSystemWindowInsetRight(),
              i.getSystemWindowInsetBottom());
          return i;
        });
    setContentView(scroll);
    text("CREATOR / 01", 12, 0xff376354);
    TextView header = text("Сайт в приложение", 30, 0xff19251f);
    header.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    text("Введите ссылку и выберите, какой файл сохранить.", 16, 0xff525c54);
    space(22);
    text("Адрес сайта", 14, 0xff293a30);
    url =
        input("https://example.com", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
    url.setSingleLine(true);
    space(10);
    text("Название", 14, 0xff293a30);
    title =
        input(
            "По умолчанию: имя сайта",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    title.setSingleLine(true);
    space(8);
    remote = new CheckBox(this);
    remote.setText("Взять иконку с сайта");
    remote.setChecked(true);
    body.addView(remote);
    text(
        "Если иконки нет, появится монограмма. Адрес виден в готовом файле: не используйте"
            + " секретные ссылки.",
        13,
        0xff58655c);
    space(22);
    apk = button("Сохранить APK для Android", () -> choose(true));
    windows = button("Сохранить ZIP для Windows", () -> choose(false));
    space(6);
    text(
        "APK подписывается ключом этого телефона. Не удаляйте CreatorApp, если хотите обновлять"
            + " созданные приложения. Для Windows нужен Edge или Chrome.",
        13,
        0xff58655c);
    spinner = new ProgressBar(this);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(24), dp(24));
    lp.topMargin = dp(12);
    body.addView(spinner, lp);
    spinner.setVisibility(View.GONE);
    status = text("", 15, 0xff305544);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    if (b != null) {
      url.setText(b.getString("url", ""));
      title.setText(b.getString("name", ""));
      remote.setChecked(b.getBoolean("icon", true));
      if (b.containsKey("pendingUrl")) {
        pending = new Site(b.getString("pendingUrl"), b.getString("pendingTitle"));
        wantApk = b.getBoolean("apk");
        wantIcon = b.getBoolean("fetch");
        setBusy(true);
      }
    }
  }

  private void space(int h) {
    Space v = new Space(this);
    body.addView(v, new LinearLayout.LayoutParams(1, dp(h)));
  }

  private TextView text(String s, int size, int color) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setPadding(0, dp(3), 0, dp(3));
    body.addView(t);
    return t;
  }

  private EditText input(String hint, int type) {
    EditText e = new EditText(this);
    e.setInputType(type);
    e.setHint(hint);
    e.setTextSize(17);
    e.setMinHeight(dp(52));
    body.addView(e);
    return e;
  }

  private Button button(String label, Runnable task) {
    Button b = new Button(this);
    b.setText(label);
    b.setAllCaps(false);
    b.setMinHeight(dp(50));
    b.setOnClickListener(v -> task.run());
    body.addView(b);
    return b;
  }

  private void setBusy(boolean yes) {
    busy = yes;
    apk.setEnabled(!yes);
    windows.setEnabled(!yes);
    remote.setEnabled(!yes);
    url.setEnabled(!yes);
    title.setEnabled(!yes);
    spinner.setVisibility(yes ? View.VISIBLE : View.GONE);
  }

  private void choose(boolean android) {
    if (busy) return;
    try {
      pending = new Site(url.getText().toString(), title.getText().toString());
    } catch (IllegalArgumentException ex) {
      status.setText(ex.getMessage());
      return;
    }
    wantApk = android;
    wantIcon = remote.isChecked();
    String stem = pending.label.replaceAll("[^\\p{L}\\p{N}._-]+", "_");
    if (stem.isEmpty()) stem = "Site";
    Intent i =
        new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(android ? "application/vnd.android.package-archive" : "application/zip")
            .putExtra(Intent.EXTRA_TITLE, stem + (android ? ".apk" : "-windows.zip"));
    setBusy(true);
    try {
      startActivityForResult(i, EXPORT);
    } catch (ActivityNotFoundException e) {
      pending = null;
      setBusy(false);
      status.setText("Системный диалог сохранения недоступен.");
    }
  }

  @Override
  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putString("url", url.getText().toString());
    b.putString("name", title.getText().toString());
    b.putBoolean("icon", remote.isChecked());
    if (pending != null) {
      b.putString("pendingUrl", pending.url);
      b.putString("pendingTitle", pending.label);
      b.putBoolean("apk", wantApk);
      b.putBoolean("fetch", wantIcon);
    }
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != EXPORT) return;
    Site site = pending;
    pending = null;
    if (result != RESULT_OK || data == null || data.getData() == null || site == null) {
      setBusy(false);
      status.setText("");
      return;
    }
    Uri target = data.getData();
    boolean android = wantApk, icon = wantIcon;
    status.setText(icon ? "Получаю иконку…" : "Готовлю файл…");
    worker.execute(
        () -> {
          File out = null;
          String msg;
          try {
            Artwork.Art art = Artwork.get(site, icon);
            runOnUiThread(
                () -> {
                  if (!isDestroyed())
                    status.setText(
                        android
                            ? "Собираю и проверяю подпись APK…"
                            : "Собираю приложение для Windows…");
                });
            out = File.createTempFile("site-export-", android ? ".apk" : ".zip", getCacheDir());
            if (android) {
              LocalSigner signer = LocalSigner.open();
              try (InputStream in = getAssets().open("shell.bin")) {
                Exporter.android(in, site, art.png, getCacheDir(), out, signer.key, signer.cert);
              }
            } else {
              try (InputStream in = getAssets().open("desktop.bin");
                  OutputStream f = new FileOutputStream(out)) {
                Exporter.windows(in, site, art.png, f);
              }
            }
            try (OutputStream dst = getContentResolver().openOutputStream(target, "wt");
                InputStream f = new FileInputStream(out)) {
              if (dst == null) throw new IOException("Хранилище недоступно.");
              byte[] buf = new byte[32768];
              for (int n; (n = f.read(buf)) != -1; ) dst.write(buf, 0, n);
            }
            msg =
                (android
                        ? "APK подписан и сохранён."
                        : "ZIP сохранён. Распакуйте и откройте OpenSite.exe.")
                    + (icon && !art.downloaded ? " Иконка заменена монограммой." : "");
          } catch (Exception | LinkageError e) {
            Log.w("CreatorApp", "Export failed: " + e.getClass().getSimpleName());
            msg =
                "Не удалось сохранить файл: "
                    + (e.getLocalizedMessage() == null
                        ? e.getClass().getSimpleName()
                        : e.getLocalizedMessage());
          } finally {
            if (out != null) out.delete();
          }
          String done = msg;
          runOnUiThread(
              () -> {
                if (!isDestroyed()) {
                  setBusy(false);
                  status.setText(done);
                }
              });
        });
  }

  @Override
  public void onDestroy() {
    worker.shutdown();
    super.onDestroy();
  }
}

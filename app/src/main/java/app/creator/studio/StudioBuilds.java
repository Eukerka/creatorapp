package app.creator.studio;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.Log;
import app.creator.pack.Exporter;
import app.creator.pack.OfflineSnapshot;
import app.creator.pack.Site;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One in-flight build/save per process; can outlive a rotated Studio Activity. */
final class StudioBuilds {
  private static final long FILE_GRACE_MS = 24 * 60 * 60 * 1000L;
  private static StudioBuilds instance;

  static StudioBuilds get(Context context) {
    if (instance == null) instance = new StudioBuilds(context.getApplicationContext());
    return instance;
  }

  private final Context app;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final SharedPreferences prefs;
  private final File exports;
  private final EnumMap<StudioArtifact.Type, StudioArtifact> latest =
      new EnumMap<>(StudioArtifact.Type.class);

  // The fields and listener are used only on the main thread.
  private Runnable listener;
  private String message = "";
  private boolean busy;
  private boolean error;

  private StudioBuilds(Context app) {
    this.app = app;
    exports = new File(app.getFilesDir(), "exports");
    prefs = app.getSharedPreferences("studio_results", Context.MODE_PRIVATE);
    for (StudioArtifact.Type t : StudioArtifact.Type.values()) {
      StudioArtifact a = StudioArtifact.decode(prefs.getString(t.name(), null));
      if (a != null && a.type == t && exists(a)) latest.put(t, a);
    }
    worker.execute(this::prune);
  }

  void attach(Runnable change) {
    listener = change;
    change.run();
  }

  void detach(Runnable change) {
    if (listener == change) listener = null;
  }

  boolean busy() {
    return busy;
  }

  boolean error() {
    return error;
  }

  String message() {
    return message;
  }

  static final class OfflineStats {
    final int files, omitted;
    final long bytes;

    OfflineStats(int files, int omitted, long bytes) {
      this.files = files;
      this.omitted = omitted;
      this.bytes = bytes;
    }
  }

  OfflineStats offlineStats(StudioArtifact artifact) {
    String key = artifact.type.name();
    if (!artifact.encode().equals(prefs.getString(key, null))) return null;
    int count = prefs.getInt(key + "_offline_files", 0);
    return count == 0
        ? null
        : new OfflineStats(
            count,
            prefs.getInt(key + "_offline_skipped", 0),
            prefs.getLong(key + "_offline_bytes", 0));
  }

  boolean exists(StudioArtifact a) {
    return a != null && file(a).isFile() && file(a).length() > 0;
  }

  StudioArtifact latest(StudioArtifact.Type type) {
    StudioArtifact a = latest.get(type);
    return exists(a) ? a : null;
  }

  File file(StudioArtifact a) {
    return a.resolve(exports);
  }

  void status(String msg, boolean failed) {
    message = msg;
    error = failed;
    dispatch();
  }

  void generate(Site site, StudioArtifact.Type type, boolean icon, String css, boolean offline) {
    if (busy) return;
    busy = true;
    status(offline ? "Сохраняю офлайн-копию…" : "Подготавливаю приложение…", false);
    worker.execute(
        () -> {
          File temp = null;
          File output = null;
          boolean published = false;
          try {
            OfflineSnapshot snapshot = null;
            if (offline) {
              try {
                snapshot = OfflineCapture.capture(site);
              } catch (IOException e) {
                Log.w("CreatorApp", "Offline copy failed: " + e.getClass().getSimpleName());
                finish(
                    "Не удалось сохранить офлайн-копию. Проверьте ссылку или соберите без неё.",
                    true);
                return;
              }
            }
            if (icon) progress("Загружаю иконку сайта…");
            Artwork.Art art = Artwork.get(site, icon);
            temp = File.createTempFile("creator-export-", ".tmp", app.getCacheDir());
            if (type == StudioArtifact.Type.ANDROID) {
              progress("Собираю и подписываю APK…");
              LocalSigner signer = LocalSigner.open();
              try (InputStream template = app.getAssets().open("shell.bin")) {
                Exporter.android(
                    template,
                    site,
                    art.png,
                    app.getCacheDir(),
                    temp,
                    signer.key,
                    signer.cert,
                    css,
                    snapshot);
              }
            } else {
              progress("Собираю приложение для Windows…");
              try (InputStream template = app.getAssets().open("desktop.bin");
                  OutputStream dst = new FileOutputStream(temp)) {
                Exporter.windows(template, site, art.png, dst, css, snapshot);
              }
            }
            StudioArtifact a = StudioArtifact.create(type, site.label);
            output = file(a);
            File dir = output.getParentFile();
            if ((!dir.mkdirs() && !dir.isDirectory()) || temp.length() == 0)
              throw new IOException("Недоступно хранилище CreatorApp.");
            Files.move(temp.toPath(), output.toPath(), StandardCopyOption.ATOMIC_MOVE);
            String record = type.name();
            SharedPreferences.Editor saved = prefs.edit().putString(record, a.encode());
            saved.putInt(record + "_offline_files", snapshot == null ? 0 : snapshot.fileCount());
            saved.putInt(
                record + "_offline_skipped", snapshot == null ? 0 : snapshot.omittedCount());
            saved.putLong(record + "_offline_bytes", snapshot == null ? 0 : snapshot.byteCount());
            if (!saved.commit()) throw new IOException("Не удалось записать сведения о сборке.");
            published = true;
            String detail =
                icon && !art.downloaded ? "Вместо иконки сайта использована монограмма." : "";
            ui.post(
                () -> {
                  latest.put(type, a);
                  busy = false;
                  status(detail, false);
                });
            prune();
          } catch (Exception | LinkageError e) {
            Log.w("CreatorApp", "Build failed: " + e.getClass().getSimpleName());
            finish("Не удалось создать файл. Попробуйте ещё раз.", true);
          } finally {
            if (temp != null) temp.delete();
            if (!published && output != null) {
              output.delete();
              output.getParentFile().delete();
            }
          }
        });
  }

  void save(StudioArtifact a, Uri target) {
    if (busy || !exists(a)) return;
    if (!ContentResolver.SCHEME_CONTENT.equals(target.getScheme())) {
      status("Это место сохранения недоступно.", true);
      return;
    }
    busy = true;
    status("Сохраняю копию…", false);
    worker.execute(
        () -> {
          try {
            ContentResolver resolver = app.getContentResolver();
            try (InputStream in = new FileInputStream(file(a));
                OutputStream out = resolver.openOutputStream(target, "wt")) {
              if (out == null) throw new IOException("Хранилище недоступно.");
              byte[] buf = new byte[32768];
              for (int n; (n = in.read(buf)) != -1; ) out.write(buf, 0, n);
            }
            String name = outputName(resolver, target, a.filename);
            finish("Сохранено: " + name, false);
          } catch (IOException | RuntimeException e) {
            Log.w("CreatorApp", "Save failed: " + e.getClass().getSimpleName());
            finish("Не удалось сохранить копию. Выберите другое место.", true);
          }
        });
  }

  private static String outputName(ContentResolver resolver, Uri target, String fallback) {
    try (Cursor c =
        resolver.query(target, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      if (c != null && c.moveToFirst()) {
        String n = c.getString(0);
        if (n != null && !n.isEmpty() && n.length() <= 150 && !n.matches(".*[\\p{Cntrl}].*"))
          return n;
      }
    } catch (RuntimeException ignored) {
      // The copy already succeeded; the optional display name is not required.
    }
    return fallback;
  }

  private void prune() {
    long cutoff = System.currentTimeMillis() - FILE_GRACE_MS;
    File[] folders = exports.listFiles();
    if (folders == null) return;
    String keepApk = prefs.getString(StudioArtifact.Type.ANDROID.name(), "");
    String keepZip = prefs.getString(StudioArtifact.Type.WINDOWS.name(), "");
    for (File folder : folders) {
      String id = folder.getName();
      // Keep newly shared files readable for recipients even if a new export is built.
      if (!StudioArtifact.isExportId(id)
          || folder.lastModified() >= cutoff
          || keepApk.startsWith(id + "/")
          || keepZip.startsWith(id + "/")) continue;
      File[] children = folder.listFiles();
      if (children != null) for (File f : children) if (f.isFile()) f.delete();
      folder.delete();
    }
  }

  private void progress(String s) {
    ui.post(() -> status(s, false));
  }

  private void finish(String s, boolean failure) {
    ui.post(
        () -> {
          busy = false;
          status(s, failure);
        });
  }

  private void dispatch() {
    if (listener != null) listener.run();
  }
}

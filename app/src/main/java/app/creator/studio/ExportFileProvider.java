package app.creator.studio;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;

/** A non-exported, read-only provider for completed files, never for a directory or a build key. */
public final class ExportFileProvider extends ContentProvider {
  private static final String SCHEME = "content";

  static Uri contentUri(Context context, StudioArtifact a) {
    return new Uri.Builder()
        .scheme(SCHEME)
        .authority(context.getPackageName() + ".exports")
        .appendPath(a.id)
        .appendPath(a.filename)
        .build();
  }

  @Override
  public boolean onCreate() {
    return true;
  }

  private StudioArtifact decode(Uri uri) {
    Context context = getContext();
    if (context == null
        || !SCHEME.equals(uri.getScheme())
        || !(context.getPackageName() + ".exports").equals(uri.getAuthority())) return null;
    List<String> part = uri.getPathSegments();
    if (part.size() != 2) return null;
    StudioArtifact a = StudioArtifact.decode(part.get(0) + "/" + part.get(1));
    return a != null && contentUri(context, a).equals(uri) ? a : null;
  }

  private File exportedFile(StudioArtifact a) throws FileNotFoundException {
    Context context = getContext();
    if (a == null || context == null) throw new FileNotFoundException();
    try {
      File root = new File(context.getFilesDir(), "exports").getCanonicalFile();
      File file = a.resolve(root);
      if (file.equals(file.getCanonicalFile()) && file.isFile() && file.length() > 0) return file;
    } catch (IOException ignored) {
      // Invalid files and paths are indistinguishable to recipients.
    }
    throw new FileNotFoundException();
  }

  @Override
  public String getType(Uri uri) {
    // Don't disclose whether an entry exists to a caller only resolving its MIME type.
    StudioArtifact a = decode(uri);
    return a == null ? null : a.type.mime;
  }

  @Override
  public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
    StudioArtifact artifact = decode(uri);
    String[] cols =
        projection == null
            ? new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
            : projection;
    MatrixCursor c = new MatrixCursor(cols, 1);
    try {
      File file = exportedFile(artifact);
      Object[] row = new Object[cols.length];
      for (int i = 0; i < cols.length; i++) {
        if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = artifact.filename;
        else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = file.length();
      }
      c.addRow(row);
    } catch (FileNotFoundException ignored) {
      // A stale intent behaves like an empty result.
    }
    return c;
  }

  @Override
  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    if (!"r".equals(mode)) throw new FileNotFoundException("Read-only.");
    return ParcelFileDescriptor.open(
        exportedFile(decode(uri)), ParcelFileDescriptor.MODE_READ_ONLY);
  }

  @Override
  public Uri insert(Uri uri, ContentValues values) {
    throw new UnsupportedOperationException("Read-only.");
  }

  @Override
  public int update(Uri uri, ContentValues values, String selection, String[] args) {
    throw new UnsupportedOperationException("Read-only.");
  }

  @Override
  public int delete(Uri uri, String selection, String[] args) {
    throw new UnsupportedOperationException("Read-only.");
  }
}

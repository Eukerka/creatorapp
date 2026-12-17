package app.creator.studio;

import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import java.io.File;
import java.util.List;

/**
 * Only the platform package installer or the recipient chosen in Android's Sharesheet gets a URI.
 */
final class ExportActions {
  private ExportActions() {}

  static Uri attachment(Context context, StudioArtifact artifact, File file) {
    Uri uri = ExportFileProvider.contentUri(context, artifact);
    File folder = file.getParentFile();
    if (folder != null) folder.setLastModified(System.currentTimeMillis());
    return uri;
  }

  static Intent share(StudioArtifact artifact, Uri uri) {
    Intent send =
        new Intent(Intent.ACTION_SEND)
            .setType(artifact.type.mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    send.setClipData(ClipData.newRawUri(artifact.filename, uri));
    return Intent.createChooser(send, "Поделиться файлом");
  }

  static Intent createDocument(StudioArtifact artifact) {
    return new Intent(Intent.ACTION_CREATE_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType(artifact.type.mime)
        .putExtra(Intent.EXTRA_TITLE, artifact.filename);
  }

  @SuppressWarnings("deprecation") // Explicit user-confirmed viewer contract also on API 26–28.
  static Intent install(PackageManager packages, StudioArtifact artifact, Uri uri) {
    if (artifact.type != StudioArtifact.Type.ANDROID || !"content".equals(uri.getScheme()))
      return null;
    for (String action : new String[] {Intent.ACTION_INSTALL_PACKAGE, Intent.ACTION_VIEW}) {
      Intent request =
          new Intent(action)
              .setDataAndType(uri, StudioArtifact.Type.ANDROID.mime)
              .putExtra(Intent.EXTRA_RETURN_RESULT, true)
              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      request.setClipData(ClipData.newRawUri(artifact.filename, uri));
      List<ResolveInfo> matches =
          packages.queryIntentActivities(request, PackageManager.MATCH_DEFAULT_ONLY);
      for (ResolveInfo match : matches) {
        ActivityInfo activity = match.activityInfo;
        if (activity != null
            && activity.applicationInfo != null
            && activity.exported
            && (activity.applicationInfo.flags
                    & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))
                != 0
            && packages.checkPermission(
                    android.Manifest.permission.INSTALL_PACKAGES, activity.packageName)
                == PackageManager.PERMISSION_GRANTED)
          return request.setComponent(new ComponentName(activity.packageName, activity.name));
      }
    }
    return null;
  }
}

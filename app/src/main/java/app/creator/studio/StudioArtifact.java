package app.creator.studio;

import java.io.File;
import java.util.UUID;
import java.util.regex.Pattern;

/** Only completed exports live in the provider root; identity is never a user-supplied path. */
final class StudioArtifact {
  enum Type {
    ANDROID("application/vnd.android.package-archive", ".apk"),
    WINDOWS("application/zip", "-windows.zip");

    final String mime;
    final String suffix;

    Type(String mime, String suffix) {
      this.mime = mime;
      this.suffix = suffix;
    }
  }

  private static final Pattern ID = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
  private static final Pattern FILE = Pattern.compile("[\\p{L}\\p{N}_][\\p{L}\\p{N}._-]{0,80}");
  final Type type;
  final String id;
  final String filename;

  private StudioArtifact(Type type, String id, String filename) {
    this.type = type;
    this.id = id;
    this.filename = filename;
  }

  static StudioArtifact create(Type type, String label) {
    String stem = label.replaceAll("[^\\p{L}\\p{N}._-]+", "_");
    stem = stem.replaceAll("^[._-]+|[._-]+$", "");
    if (stem.isEmpty()) stem = "Site";
    int count = stem.codePointCount(0, stem.length());
    if (count > 48) stem = stem.substring(0, stem.offsetByCodePoints(0, 48));
    return new StudioArtifact(type, UUID.randomUUID().toString(), stem + type.suffix);
  }

  static boolean isExportId(String id) {
    return ID.matcher(id).matches();
  }

  static StudioArtifact decode(String relativePath) {
    if (relativePath == null) return null;
    String[] part = relativePath.split("/", -1);
    if (part.length != 2 || !isExportId(part[0]) || !FILE.matcher(part[1]).matches()) return null;
    for (Type type : Type.values()) {
      if (part[1].length() > type.suffix.length() && part[1].endsWith(type.suffix))
        return new StudioArtifact(type, part[0], part[1]);
    }
    return null;
  }

  String encode() {
    return id + "/" + filename;
  }

  File resolve(File root) {
    return new File(new File(root, id), filename);
  }
}

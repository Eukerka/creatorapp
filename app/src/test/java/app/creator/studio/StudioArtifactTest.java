package app.creator.studio;

import static org.junit.Assert.*;

import java.io.File;
import org.junit.Test;

public final class StudioArtifactTest {
  @Test
  public void decodesOnlyGeneratedRelativePaths() {
    StudioArtifact apk = StudioArtifact.create(StudioArtifact.Type.ANDROID, "Моя студия");
    StudioArtifact restored = StudioArtifact.decode(apk.encode());
    assertNotNull(restored);
    assertEquals("Моя_студия.apk", restored.filename);
    assertEquals(StudioArtifact.Type.ANDROID, restored.type);
    assertEquals(new File("exports", apk.encode()), restored.resolve(new File("exports")));
    StudioArtifact zip = StudioArtifact.create(StudioArtifact.Type.WINDOWS, "Site");
    assertEquals("Site-windows.zip", StudioArtifact.decode(zip.encode()).filename);
  }

  @Test
  public void filenameCannotEscapeItsUniqueFolder() {
    StudioArtifact a = StudioArtifact.create(StudioArtifact.Type.ANDROID, " ..\\../😀");
    assertEquals("Site.apk", a.filename);
    assertNull(StudioArtifact.decode("../Safe.apk"));
    assertNull(StudioArtifact.decode(a.id + "/../escape.apk"));
    assertNull(StudioArtifact.decode(a.id + "/..\\escape.apk"));
    assertNull(StudioArtifact.decode(a.id + "//escape.apk"));
    assertNull(StudioArtifact.decode(a.id + "/.hidden.apk"));
    assertNull(StudioArtifact.decode(a.id + "/escape.exe"));
    assertNull(StudioArtifact.decode(a.id + "/.apk"));
    assertNull(StudioArtifact.decode(a.id + "/../"));
    assertNull(StudioArtifact.decode(null));
  }
}

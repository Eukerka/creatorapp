package app.creator.runtime;

import org.junit.Test;
import static org.junit.Assert.*;

public final class OfflineAssetsTest {
  @Test public void absentOfflineDirectoryDoesNotCrashAnOnlineApp() {
    assertFalse(OfflineAssets.hasIndex(null));
    assertFalse(OfflineAssets.hasIndex(new String[0]));
    assertFalse(OfflineAssets.hasIndex(new String[] { "other.tsv" }));
    assertTrue(OfflineAssets.hasIndex(new String[] { "files", "index.tsv" }));
  }
}

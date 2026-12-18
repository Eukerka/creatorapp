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
  @Test public void onlyOrdinaryGetsCanBeReplayed() {
    assertTrue(OfflineAssets.canReplay("GET", java.util.Collections.emptyMap()));
    assertFalse(OfflineAssets.canReplay("POST", java.util.Collections.emptyMap()));
    assertFalse(OfflineAssets.canReplay("GET", java.util.Collections.singletonMap("authorization", "secret")));
    assertFalse(OfflineAssets.canReplay("GET", java.util.Collections.singletonMap("RANGE", "bytes=0-99")));
  }
}

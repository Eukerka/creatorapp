package app.creator.studio;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Exercises the actual launcher, its window and its real resources, not just a state helper. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 35})
public final class LauncherStartupTest {
  private static void collect(View view, List<View> out) {
    out.add(view);
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
    }
  }

  private static <T extends View> T widget(MainActivity activity, Class<T> kind, String text) {
    List<View> views = new ArrayList<>();
    collect(activity.findViewById(android.R.id.content), views);
    for (View view : views) {
      if (!kind.isInstance(view)) continue;
      if (text == null || (view instanceof TextView && text.contentEquals(((TextView) view).getText())))
        return kind.cast(view);
    }
    throw new AssertionError("Missing: " + kind + " " + text);
  }

  @Test public void actualLauncherOpensWithOnlineDefault() {
    try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      MainActivity screen = controller.get();
      assertTrue(widget(screen, TextView.class, "Создать APK").isEnabled());
      assertFalse(widget(screen, Switch.class, "Сохранить офлайн-версию?").isChecked());
    }
  }

  @Test @Config(qualifiers="night") public void recreatedScreenRestoresOnlyTheChosenAddress() {
    String address = "https://example.com/a";
    Bundle saved = new Bundle();
    try (ActivityController<MainActivity> first = Robolectric.buildActivity(MainActivity.class).setup()) {
      MainActivity screen = first.get();
      widget(screen, EditText.class, null).setText(address);
      Switch offline = widget(screen, Switch.class, "Сохранить офлайн-версию?");
      offline.performClick();
      assertTrue(offline.isChecked());
      first.pause().saveInstanceState(saved);
    }
    try (ActivityController<MainActivity> second = Robolectric.buildActivity(MainActivity.class).setup(saved)) {
      MainActivity screen = second.get();
      EditText url = widget(screen, EditText.class, null);
      Switch offline = widget(screen, Switch.class, "Сохранить офлайн-версию?");
      assertEquals(address, url.getText().toString());
      assertTrue(offline.isChecked());
      url.setText("https://example.org/");
      assertFalse(offline.isChecked());
    }
  }
}

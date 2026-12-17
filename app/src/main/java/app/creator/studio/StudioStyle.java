package app.creator.studio;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class StudioStyle {
  private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
  private final Context c;
  final int background,
      panel,
      input,
      outline,
      text,
      muted,
      accent,
      onAccent,
      accentPanel,
      ripple,
      error,
      green;

  StudioStyle(Context c) {
    this.c = c;
    background = c.getColor(R.color.studio_background);
    panel = c.getColor(R.color.studio_panel);
    input = c.getColor(R.color.studio_input);
    outline = c.getColor(R.color.studio_outline);
    text = c.getColor(R.color.studio_text);
    muted = c.getColor(R.color.studio_muted);
    accent = c.getColor(R.color.studio_accent);
    onAccent = c.getColor(R.color.studio_on_accent);
    accentPanel = c.getColor(R.color.studio_accent_panel);
    ripple = c.getColor(R.color.studio_ripple);
    error = c.getColor(R.color.studio_error);
    green = c.getColor(R.color.studio_green);
  }

  int dp(float x) {
    return Math.round(x * c.getResources().getDisplayMetrics().density);
  }

  GradientDrawable shape(int color, int line, int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    if (line != Color.TRANSPARENT) d.setStroke(dp(1), line);
    return d;
  }

  Drawable touch(int fill, int line, int radius) {
    return new RippleDrawable(
        ColorStateList.valueOf(ripple), shape(fill, line, radius), shape(Color.WHITE, 0, radius));
  }

  Drawable field() {
    StateListDrawable d = new StateListDrawable();
    d.addState(new int[] {android.R.attr.state_focused}, shape(input, accent, 12));
    d.addState(new int[0], shape(input, outline, 12));
    return d;
  }

  LinearLayout column() {
    LinearLayout l = new LinearLayout(c);
    l.setOrientation(LinearLayout.VERTICAL);
    return l;
  }

  LinearLayout row() {
    LinearLayout l = new LinearLayout(c);
    l.setOrientation(LinearLayout.HORIZONTAL);
    l.setGravity(Gravity.CENTER_VERTICAL);
    l.setBaselineAligned(false);
    return l;
  }

  TextView label(String value, int sizeSp, int color, boolean medium) {
    TextView t = new TextView(c);
    t.setText(value);
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
    t.setTextColor(color);
    if (medium) t.setTypeface(MEDIUM);
    return t;
  }

  Button button(String text, int size, Runnable click) {
    Button b = new Button(c);
    b.setAllCaps(false);
    b.setText(text);
    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
    b.setTypeface(MEDIUM);
    b.setLetterSpacing(0);
    b.setMinWidth(0);
    b.setMinimumWidth(0);
    b.setMinHeight(dp(48));
    b.setMinimumHeight(dp(48));
    b.setStateListAnimator(null);
    b.setPadding(dp(8), dp(6), dp(8), dp(6));
    b.setOnClickListener(v -> click.run());
    paintButton(b, false, false);
    return b;
  }

  void paintButton(Button b, boolean primary, boolean selected) {
    int fill = primary ? accent : selected ? accentPanel : panel;
    int line = primary ? Color.TRANSPARENT : selected ? accent : outline;
    int fg = primary ? onAccent : selected ? accent : text;
    b.setTextColor(
        new ColorStateList(
            new int[][] {new int[] {-android.R.attr.state_enabled}, new int[0]},
            new int[] {muted, fg}));
    StateListDrawable shape = new StateListDrawable();
    shape.addState(new int[] {-android.R.attr.state_enabled}, shape(input, outline, 12));
    shape.addState(new int[0], touch(fill, line, 12));
    b.setBackground(shape);
  }
}

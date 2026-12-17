package app.creator.studio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import app.creator.pack.Site;

/** Compose a website wrapper, then choose what to do with the finished file. */
public final class MainActivity extends Activity {
  private static final int SAVE = 41;
  private static final int EDIT_COLORS = 42;
  private static final int ALLOW_INSTALL = 43;
  private static final int INSTALL = 44;
  private static final String SITE_URL = "site_url";
  private static final String SITE_CSS = "site_css";
  private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
  private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
  private static final int CSS_LIMIT = 16384;

  private StudioBuilds builds;
  private StudioStyle style;
  private ScrollView scroll;
  private LinearLayout body, result, statusRow;
  private EditText url, title;
  private Switch useIcon, offline;
  private Button androidFormat, windows, editColors, build, install, share, save;
  private TextView status, resultFilename, resultInfo, formatInfo;
  private ProgressBar spinner;

  private StudioArtifact.Type type = StudioArtifact.Type.ANDROID;
  private StudioArtifact saving, allowingInstall;
  private boolean installing;
  private String editorUrl = "", cssUrl = "", css = "", offlineUrl = "";
  private boolean holdingOffline, wasBusy;
  private String lastResult = "";
  private final Runnable changed = this::render;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    style = new StudioStyle(this);
    builds = StudioBuilds.get(this);
    setupWindow();
    buildUi();
    if (state != null) {
      url.setText(state.getString("url", ""));
      title.setText(state.getString("title", ""));
      useIcon.setChecked(state.getBoolean("useIcon", true));
      type =
          state.getBoolean("windows") ? StudioArtifact.Type.WINDOWS : StudioArtifact.Type.ANDROID;
      css = state.getString("css", "");
      cssUrl = state.getString("cssUrl", "");
      offlineUrl = state.getString("offlineUrl", "");
      editorUrl = state.getString("editorUrl", "");
      saving = StudioArtifact.decode(state.getString("saving"));
      allowingInstall = StudioArtifact.decode(state.getString("allowingInstall"));
      installing = state.getBoolean("installing");
    }
    refreshOptions();
    render();
  }

  private void setupWindow() {
    boolean dark =
        (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
    if (Build.VERSION.SDK_INT >= 30) {
      getWindow().setDecorFitsSystemWindows(false);
      WindowInsetsController controller = getWindow().getInsetsController();
      if (controller != null) {
        int mask =
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        controller.setSystemBarsAppearance(dark ? 0 : mask, mask);
      }
    } else {
      int flags =
          View.SYSTEM_UI_FLAG_LAYOUT_STABLE
              | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
              | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
      if (!dark)
        flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
      getWindow().getDecorView().setSystemUiVisibility(flags);
    }
    getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
    getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
    getWindow()
        .setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
  }

  private void markHeading(View view) {
    if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
  }

  private void buildUi() {
    scroll = new ScrollView(this);
    scroll.setBackgroundColor(style.background);
    scroll.setFillViewport(true);
    scroll.setClipToPadding(true);
    scroll.setOnApplyWindowInsetsListener(
        (view, insets) -> {
          if (Build.VERSION.SDK_INT >= 30) {
            Insets system =
                insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Insets keyboard = insets.getInsets(WindowInsets.Type.ime());
            view.setPadding(
                system.left, system.top, system.right, Math.max(system.bottom, keyboard.bottom));
            return WindowInsets.CONSUMED;
          }
          view.setPadding(
              insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
              insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
          return insets.consumeSystemWindowInsets();
        });
    FrameLayout stage = new FrameLayout(this);
    scroll.addView(stage, new ScrollView.LayoutParams(MATCH, WRAP));
    body =
        new LinearLayout(this) {
          @Override
          protected void onMeasure(int width, int height) {
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(
                    Math.min(MeasureSpec.getSize(width), style.dp(544)), MeasureSpec.EXACTLY),
                height);
          }
        };
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(style.dp(20), style.dp(16), style.dp(20), style.dp(24));
    body.setFocusableInTouchMode(true);
    stage.addView(
        body, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

    LinearLayout brand = style.row();
    ImageView mark = new ImageView(this);
    mark.setImageResource(R.drawable.studio);
    brand.addView(mark, new LinearLayout.LayoutParams(style.dp(30), style.dp(30)));
    TextView wordmark = style.label("CreatorApp", 16, style.text, true);
    add(brand, wordmark, 0, 0, WRAP);
    ((LinearLayout.LayoutParams) wordmark.getLayoutParams()).leftMargin = style.dp(8);
    add(body, brand, 0, 7, MATCH);
    TextView headline = style.label("Сайт в приложение", 29, style.text, true);
    markHeading(headline);
    add(body, headline, 0, 14, MATCH);

    LinearLayout siteCard = card(16);
    url =
        field(
            siteCard,
            "Ссылка",
            "https://example.com",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
            2048);
    url.setImeOptions(EditorInfo.IME_ACTION_NEXT);
    title =
        field(
            siteCard,
            "Название",
            "По умолчанию: имя сайта",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            96);
    url.setNextFocusForwardId(title.getId());
    title.setImeOptions(EditorInfo.IME_ACTION_DONE);
    title.setOnEditorActionListener(
        (v, action, event) -> {
          if (action != EditorInfo.IME_ACTION_DONE) return false;
          dismissKeyboard();
          return true;
        });
    useIcon = option(siteCard, "Иконка с сайта", null);
    useIcon.setChecked(true);
    add(body, siteCard, 0, 10, MATCH);

    LinearLayout opts = card(10);
    editColors = style.button("Цвета сайта   ›", 15, this::openEditor);
    editColors.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
    editColors.setBackground(style.touch(style.panel, 0, 9));
    editColors.setTextColor(style.text);
    editColors.setPadding(style.dp(6), style.dp(3), style.dp(6), style.dp(3));
    add(opts, editColors, 0, 1, MATCH);
    View divider = new View(this);
    divider.setBackgroundColor(style.outline);
    opts.addView(divider, new LinearLayout.LayoutParams(MATCH, style.dp(1)));
    offline = option(opts, "Сохранить сайт офлайн", "Для публичных статических сайтов");
    offline.setOnCheckedChangeListener((v, checked) -> onOfflineToggle(checked));
    add(body, opts, 0, 16, MATCH);

    TextView format = style.label("Формат", 14, style.text, true);
    markHeading(format);
    add(body, format, 0, 5, MATCH);
    LinearLayout formats = style.row();
    androidFormat = style.button("Android  ·  APK", 14, () -> select(StudioArtifact.Type.ANDROID));
    windows = style.button("Windows  ·  ZIP", 14, () -> select(StudioArtifact.Type.WINDOWS));
    pair(formats, androidFormat, windows);
    add(body, formats, 0, 5, MATCH);
    formatInfo = style.label("", 12, style.muted, false);
    add(body, formatInfo, 0, 10, MATCH);

    build = style.button("Создать APK", 16, this::startBuild);
    style.paintButton(build, true, false);
    build.setMinHeight(style.dp(50));
    add(body, build, 0, 2, MATCH);

    statusRow = style.row();
    spinner = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
    spinner.setIndeterminateTintList(ColorStateList.valueOf(style.accent));
    LinearLayout.LayoutParams spin = new LinearLayout.LayoutParams(style.dp(18), style.dp(18));
    spin.setMarginEnd(style.dp(9));
    statusRow.addView(spinner, spin);
    status = style.label("", 13, style.muted, false);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    statusRow.addView(status, new LinearLayout.LayoutParams(0, WRAP, 1f));
    add(body, statusRow, 8, 3, MATCH);

    result = card(13);
    TextView resultTitle = style.label("Последняя сборка", 13, style.green, true);
    markHeading(resultTitle);
    add(result, resultTitle, 0, 2, MATCH);
    resultFilename = style.label("", 17, style.text, true);
    resultFilename.setMaxLines(1);
    resultFilename.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    add(result, resultFilename, 0, 1, MATCH);
    resultInfo = style.label("", 12, style.muted, false);
    add(result, resultInfo, 0, 8, MATCH);
    install = style.button("Установить", 15, this::requestInstall);
    style.paintButton(install, true, false);
    add(result, install, 0, 7, MATCH);
    LinearLayout actions = style.row();
    share = style.button("Поделиться", 14, this::shareFile);
    save = style.button("Сохранить как…", 14, this::saveFile);
    pair(actions, share, save);
    add(result, actions, 0, 0, MATCH);
    add(body, result, 10, 5, MATCH);

    TextView privacy =
        style.label(
            "Адрес сайта виден в готовом файле. Не используйте секретные ссылки.",
            12,
            style.muted,
            false);
    add(body, privacy, 9, 0, MATCH);
    url.addTextChangedListener(
        new TextWatcher() {
          @Override
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          @Override
          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          @Override
          public void afterTextChanged(Editable s) {
            refreshOptions();
          }
        });
    setContentView(scroll);
    body.requestFocus();
  }

  private EditText field(LinearLayout parent, String label, String hint, int inputType, int limit) {
    TextView caption = style.label(label, 14, style.text, true);
    add(parent, caption, parent.getChildCount() == 0 ? 0 : 7, 2, MATCH);
    EditText e = new EditText(this);
    e.setId(View.generateViewId());
    caption.setLabelFor(e.getId());
    e.setSingleLine(true);
    e.setInputType(inputType);
    e.setFilters(new InputFilter[] {new InputFilter.LengthFilter(limit)});
    e.setHint(hint);
    e.setTextColor(style.text);
    e.setHintTextColor(style.muted);
    e.setTextSize(15);
    e.setMinHeight(style.dp(48));
    e.setBackground(style.field());
    e.setPadding(style.dp(12), style.dp(7), style.dp(12), style.dp(7));
    add(parent, e, 0, 0, MATCH);
    return e;
  }

  private Switch option(LinearLayout parent, String label, String detail) {
    Switch s = new Switch(this);
    s.setText(detail == null ? label : label + "\n" + detail);
    s.setTextColor(style.text);
    s.setTextSize(14);
    if (detail != null) {
      android.text.SpannableString text = new android.text.SpannableString(s.getText());
      text.setSpan(
          new android.text.style.ForegroundColorSpan(style.muted),
          label.length() + 1,
          text.length(),
          0);
      text.setSpan(
          new android.text.style.RelativeSizeSpan(.86f), label.length() + 1, text.length(), 0);
      s.setText(text);
    }
    s.setShowText(false);
    s.setGravity(Gravity.CENTER_VERTICAL);
    s.setMinHeight(style.dp(48));
    s.setPadding(style.dp(6), style.dp(5), style.dp(6), style.dp(5));
    s.setSwitchPadding(style.dp(12));
    int[][] states = {
      new int[] {-android.R.attr.state_enabled},
      new int[] {android.R.attr.state_checked},
      new int[0]
    };
    s.setThumbTintList(
        new ColorStateList(states, new int[] {style.outline, style.accent, style.muted}));
    s.setTrackTintList(
        new ColorStateList(states, new int[] {style.outline, style.accentPanel, style.outline}));
    add(parent, s, 1, 0, MATCH);
    return s;
  }

  private LinearLayout card(int pad) {
    LinearLayout l = style.column();
    l.setBackground(style.shape(style.panel, style.outline, 16));
    l.setPadding(style.dp(pad), style.dp(pad), style.dp(pad), style.dp(pad));
    return l;
  }

  private void add(LinearLayout parent, View v, int top, int bottom, int width) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, WRAP);
    lp.topMargin = style.dp(top);
    lp.bottomMargin = style.dp(bottom);
    parent.addView(v, lp);
  }

  private void pair(LinearLayout parent, View first, View second) {
    LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, WRAP, 1f);
    a.setMarginEnd(style.dp(7));
    parent.addView(first, a);
    parent.addView(second, new LinearLayout.LayoutParams(0, WRAP, 1f));
  }

  private void select(StudioArtifact.Type t) {
    if (builds.busy() || saving != null || allowingInstall != null || installing) return;
    type = t;
    lastResult = "";
    builds.status("", false);
    refreshOptions();
  }

  private boolean androidTarget() {
    return type == StudioArtifact.Type.ANDROID;
  }

  private void refreshOptions() {
    String address = matchingAddress();
    boolean custom = !css.isEmpty() && cssUrl.equals(address);
    editColors.setText(custom ? "Цвета сайта   ·   настроены   ›" : "Цвета сайта   ›");
    holdingOffline = true;
    offline.setChecked(!offlineUrl.isEmpty() && offlineUrl.equals(address));
    holdingOffline = false;
    formatInfo.setText(
        androidTarget()
            ? "Android 8+. Подпись остаётся на этом устройстве."
            : custom && !offline.isChecked()
                ? "Windows x64, Edge или Chrome. Цвета работают только в офлайн-копии."
                : "Windows x64. Для запуска нужен Edge или Chrome.");
  }

  private String matchingAddress() {
    if (cssUrl.isEmpty() && offlineUrl.isEmpty()) return "";
    try {
      return new Site(url.getText().toString(), "").url;
    } catch (IllegalArgumentException ex) {
      return "";
    }
  }

  private void onOfflineToggle(boolean checked) {
    if (holdingOffline) return;
    if (!checked) {
      offlineUrl = "";
      refreshOptions();
      return;
    }
    Site site = validSite(false);
    refreshOptions(); // Don't turn the switch on until the user explicitly consents.
    if (site == null) return;
    new AlertDialog.Builder(this)
        .setTitle("Офлайн-копия")
        .setMessage(
            "CreatorApp сохранит доступные страницы сайта и их файлы. Некоторые страницы"
                + " и ресурсы могут быть пропущены. Вход, формы и функции, которым нужен сервер,"
                + " без интернета не работают.")
        .setNegativeButton("Отмена", null)
        .setPositiveButton(
            "Включить",
            (d, w) -> {
              offlineUrl = site.url;
              refreshOptions();
              builds.status("", false);
            })
        .show();
  }

  private Site validSite(boolean withTitle) {
    String raw = url.getText().toString();
    try {
      new Site(raw, "");
    } catch (IllegalArgumentException ex) {
      url.setError(ex.getMessage());
      url.requestFocus();
      return null;
    }
    try {
      return new Site(raw, withTitle ? title.getText().toString() : "");
    } catch (IllegalArgumentException ex) {
      title.setError(ex.getMessage());
      title.requestFocus();
      return null;
    }
  }

  private void openEditor() {
    Site site = validSite(false);
    if (site == null || builds.busy()) return;
    dismissKeyboard();
    editorUrl = site.url;
    Intent intent =
        new Intent(this, ColorEditorActivity.class)
            .putExtra(SITE_URL, site.url)
            .putExtra(SITE_CSS, site.url.equals(cssUrl) ? css : "");
    try {
      startActivityForResult(intent, EDIT_COLORS);
    } catch (ActivityNotFoundException e) {
      editorUrl = "";
      builds.status("Редактор цветов недоступен.", true);
    }
  }

  private void startBuild() {
    if (builds.busy()) return;
    Site site = validSite(true);
    if (site == null) return;
    dismissKeyboard();
    boolean snapshot = site.url.equals(offlineUrl);
    String rules = site.url.equals(cssUrl) && (androidTarget() || snapshot) ? css : "";
    builds.generate(site, type, useIcon.isChecked(), rules, snapshot);
  }

  private void dismissKeyboard() {
    InputMethodManager keyboard = getSystemService(InputMethodManager.class);
    if (keyboard != null) keyboard.hideSoftInputFromWindow(body.getWindowToken(), 0);
    body.requestFocus();
  }

  private void render() {
    boolean busy = builds.busy();
    boolean locked = busy || saving != null || allowingInstall != null || installing;
    url.setEnabled(!locked);
    title.setEnabled(!locked);
    useIcon.setEnabled(!locked);
    editColors.setEnabled(!locked);
    editColors.setAlpha(locked ? .62f : 1f);
    offline.setEnabled(!locked);
    androidFormat.setEnabled(!locked);
    windows.setEnabled(!locked);
    androidFormat.setSelected(androidTarget());
    windows.setSelected(!androidTarget());
    style.paintButton(androidFormat, false, androidTarget());
    style.paintButton(windows, false, !androidTarget());
    build.setEnabled(!locked);
    build.setText(androidTarget() ? "Создать APK" : "Создать приложение");
    refreshOptions();
    String msg = builds.message();
    statusRow.setVisibility(busy || !msg.isEmpty() ? View.VISIBLE : View.GONE);
    spinner.setVisibility(busy ? View.VISIBLE : View.GONE);
    status.setTextColor(builds.error() ? style.error : style.muted);
    status.setText(msg);
    StudioArtifact a = builds.latest(type);
    result.setVisibility(a != null ? View.VISIBLE : View.GONE);
    install.setVisibility(androidTarget() ? View.VISIBLE : View.GONE);
    install.setEnabled(!locked);
    share.setEnabled(!locked);
    save.setEnabled(!locked);
    if (a != null) {
      resultFilename.setText(a.filename);
      String info =
          (androidTarget() ? "Подписанный APK" : "ZIP с OpenSite.exe")
              + "  ·  "
              + Formatter.formatShortFileSize(this, builds.file(a).length());
      StudioBuilds.OfflineStats offlineStats = builds.offlineStats(a);
      if (offlineStats != null) {
        info +=
            "\nОфлайн: сохранено "
                + offlineStats.files
                + ", пропущено "
                + offlineStats.omitted
                + "  ·  "
                + Formatter.formatShortFileSize(this, offlineStats.bytes);
      }
      resultInfo.setText(info);
      if (!a.encode().equals(lastResult) && wasBusy && !busy)
        scroll.post(() -> scroll.smoothScrollTo(0, result.getTop() - style.dp(7)));
      lastResult = a.encode();
    }
    wasBusy = busy;
  }

  private void shareFile() {
    StudioArtifact artifact = builds.latest(type);
    if (artifact == null || builds.busy()) return;
    try {
      Uri uri = ExportActions.attachment(this, artifact, builds.file(artifact));
      startActivity(ExportActions.share(artifact, uri));
    } catch (ActivityNotFoundException | IllegalArgumentException | SecurityException e) {
      builds.status("Не удалось открыть список приложений. Файл можно сохранить отдельно.", true);
    }
  }

  private void saveFile() {
    StudioArtifact a = builds.latest(type);
    if (a == null || builds.busy()) return;
    saving = a;
    render();
    try {
      startActivityForResult(ExportActions.createDocument(a), SAVE);
    } catch (ActivityNotFoundException | SecurityException e) {
      saving = null;
      builds.status("Не удалось открыть выбор папки.", true);
    }
  }

  private void requestInstall() {
    StudioArtifact a = builds.latest(StudioArtifact.Type.ANDROID);
    if (a == null || builds.busy() || installing) return;
    if (canInstall()) {
      launchInstaller(a);
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("Разрешить установку")
        .setMessage(
            "В настройках Android разрешите установку из CreatorApp. Затем системный"
                + " установщик отдельно спросит, хотите ли вы установить этот APK.")
        .setNegativeButton("Отмена", null)
        .setPositiveButton(
            "Открыть настройки",
            (d, w) -> {
              allowingInstall = a;
              render();
              try {
                startActivityForResult(
                    new Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.fromParts("package", getPackageName(), null)),
                    ALLOW_INSTALL);
              } catch (ActivityNotFoundException | SecurityException e) {
                allowingInstall = null;
                builds.status(
                    "Настройка недоступна. Сохраните APK и откройте его из файлов.", true);
              }
            })
        .show();
  }

  private boolean canInstall() {
    try {
      return getPackageManager().canRequestPackageInstalls();
    } catch (SecurityException e) {
      return false;
    }
  }

  private void launchInstaller(StudioArtifact a) {
    if (!builds.exists(a) || a.type != StudioArtifact.Type.ANDROID) {
      builds.status("APK не найден. Соберите его заново.", true);
      return;
    }
    try {
      Uri uri = ExportActions.attachment(this, a, builds.file(a));
      Intent installer = ExportActions.install(getPackageManager(), a, uri);
      if (installer == null) throw new ActivityNotFoundException();
      installing = true;
      render();
      startActivityForResult(installer, INSTALL);
    } catch (ActivityNotFoundException | IllegalArgumentException | SecurityException e) {
      installing = false;
      builds.status(
          "Системный установщик недоступен. Сохраните APK и откройте его из файлов.", true);
    }
  }

  @Override
  protected void onStart() {
    super.onStart();
    builds.attach(changed);
  }

  @Override
  protected void onStop() {
    builds.detach(changed);
    super.onStop();
  }

  @Override
  protected void onSaveInstanceState(Bundle b) {
    b.putString("url", url.getText().toString());
    b.putString("title", title.getText().toString());
    b.putBoolean("useIcon", useIcon.isChecked());
    b.putBoolean("windows", !androidTarget());
    b.putString("css", css);
    b.putString("cssUrl", cssUrl);
    b.putString("offlineUrl", offlineUrl);
    b.putString("editorUrl", editorUrl);
    b.putString("saving", saving == null ? null : saving.encode());
    b.putString("allowingInstall", allowingInstall == null ? null : allowingInstall.encode());
    b.putBoolean("installing", installing);
    super.onSaveInstanceState(b);
  }

  @Override
  protected void onActivityResult(int request, int resultCode, Intent data) {
    super.onActivityResult(request, resultCode, data);
    if (request == SAVE) {
      StudioArtifact a = saving;
      saving = null;
      if (resultCode == RESULT_OK && a != null && data != null && data.getData() != null)
        builds.save(a, data.getData());
      render();
    } else if (request == EDIT_COLORS) {
      if (resultCode == RESULT_OK && data != null && !editorUrl.isEmpty()) {
        String rules = data.getStringExtra(SITE_CSS);
        if (rules != null && rules.length() <= CSS_LIMIT) {
          cssUrl = editorUrl;
          css = rules;
        }
      }
      editorUrl = "";
      refreshOptions();
    } else if (request == ALLOW_INSTALL) {
      StudioArtifact a = allowingInstall;
      allowingInstall = null;
      if (a != null && canInstall()) launchInstaller(a);
      else {
        builds.status("Установка из CreatorApp не разрешена. APK остаётся доступен.", false);
        render();
      }
    } else if (request == INSTALL) {
      installing = false;
      builds.status(
          resultCode == RESULT_OK ? "Приложение установлено." : "Установка не подтверждена.",
          false);
      render();
    }
  }
}

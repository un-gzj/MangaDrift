package dev.mangadrift;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.Scanner;

public final class MainActivity extends Activity {
  static final int INK = 0xff14233a,
      BG = 0xfff5f6f0,
      GREEN = 0xff076f5e,
      GRAY = 0xff526174,
      WHITE = Color.WHITE;
  private static final int GRANT = 12, OVERLAY = 14, NOTICE = 15;
  private final Handler main = new Handler(Looper.getMainLooper());
  private LinearLayout root, setup, live;
  private TextView status, ball, start, pause, from, to, size, fine;
  private Options opt;
  private boolean requested, starting;
  private final Runnable tick =
      new Runnable() {
        public void run() {
          update();
          main.postDelayed(this, 450);
        }
      };

  static GradientDrawable shape(int color, int r) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(r);
    return g;
  }

  int d(float n) {
    return Options.dp(this, n);
  }

  private LinearLayout row(boolean vertical) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
    v.setGravity(Gravity.CENTER_VERTICAL);
    return v;
  }

  static TextView label(Context ctx, String s, int n, int color, boolean bold) {
    TextView v = new TextView(ctx);
    v.setText(s);
    v.setTextSize(n);
    v.setTextColor(color);
    v.setIncludeFontPadding(false);
    v.setLineSpacing(0, 1.09f);
    if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    return v;
  }

  private TextView text(String s, int n, int color, boolean bold) {
    return label(this, s, n, color, bold);
  }

  private void add(LinearLayout parent, View v, int h, int gap) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, h < 0 ? h : d(h));
    lp.topMargin = d(gap);
    parent.addView(v, lp);
  }

  private void weight(LinearLayout parent, View v, int h, int gap) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h < 0 ? h : d(h), 1);
    lp.leftMargin = d(gap);
    parent.addView(v, lp);
  }

  private TextView action(String title, int color, int fg, int font, View.OnClickListener click) {
    TextView v = text(title, font, fg, true);
    v.setGravity(Gravity.CENTER);
    v.setPadding(d(5), d(5), d(5), d(5));
    v.setOnClickListener(click);
    v.setBackground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x25088678), shape(color, d(17)), null));
    v.setFocusable(true);
    return v;
  }

  private LinearLayout card(LinearLayout pg, int margin) {
    LinearLayout v = row(true);
    v.setBackground(shape(WHITE, d(23)));
    v.setPadding(d(17), d(15), d(17), d(15));
    add(pg, v, -2, margin);
    return v;
  }

  private void rule(LinearLayout card) {
    View line = new View(this);
    line.setBackgroundColor(0xffe5eae7);
    add(card, line, 1, 11);
  }

  @Override
  protected void onCreate(Bundle saved) {
    super.onCreate(saved);
    opt = new Options(this);
    if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
    ScrollView page = new ScrollView(this);
    page.setFillViewport(true);
    page.setVerticalScrollBarEnabled(false);
    page.setBackgroundColor(BG);
    FrameLayout wrap = new FrameLayout(this);
    page.addView(wrap, new ScrollView.LayoutParams(-1, -2));
    root = row(true);
    root.setPadding(d(19), d(14), d(19), d(24));
    wrap.addView(
        root,
        new FrameLayout.LayoutParams(
            Math.min(d(520), getResources().getDisplayMetrics().widthPixels),
            -2,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    if (Build.VERSION.SDK_INT >= 30)
      page.setOnApplyWindowInsetsListener(
          (v, insets) -> {
            Insets i =
                insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return insets;
          });
    LinearLayout title = row(false);
    add(root, title, 48, 0);
    ImageView logo = new ImageView(this);
    logo.setImageResource(R.drawable.launcher);
    logo.setBackground(shape(INK, d(12)));
    logo.setClipToOutline(true);
    title.addView(logo, d(35), d(35));
    weight(title, text("漫译球", 24, INK, true), -2, 10);
    title.addView(action("使用帮助", 0xffe6ede8, GREEN, 13, v -> help()), d(86), d(39));
    add(root, new ComicArt(this, -1, "ja"), 132, 13);
    setup = row(true);
    add(root, setup, -2, 0);
    LinearLayout card = card(setup, 15), langs = row(false), names = row(false);
    weight(names, text("漫画原文", 13, GRAY, false), -2, 3);
    weight(names, text("翻译成", 13, GRAY, false), -2, 38);
    add(card, names, -2, 0);
    from = action("", 0xfff2f5f4, INK, 17, v -> pick(true));
    to = action("", 0xffe5f9f1, GREEN, 17, v -> pick(false));
    weight(langs, from, 52, 0);
    TextView arrow = text("→", 22, GRAY, false);
    arrow.setGravity(Gravity.CENTER);
    langs.addView(arrow, d(33), -2);
    weight(langs, to, 52, 0);
    add(card, langs, -2, 8);
    rule(card);
    LinearLayout controls = row(false);
    add(card, controls, -2, 10);
    weight(controls, text("译文字号", 15, INK, true), -2, 0);
    TextView smaller = action("−", 0xffedf2ef, INK, 20, v -> font(-1));
    smaller.setContentDescription("缩小字号");
    controls.addView(smaller, d(42), d(40));
    size = text("", 16, INK, true);
    size.setGravity(Gravity.CENTER);
    controls.addView(size, d(52), -2);
    TextView bigger = action("+", 0xffedf2ef, INK, 20, v -> font(1));
    bigger.setContentDescription("放大字号");
    controls.addView(bigger, d(42), d(40));
    LinearLayout mode = row(false);
    add(card, mode, -2, 10);
    weight(mode, text("识别模式", 15, INK, true), -2, 0);
    fine =
        action(
            "",
            0xffedf2ef,
            GREEN,
            14,
            v -> {
              opt.prefs.edit().putBoolean("fine", !opt.fine).apply();
              sync();
            });
    mode.addView(fine, d(136), d(40));
    start = action("开启悬浮翻译", INK, Overlay.MINT, 18, v -> begin());
    add(setup, start, 58, 15);
    TextView desc = text("全程离线  ·  不保存画面  ·  无需账号", 12, GREEN, true);
    desc.setGravity(Gravity.CENTER);
    add(setup, desc, -2, 10);
    live = row(true);
    add(root, live, -2, 0);
    live.setVisibility(View.GONE);
    LinearLayout state = card(live, 15);
    status = text("", 18, GREEN, true);
    add(state, status, -2, 0);
    add(state, text("离开设置页后显示悬浮球。切换语言或字号前，请先结束本次共享。", 14, GRAY, false), -2, 9);
    LinearLayout cmds = row(false);
    add(state, cmds, -2, 14);
    pause = action("", 0xffdef8ed, GREEN, 15, v -> command(ReaderService.SWITCH));
    ball = action("", 0xffeaf1ed, INK, 15, v -> command(ReaderService.BALL));
    weight(cmds, pause, 48, 0);
    weight(cmds, ball, 48, 8);
    add(live, action("结束共享", INK, WHITE, 17, v -> command(ReaderService.END)), 53, 12);
    LinearLayout tips = card(root, 15);
    add(tips, text("边滑边读", 17, INK, true), -2, 0);
    add(tips, text("轻点球暂停或继续，拖动换位置。长按隐藏并暂停，可从通知栏或这里找回。", 14, GRAY, false), -2, 8);
    add(
        tips,
        action(
            "打开试读漫画   ›",
            0xffe7f6f0,
            GREEN,
            15,
            v -> startActivity(new Intent(this, SampleActivity.class))),
        45,
        14);
    add(root, action("开源许可   ·   1.0", BG, GRAY, 12, v -> licenses()), 45, 4);
    if (Build.VERSION.SDK_INT >= 30
        && getWindow().getDecorView() != null
        && getWindow().getInsetsController() != null)
      getWindow()
          .getInsetsController()
          .setSystemBarsAppearance(
              WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                  | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
              WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                  | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
    setContentView(page);
    sync();
  }

  private void command(String action) {
    if (ReaderService.current != null)
      startService(new Intent(this, ReaderService.class).setAction(action));
    main.postDelayed(this::update, 120);
  }

  private void font(int delta) {
    opt.prefs.edit().putInt("size", Math.min(23, Math.max(11, opt.size + delta))).apply();
    sync();
  }

  private void sync() {
    opt = new Options(this);
    from.setText(Options.SRC_NAME[opt.from] + "  ▾");
    to.setText(Options.DST_NAME[opt.to] + "  ▾");
    size.setText(String.valueOf(opt.size));
    fine.setText(opt.fine ? "精细 · 小字优先" : "均衡 · 滑动优先");
    update();
  }

  private void pick(boolean source) {
    new AlertDialog.Builder(this)
        .setTitle(source ? "选择漫画原文" : "选择译文语言")
        .setSingleChoiceItems(
            source ? Options.SRC_NAME : Options.DST_NAME,
            source ? opt.from : opt.to,
            (dlg, i) -> {
              int a = source ? i : opt.from, b = source ? opt.to : i;
              if (Options.SRC[a].equals(Options.DST[b])) {
                if (source) b = 0;
                else a = 0;
              }
              opt.prefs.edit().putInt("from", a).putInt("to", b).apply();
              dlg.dismiss();
              sync();
            })
        .show();
  }

  private void update() {
    ReaderService service = ReaderService.current;
    boolean on = service != null;
    setup.setVisibility(on ? View.GONE : View.VISIBLE);
    live.setVisibility(on ? View.VISIBLE : View.GONE);
    if (on) {
      status.setText(service.status() + "\n" + opt.summary());
      pause.setText(service.running ? "暂停翻译" : "继续翻译");
      ball.setText(service.hidden ? "找回悬浮球" : "隐藏悬浮球");
    }
    start.setEnabled(!starting);
    start.setText(starting ? "正在启动…" : "开启悬浮翻译");
  }

  @Override
  protected void onStart() {
    super.onStart();
    ReaderService.settingsVisible(true);
  }

  @Override
  protected void onStop() {
    ReaderService.settingsVisible(false);
    super.onStop();
  }

  @Override
  protected void onResume() {
    super.onResume();
    sync();
    main.post(tick);
  }

  @Override
  protected void onPause() {
    main.removeCallbacks(tick);
    super.onPause();
  }

  private void begin() {
    if (!Settings.canDrawOverlays(this)) {
      new AlertDialog.Builder(this)
          .setTitle("允许显示悬浮球")
          .setMessage("请在系统设置里找到「漫译球」，允许显示在其他应用上层，然后返回。\n\n翻译时会读取共享的画面。建议只共享漫画应用；锁屏会结束本次共享。")
          .setNegativeButton("取消", null)
          .setPositiveButton(
              "前往设置",
              (dialog, k) -> {
                try {
                  startActivityForResult(
                      new Intent(
                          Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                          Uri.parse("package:" + getPackageName())),
                      OVERLAY);
                } catch (ActivityNotFoundException e) {
                  Toast.makeText(this, "请在系统设置中手动允许悬浮窗", Toast.LENGTH_LONG).show();
                }
              })
          .show();
      return;
    }
    if (Build.VERSION.SDK_INT >= 33
        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        && !requested) {
      requested = true;
      requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, NOTICE);
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("选择要翻译的画面")
        .setMessage(
            "优先选「单个应用」，再选漫画阅读器。若只支持整个屏幕，请避开密码、聊天等隐私内容。\n\n"
                + "点击系统的“开始”后自动翻译。若要试读内置漫画，请共享整个屏幕，再点「打开试读漫画」。")
        .setPositiveButton(
            "选择画面",
            (dlg, i) -> {
              try {
                startActivityForResult(
                    getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),
                    GRANT);
              } catch (RuntimeException e) {
                Toast.makeText(this, "系统未提供屏幕共享", Toast.LENGTH_LONG).show();
              }
            })
        .setNegativeButton("取消", null)
        .show();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] res) {
    super.onRequestPermissionsResult(code, permissions, res);
    if (code == NOTICE) begin();
  }

  @Override
  protected void onActivityResult(int code, int result, Intent grant) {
    super.onActivityResult(code, result, grant);
    if (code == OVERLAY && Settings.canDrawOverlays(this)) {
      begin();
      return;
    }
    if (code == GRANT && result == RESULT_OK && grant != null && ReaderService.current == null) {
      starting = true;
      try {
        startForegroundService(
            new Intent(this, ReaderService.class)
                .setAction(ReaderService.START)
                .putExtra("grant", grant));
      } catch (RuntimeException e) {
        Toast.makeText(this, "无法开启服务，请在前台重试", Toast.LENGTH_LONG).show();
      }
      main.postDelayed(
          () -> {
            starting = false;
            update();
          },
          1300);
    }
  }

  private void help() {
    new AlertDialog.Builder(this)
        .setTitle("用漫译球读漫画")
        .setMessage(
            "1   选原文和译文，打开悬浮翻译，按系统提示授权。安卓 14 及以上优先共享单个漫画应用。\n\n"
                + "2   绿色表示翻译已开启，橙色表示正在加载或等待画面。上下滑动时不用停下来，译文会贴在对白旁。小字漏识时可改用精细模式。\n\n"
                + "3   点球暂停或继续。长按隐藏后从通知栏找回，也可重新打开本应用。隐藏和暂停不会结束系统授权。\n\n"
                + "4   读完点「结束共享」。仅在手机上临时处理，不存图、不联网。受保护页面可能黑屏，无法翻译。\n\n"
                + "译文可能延迟或有误，日、韩语翻成中文等语言会经过英语中转。建议在现代 64 位手机和较新的系统 WebView 上使用。")
        .setPositiveButton("知道了", null)
        .show();
  }

  private void licenses() {
    String[] name = {
      "漫译球 · MIT",
      "Firefox Translations · MPL 2.0",
      "PaddleOCR · Apache 2.0",
      "RapidOCR · Apache 2.0",
      "ONNX Runtime · MIT",
      "第三方来源与说明"
    };
    String[] file = {
      "App.txt", "MPL-2.0.txt", "PaddleOCR.txt", "RapidOCR.txt", "ONNXRuntime.txt", "NOTICE.txt"
    };
    new AlertDialog.Builder(this)
        .setTitle("开源许可")
        .setItems(
            name,
            (dialog, i) -> {
              try (InputStream is = getAssets().open("licenses/" + file[i]);
                  Scanner scan = new Scanner(is, "UTF-8")) {
                String body = scan.useDelimiter("\\A").next();
                new AlertDialog.Builder(this)
                    .setTitle(name[i])
                    .setMessage(body)
                    .setPositiveButton("关闭", null)
                    .show();
              } catch (Exception e) {
                Toast.makeText(this, "请参阅源码包的许可文件", Toast.LENGTH_SHORT).show();
              }
            })
        .show();
  }
}

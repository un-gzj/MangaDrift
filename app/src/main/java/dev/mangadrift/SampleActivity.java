package dev.mangadrift;

import static dev.mangadrift.MainActivity.*;

import android.app.Activity;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;

/** Scroll fixture: its dialogue is drawn as pixels, never passed to the OCR pipeline. */
public final class SampleActivity extends Activity {
  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    Options cfg = new Options(this);
    ScrollView scroller = new ScrollView(this);
    scroller.setBackgroundColor(BG);
    int p = Options.dp(this, 14);
    LinearLayout column = new LinearLayout(this);
    column.setOrientation(LinearLayout.VERTICAL);
    column.setPadding(p, p, p, p);
    scroller.addView(column);
    if (Build.VERSION.SDK_INT >= 30) {
      getWindow().setDecorFitsSystemWindows(false);
      scroller.setOnApplyWindowInsetsListener(
          (v, in) -> {
            Insets i =
                in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return in;
          });
    }
    TextView back = label(this, "‹   试读漫画    /    小满的早晨", 20, INK, true);
    back.setGravity(Gravity.CENTER_VERTICAL);
    back.setOnClickListener(v -> finish());
    column.addView(back, -1, Options.dp(this, 46));
    TextView info =
        label(
            this,
            ReaderService.current == null ? "返回首页开启悬浮翻译，然后再来试读。" : "上下滑动试读，轻点悬浮球可对照原文。",
            14,
            GRAY,
            false);
    column.addView(info, -1, Options.dp(this, 32));
    for (int i = 0; i < 8; i++) {
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
      lp.topMargin = p;
      column.addView(new ComicArt(this, i, cfg.src()), lp);
    }
    TextView end = label(this, "读完了   ·   返回设置", 16, GREEN, true);
    end.setGravity(Gravity.CENTER);
    end.setOnClickListener(v -> finish());
    column.addView(end, -1, Options.dp(this, 80));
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
    setContentView(scroller);
  }
}

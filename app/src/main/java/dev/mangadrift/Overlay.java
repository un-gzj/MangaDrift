package dev.mangadrift;

import static dev.mangadrift.Options.dp;

import android.content.*;
import android.graphics.*;
import android.hardware.input.InputManager;
import android.os.*;
import android.text.*;
import android.view.*;
import java.util.*;

/** The ball owns only a small hit area. The independent caption surface passes touches through. */
final class Overlay {
  interface Actions {
    void toggle();

    void hide();
  }

  static final int INK = 0xff14233a, MINT = 0xff54f5c3;
  private final Context ctx;
  private final WindowManager manager;
  private final Options opt;
  private final Actions actions;
  private final Layer layer;
  private final Ball ball;
  private final WindowManager.LayoutParams drag;
  private boolean visible, attached;
  private int width, height;
  private final int diameter;

  private static WindowManager.LayoutParams params(int w, int h, int flags) {
    WindowManager.LayoutParams p =
        new WindowManager.LayoutParams(
            w,
            h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
    p.gravity = Gravity.TOP | Gravity.START;
    if (Build.VERSION.SDK_INT >= 30)
      p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
    else if (Build.VERSION.SDK_INT >= 28)
      p.layoutInDisplayCutoutMode =
          WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
    return p;
  }

  Overlay(Context context, Options options, Actions actions) {
    ctx = context;
    opt = options;
    this.actions = actions;
    manager = ctx.getSystemService(WindowManager.class);
    diameter = dp(ctx, 51);
    ball = new Ball(ctx);
    layer = new Layer(ctx);
    drag = params(diameter, diameter, 0);
    drag.setTitle("漫译球 · 控制");
    geometry();
  }

  void geometry() {
    Point size = new Point();
    manager.getDefaultDisplay().getRealSize(size);
    width = size.x;
    height = size.y;
    drag.x = Math.round(opt.prefs.getFloat("x", .97f) * (width - diameter));
    drag.y = Math.round(opt.prefs.getFloat("y", .38f) * (height - diameter));
    clamp();
    if (visible) manager.updateViewLayout(ball, drag);
  }

  private void clamp() {
    drag.x = Math.max(0, Math.min(width - diameter, drag.x));
    drag.y = Math.max(dp(ctx, 26), Math.min(height - diameter - dp(ctx, 26), drag.y));
  }

  void show(boolean show, boolean running, boolean ready) {
    ball.running = running;
    ball.ready = ready;
    ball.invalidate();
    ball.setContentDescription(running ? "暂停翻译，长按隐藏" : "开始翻译，长按隐藏");
    if (show && running && !attached) {
      WindowManager.LayoutParams lp = params(-1, -1, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
      lp.setTitle("漫译球 · 随动译文");
      lp.alpha = .77f;
      if (Build.VERSION.SDK_INT >= 31)
        lp.alpha =
            Math.min(
                lp.alpha,
                ctx.getSystemService(InputManager.class).getMaximumObscuringOpacityForTouch());
      manager.addView(layer, lp);
      attached = true;
      if (visible) {
        manager.removeViewImmediate(ball);
        visible = false;
      }
    } else if ((!show || !running) && attached) {
      manager.removeViewImmediate(layer);
      attached = false;
      layer.scene = null;
      layer.recent.clear();
      layer.masks = Collections.emptyList();
    }
    if (show && !visible) {
      manager.addView(ball, drag);
      visible = true;
    } else if (!show && visible) {
      manager.removeViewImmediate(ball);
      visible = false;
    }
  }

  void update(Stream.Scene scene) {
    if (attached) {
      layer.scene = scene;
      layer.postInvalidateOnAnimation();
    }
  }

  List<Box> masks() {
    return layer.masks;
  }

  void close() {
    show(false, false, false);
  }

  final class Ball extends View {
    boolean running, ready;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    int startX, startY;
    float x, y;
    boolean moved, consumed;
    final Runnable hold =
        () -> {
          consumed = true;
          performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
          actions.hide();
        };

    Ball(Context c) {
      super(c);
      setClickable(true);
    }

    @Override
    public boolean performClick() {
      super.performClick();
      actions.toggle();
      return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
      switch (e.getActionMasked()) {
        case MotionEvent.ACTION_DOWN:
          startX = drag.x;
          startY = drag.y;
          x = e.getRawX();
          y = e.getRawY();
          moved = false;
          consumed = false;
          postDelayed(hold, 560);
          return true;
        case MotionEvent.ACTION_MOVE:
          float dx = e.getRawX() - x, dy = e.getRawY() - y;
          if (!moved && Math.hypot(dx, dy) > dp(ctx, 6)) {
            moved = true;
            removeCallbacks(hold);
          }
          if (moved && visible) {
            drag.x = startX + Math.round(dx);
            drag.y = startY + Math.round(dy);
            clamp();
            manager.updateViewLayout(this, drag);
          }
          break;
        case MotionEvent.ACTION_UP:
          removeCallbacks(hold);
          if (moved) {
            opt.prefs
                .edit()
                .putFloat("x", drag.x / (float) Math.max(1, width - diameter))
                .putFloat("y", drag.y / (float) Math.max(1, height - diameter))
                .apply();
          } else if (!consumed) performClick();
          break;
        case MotionEvent.ACTION_CANCEL:
          removeCallbacks(hold);
          break;
      }
      return true;
    }

    @Override
    protected void onDetachedFromWindow() {
      removeCallbacks(hold);
      super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
      float r = getWidth() / 2f;
      p.setStyle(Paint.Style.FILL);
      p.setColor(0x4414233a);
      c.drawCircle(r, r * 1.05f, r * .94f, p);
      p.setColor(INK);
      c.drawCircle(r, r, r * .91f, p);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(dp(ctx, 2));
      p.setColor(running ? (ready ? MINT : 0xffffc774) : 0xffa8b5c3);
      c.drawCircle(r, r, r * .87f, p);
      p.setStyle(Paint.Style.FILL);
      if (running) {
        p.setTextSize(r * .93f);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        c.drawText("译", r, r - (p.ascent() + p.descent()) / 2, p);
      } else {
        Path path = new Path();
        path.moveTo(.81f * r, .58f * r);
        path.lineTo(1.45f * r, r);
        path.lineTo(.81f * r, 1.42f * r);
        path.close();
        c.drawPath(path, p);
      }
    }
  }

  final class Layer extends View {
    private Stream.Scene scene;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Map<String, StaticLayout> layouts =
        new LinkedHashMap<String, StaticLayout>() {
          @Override
          protected boolean removeEldestEntry(Map.Entry<String, StaticLayout> item) {
            return size() > 48;
          }
        };
    private volatile List<Box> masks = Collections.emptyList();
    private final ArrayDeque<List<Box>> recent = new ArrayDeque<>();

    Layer(Context c) {
      super(c);
      text.setColor(Color.WHITE);
      text.setTextSize(dp(ctx, opt.size));
      text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    private StaticLayout layout(String value, int max) {
      String key = max + "/" + value;
      StaticLayout cached = layouts.get(key);
      if (cached != null) return cached;
      int sw = Math.max(1, Math.min(max, (int) Math.ceil(Layout.getDesiredWidth(value, text)) + 3));
      StaticLayout layout =
          StaticLayout.Builder.obtain(value, 0, value.length(), text, sw)
              .setAlignment(Layout.Alignment.ALIGN_CENTER)
              .setIncludePad(false)
              .setLineSpacing(0, 1.08f)
              .setMaxLines(6)
              .setEllipsize(TextUtils.TruncateAt.END)
              .build();
      layouts.put(key, layout);
      return layout;
    }

    private boolean clear(RectF p, List<RectF> occupied) {
      for (RectF rect : occupied) if (RectF.intersects(p, rect)) return false;
      return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
      Stream.Scene s = scene;
      if (s == null || s.w == 0 || getWidth() == 0) return;
      int vw = getWidth(), vh = getHeight(), pad = dp(ctx, 10), vpad = dp(ctx, 6), gap = dp(ctx, 4);
      // A system navigation bar can shrink the overlay by 48dp while projection
      // still covers the physical screen. Never scale against that cropped view.
      int[] origin = new int[2];
      getLocationOnScreen(origin);
      float scale = Math.min(s.screenW / (float) s.w, s.screenH / (float) s.h);
      float ox = (width - s.w * scale) / 2 - origin[0], oy = (height - s.h * scale) / 2 - origin[1];
      List<RectF> placed = new ArrayList<>();
      List<Box> fresh = new ArrayList<>();
      placed.add(new RectF(drag.x, drag.y, drag.x + diameter, drag.y + diameter));
      for (Stream.Label item : s.labels) {
        if (item.dst == null || item.dst.isEmpty()) continue;
        Box box = item.world.shift(s.dy);
        if (!box.visible(s.h)) continue;
        StaticLayout layout =
            layout(item.dst, Math.max(24, Math.min(vw - 4 * pad, Math.round(vw * .62f))));
        float w = layout.getWidth() + pad * 2, h = layout.getHeight() + vpad * 2;
        float x = Math.max(gap, Math.min(vw - w - gap, ox + box.cx() * scale - w / 2));
        float below = oy + box.b * scale + gap, above = oy + box.t * scale - h - gap;
        float mid = oy + box.cy() * scale - h / 2;
        RectF rect = null;
        // Prefer a side caption for tall Japanese lines, otherwise use the lower edge.
        if (box.height() > box.width() * 1.7f) {
          float side = ox + box.l * scale - gap - w;
          if (side < gap) side = ox + box.r * scale + gap;
          RectF p = new RectF(side, mid, side + w, mid + h);
          if (side >= gap
              && p.right <= vw - gap
              && mid >= gap
              && p.bottom < vh - gap
              && clear(p, placed)) rect = p;
        }
        if (rect == null)
          for (float y : new float[] {below, above, mid, below + h + gap, above - h - gap}) {
            if (y < gap || y + h > vh - gap) continue;
            RectF p = new RectF(x, y, x + w, y + h);
            if (clear(p, placed)) {
              rect = p;
              break;
            }
          }
        if (rect == null) continue;
        placed.add(rect);
        float radius = dp(ctx, 9);
        bg.setColor(0xff081427);
        canvas.drawRoundRect(rect, radius, radius, bg);
        bg.setColor(MINT);
        float margin = dp(ctx, 3);
        canvas.drawRoundRect(
            rect.left + margin,
            rect.top + h * .23f,
            rect.left + margin * 2,
            rect.top + h * .77f,
            margin / 2,
            margin / 2,
            bg);
        canvas.save();
        canvas.translate(rect.left + pad, rect.top + vpad);
        layout.draw(canvas);
        canvas.restore();
        fresh.add(
            new Box(
                (int) ((rect.left - ox) / scale),
                (int) ((rect.top - oy) / scale),
                (int) Math.ceil((rect.right - ox) / scale),
                (int) Math.ceil((rect.bottom - oy) / scale)));
      }
      recent.addFirst(fresh);
      if (recent.size() > 4) recent.removeLast();
      ArrayList<Box> combined = new ArrayList<>();
      for (List<Box> set : recent) combined.addAll(set);
      masks = combined;
    }
  }
}

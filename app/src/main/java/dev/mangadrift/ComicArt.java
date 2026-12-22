package dev.mangadrift;

import static dev.mangadrift.MainActivity.*;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Original paper-cut cat and speech balloons, in a 360-unit panel. */
final class ComicArt extends View {
  private final int frame;
  private final String lang;
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private static final int PEACH = 0xffffac82, MINT = 0xff90edcc, CREAM = 0xfffff6de;
  private static final String[][] SCRIPT = {
    {
      "おはようございます！", "今日はいい天気ですね。", "どこへ行くの？", "魚を買いに行きます。", "待って！", "私も行きたいです。", "一緒に行こう！", "ありがとう！"
    },
    {"안녕하세요!", "오늘 날씨가 좋아요.", "어디 가세요?", "생선을 사러 가요.", "잠깐만요!", "저도 가고 싶어요.", "같이 가요!", "고마워요!"},
    {
      "Good morning!",
      "What a lovely day!",
      "Where are you going?",
      "I'm going to buy fish.",
      "Wait for me!",
      "I want to go too.",
      "Let's go together!",
      "Thank you!"
    }
  };

  ComicArt(Context context, int frame, String lang) {
    super(context);
    this.frame = frame;
    this.lang = lang;
  }

  @Override
  protected void onMeasure(int w, int h) {
    int width = MeasureSpec.getSize(w);
    if (frame < 0) super.onMeasure(w, h);
    else setMeasuredDimension(width, Math.round(width * .89f));
  }

  void fill(int c) {
    p.setStyle(Paint.Style.FILL);
    p.setColor(c);
  }

  void ink(float w) {
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(w);
    p.setStrokeJoin(Paint.Join.ROUND);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setColor(INK);
  }

  void words(Canvas c, String s, float x, float y, float size, int color, boolean strong) {
    fill(color);
    p.setTypeface(Typeface.create("sans-serif", strong ? Typeface.BOLD : Typeface.NORMAL));
    p.setTextSize(size);
    p.setTextAlign(Paint.Align.CENTER);
    c.drawText(s, x, y, p);
  }

  void glint(Canvas c, float x, float y, float a, int color) {
    fill(color);
    Path path = new Path();
    path.moveTo(x, y - a);
    path.quadTo(x, y, x + a * .7f, y);
    path.quadTo(x, y, x, y + a);
    path.quadTo(x, y, x - a * .7f, y);
    path.quadTo(x, y, x, y - a);
    c.drawPath(path, p);
  }

  void cat(Canvas c, float x, float y, float scale, int mood) {
    c.save();
    c.translate(x, y);
    c.scale(scale, scale);
    c.rotate(mood % 2 == 0 ? -7 : 6);
    Path body = new Path();
    body.moveTo(-42, 70);
    body.quadTo(-46, 44, -29, 28);
    body.quadTo(-58, 20, -49, -16);
    body.lineTo(-44, -52);
    body.quadTo(-42, -60, -36, -56);
    body.lineTo(-15, -37);
    body.quadTo(-2, -41, 14, -37);
    body.lineTo(36, -54);
    body.quadTo(42, -59, 45, -52);
    body.lineTo(49, -14);
    body.quadTo(61, 17, 30, 29);
    body.quadTo(48, 44, 42, 70);
    body.close();
    fill(mood % 3 == 2 ? 0xfffad6ab : CREAM);
    c.drawPath(body, p);
    ink(3);
    c.drawPath(body, p);
    fill(PEACH);
    c.drawOval(-40, 3, -23, 12, p);
    c.drawOval(23, 3, 40, 12, p);
    for (int i : new int[] {-1, 1}) {
      if (mood % 3 == 1) {
        ink(3.4f);
        c.drawArc(i * 20 - 7, -7, i * 20 + 7, 4, 195, 150, false, p);
      } else {
        fill(INK);
        c.drawOval(i * 19 - 4, -9, i * 19 + 4, 3, p);
        fill(WHITE);
        c.drawCircle(i * 19 + 1, -6, 1.5f, p);
      }
      ink(2);
      c.drawLine(i * 41, 9, i * 58, 6, p);
      c.drawLine(i * 40, 14, i * 56, 18, p);
    }
    fill(INK);
    c.drawOval(-3, 2, 3, 6, p);
    ink(2.5f);
    c.drawArc(-10, 2, 0, 12, 8, 165, false, p);
    c.drawArc(0, 2, 10, 12, 8, 165, false, p);
    fill(INK);
    c.drawRoundRect(-31, 28, 31, 42, 6, 6, p);
    fill(MINT);
    c.drawCircle(0, 39, 7, p);
    ink(1.6f);
    c.drawCircle(0, 39, 7, p);
    c.restore();
  }

  @Override
  protected void onDraw(Canvas c) {
    float w = 360, h = frame < 0 ? 140 : 320;
    c.scale(getWidth() / w, getHeight() / h);
    Path clip = new Path();
    clip.addRoundRect(
        new RectF(0, 0, w, h), frame < 0 ? 23 : 10, frame < 0 ? 23 : 10, Path.Direction.CW);
    c.clipPath(clip);
    c.drawColor(
        frame < 0 ? INK : new int[] {0xffa2e5d6, 0xffffd39c, 0xffaddafc, 0xffefd9f7}[frame % 4]);
    fill(frame < 0 ? 0x2237edbe : 0x22344461);
    for (int y = 3; y < h; y += 8)
      for (int x = (y / 8 % 2) * 4; x < w; x += 8) c.drawCircle(x, y, 1, p);
    if (frame < 0) {
      fill(MINT);
      c.drawCircle(294, 124, 91, p);
      cat(c, 291, 95, 1.12f, 0);
      glint(c, 217, 42, 15, MINT);
      glint(c, 331, 21, 9, CREAM);
      glint(c, 192, 113, 8, PEACH);
      fill(WHITE);
      c.drawRoundRect(18, 20, 184, 68, 19, 19, p);
      Path q = new Path();
      q.moveTo(149, 62);
      q.lineTo(174, 78);
      q.lineTo(168, 60);
      c.drawPath(q, p);
      words(c, "おはよう！", 101, 52, 21, INK, true);
      fill(MINT);
      c.drawRoundRect(46, 80, 171, 120, 16, 16, p);
      words(c, "早上好！", 108, 107, 19, INK, true);
      return;
    }
    boolean rev = frame % 2 == 1, vertical = rev && lang.equals("ja");
    float fx = rev ? 99 : 258;
    fill(0x8cfff9da);
    c.drawCircle(fx, 235, 92, p);
    for (int i = 0; i < 8; i++) {
      c.save();
      c.rotate(i * 45 + frame * 3, fx, 235);
      ink(1.3f);
      c.drawLine(fx, 121, fx, 134, p);
      c.restore();
    }
    cat(c, fx, 245, 1.57f, frame);
    glint(c, rev ? 197 : 146, 185, 19, INK);
    glint(c, rev ? 56 : 299, 111, 14, INK);
    glint(c, rev ? 168 : 53, 246, 13, WHITE);
    String s = SCRIPT[lang.equals("ja") ? 0 : lang.equals("ko") ? 1 : 2][frame];
    float x = rev ? 211 : 149;
    RectF bubble = vertical ? new RectF(228, 12, 337, 302) : new RectF(x - 134, 15, x + 134, 131);
    fill(WHITE);
    c.drawOval(bubble, p);
    ink(2.7f);
    c.drawOval(bubble, p);
    if (vertical) {
      for (int i = 0; i < s.length(); i++)
        words(
            c,
            s.substring(i, i + 1),
            282,
            159 - (s.length() - 1) * 11 + i * 22 + 7,
            20,
            INK,
            false);
    } else words(c, s, x, 81, lang.equals("en") ? 19 : 21, INK, false);
    ink(5);
    c.drawPath(clip, p);
  }
}

package dev.mangadrift;

import java.util.*;

/**
 * Sampled scanline registration. Uses only textured pixels, not wall-clock speed. Deltas refer to
 * the content (negative when swiping up). A CUT invalidates OCR in flight.
 */
final class Motion {
  static final int CUT = Integer.MIN_VALUE;
  private static final int COLS = 40, POINTS = 300;
  private final int w, h;
  private short[] last, now;
  private final int[] pts = new int[POINTS];
  private int count, guess;
  private boolean have;
  boolean contentChanged;

  Motion(int width, int height) {
    w = width;
    h = height;
    last = new short[h * COLS];
    now = new short[last.length];
  }

  void reset() {
    have = false;
    guess = 0;
  }

  int step(int[] pixels, int stride, List<Box> masks) {
    for (int y = 0; y < h; y++)
      for (int x = 0; x < COLS; x++) {
        int xx = (2 * x + 1) * w / (2 * COLS);
        now[y * COLS + x] = (short) ((pixels[y * stride + xx] >> 8) & 255);
      }
    for (Box p : masks) {
      int l = Math.max(0, p.l * COLS / w - 1), r = Math.min(COLS, p.r * COLS / w + 2);
      if (l < r)
        for (int y = Math.max(0, p.t - 2); y < Math.min(h, p.b + 2); y++)
          Arrays.fill(now, y * COLS + l, y * COLS + r, (short) -1);
    }
    contentChanged = false;
    int d = have ? estimate() : 0;
    short[] tmp = last;
    last = now;
    now = tmp;
    have = true;
    guess = d == CUT ? 0 : d;
    return d;
  }

  private int estimate() {
    int margin = Math.max(6, h / 16), diff = 0, total = 0;
    for (int y = margin; y < h - margin; y += 5)
      for (int i = y * COLS; i < y * COLS + COLS; i += 2) {
        if (last[i] < 0 || now[i] < 0) continue;
        if (Math.abs(last[i] - now[i]) > 20) diff++;
        total++;
      }
    if (diff <= Math.max(2, total / 900)) return 0;
    contentChanged = diff > Math.max(8, total / 160);
    // Choose several independent anchors per horizontal band. White margins and
    // repeated flat areas must never win a motion vote by occupying most pixels.
    count = 0;
    int band = Math.max(4, (h - 2 * margin + 74) / 75);
    for (int y = margin; y < h - margin; y += band) {
      for (int c = 1; c < COLS - 1; c += 10) {
        int strength = 22, p = -1;
        for (int yy = y; yy < Math.min(h - margin, y + band); yy += 2)
          for (int x = c; x < Math.min(COLS - 1, c + 10); x++) {
            int i = yy * COLS + x;
            if (last[i] < 0 || last[i - 3 * COLS] < 0 || last[i + 3 * COLS] < 0) continue;
            int d = Math.abs(last[i] - last[i - 3 * COLS]) + Math.abs(last[i] - last[i + 3 * COLS]);
            if (d > strength) {
              strength = d;
              p = i;
            }
          }
        if (p >= 0 && count < POINTS) pts[count++] = p;
      }
    }
    if (count < 6) return diff > total / 90 ? CUT : 0;
    int limit = Math.min(h * 34 / 100, 580);
    int best = 0;
    float original = cost(0, 1), score = original;
    if (score < 3.2f && diff < total / 16) return 0;
    int min = Math.max(-limit, guess - 20), max = Math.min(limit, guess + 20);
    for (int k = min; k <= max; k++) {
      float e = cost(k, 1);
      if (e < score) {
        best = k;
        score = e;
      }
    }
    if (score > 7) {
      int coarse = best;
      float least = score;
      for (int k = -limit; k <= limit; k += 2) {
        float e = cost(k, 2);
        if (e < least) {
          least = e;
          coarse = k;
        }
      }
      for (int k = coarse - 2; k <= coarse + 2; k++) {
        float e = cost(k, 1);
        if (e < score) {
          score = e;
          best = k;
        }
      }
    }
    // Half-resolution edge samples can tie on aliased horizontal screen tones.
    // Revisit the adjacent pixel shifts at native resolution to avoid cumulative drift.
    if (best != 0 || diff > total / 40) {
      int refined = best;
      long minError = Long.MAX_VALUE;
      for (int k = best - 2; k <= best + 2; k++) {
        int sum = 0, num = 0;
        for (int a = 0; a < count; a++) {
          int i = pts[a], j = i + k * COLS;
          if (j < 3 * COLS || j >= now.length - 3 * COLS) continue;
          for (int t = -3 * COLS; t <= 3 * COLS; t += COLS) {
            if (last[i + t] < 0 || now[j + t] < 0) continue;
            sum += Math.min(80, Math.abs(last[i + t] - now[j + t]));
            num++;
          }
        }
        if (num == 0) continue;
        long err = sum * 1000L / num;
        if (err < minError || err == minError && k == best) {
          minError = err;
          refined = k;
        }
      }
      if (minError == 0 && refined != 0) return refined;
      best = refined;
      score = cost(best, 1);
    }
    if (score > 41 && diff > total / 95 || score > 29 && diff > total / 6) return CUT;
    if (best == 0 || score + 1.8 >= original * .92f)
      return diff > total / 10 && score > 14 ? CUT : 0;
    return best;
  }

  private float cost(int dy, int step) {
    int sum = 0, num = 0, delta = dy * COLS;
    for (int k = 0; k < count; k += step) {
      int i = pts[k], j = i + delta;
      if (j < COLS * 2
          || j >= last.length - COLS * 2
          || now[j] < 0
          || now[j - COLS * 2] < 0
          || now[j + COLS * 2] < 0) continue;
      sum += Math.min(80, Math.abs(last[i] - now[j]));
      sum += Math.min(80, Math.abs(last[i - 2 * COLS] - now[j - 2 * COLS]));
      sum += Math.min(80, Math.abs(last[i + 2 * COLS] - now[j + 2 * COLS]));
      num++;
    }
    return num * step < Math.max(4, count / 3) ? 100 : sum / (3f * num);
  }
}

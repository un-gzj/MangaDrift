package dev.mangadrift;

import ai.onnxruntime.*;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.text.Normalizer;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Confined to one worker. The detector and recognizer both operate on grayscale. */
final class OcrEngine implements AutoCloseable {
  static final class Block {
    final Box box;
    final String text;
    final boolean vertical;

    Block(Box b, String t, boolean v) {
      box = b;
      text = t;
      vertical = v;
    }
  }

  private final OrtEnvironment env = OrtEnvironment.getEnvironment();
  private final OrtSession detector, recognizer;
  private final String[] dictionary;
  private final String lang;
  private final boolean fine;
  private final LinkedHashMap<Long, String> cache =
      new LinkedHashMap<Long, String>(192, .75f, true) {
        protected boolean removeEldestEntry(Map.Entry<Long, String> e) {
          return size() > 180;
        }
      };
  private float[] input = new float[0], prob = new float[0];
  private int[] queue = new int[0];
  private final float[][] norm = new float[3][256];

  OcrEngine(ByteBuffer det, ByteBuffer rec, String lang, boolean fine) throws OrtException {
    this.lang = lang;
    this.fine = fine;
    try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
      options.setIntraOpNumThreads(2);
      options.setInterOpNumThreads(1);
      options.addConfigEntry("session.intra_op.allow_spinning", "0");
      options.addConfigEntry("session.inter_op.allow_spinning", "0");
      options.setMemoryPatternOptimization(false);
      detector = env.createSession(det, options);
      try {
        recognizer = env.createSession(rec, options);
      } catch (OrtException e) {
        detector.close();
        throw e;
      }
    }
    dictionary = recognizer.getMetadata().getCustomMetadata().get("character").split("\n");
    float[] mean = {.485f, .456f, .406f}, std = {.229f, .224f, .225f};
    for (int c = 0; c < 3; c++)
      for (int g = 0; g < 256; g++) norm[c][g] = (g / 255f - mean[c]) / std[c];
  }

  private OnnxTensor tensor(int w, int h) throws OrtException {
    return OnnxTensor.createTensor(
        env, FloatBuffer.wrap(input, 0, 3 * w * h), new long[] {1, 3, h, w});
  }

  private static OrtSession.Result infer(OrtSession s, OnnxTensor tensor) throws OrtException {
    return s.run(Collections.singletonMap(s.getInputNames().iterator().next(), tensor));
  }

  List<Block> read(byte[] gray, int w, int h, BooleanSupplier invalid) throws OrtException {
    if (invalid.getAsBoolean()) return Collections.emptyList();
    float scale = Math.min(1f, (fine ? 1152f : 896f) / Math.max(w, h));
    int dw = Math.max(32, Math.round(w * scale / 32) * 32),
        dh = Math.max(32, Math.round(h * scale / 32) * 32);
    int n = dw * dh;
    if (input.length < n * 3) input = new float[n * 3];
    if (prob.length < n) {
      prob = new float[n];
      queue = new int[n];
    }
    for (int y = 0; y < dh; y++) {
      int yy = (y * h + h / 2) / dh;
      for (int x = 0; x < dw; x++) {
        int xx = (x * w + w / 2) / dw, i = y * dw + x, idx = yy * w + xx;
        int a = gray[idx] & 255;
        if (xx < w - 1 && yy < h - 1 && scale < .8f)
          a = (a + (gray[idx + 1] & 255) + (gray[idx + w] & 255) + (gray[idx + w + 1] & 255)) >> 2;
        input[i] = norm[0][a];
        input[i + n] = norm[1][a];
        input[i + 2 * n] = norm[2][a];
      }
    }
    try (OnnxTensor t = tensor(dw, dh);
        OrtSession.Result r = infer(detector, t)) {
      ((OnnxTensor) r.get(0)).getFloatBuffer().get(prob, 0, n);
    }
    List<Box> boxes = regions(dw, dh, w, h);
    boxes.sort(Comparator.comparingInt(p -> Math.abs(p.cy() - h / 2)));
    List<Block> lines = new ArrayList<>();
    int used = 0;
    for (Box p : boxes) {
      if (invalid.getAsBoolean() || ++used > (fine ? 34 : 23)) break;
      boolean vertical = lang.equals("ja") && p.height() > p.width() * 1.42;
      if (!vertical && p.height() > p.width() * 1.65) continue;
      long key = signature(gray, w, p);
      String str = cache.get(key);
      if (str == null) {
        str = recognize(gray, w, p, vertical);
        cache.put(key, str);
      }
      if (!str.isEmpty()) lines.add(new Block(p, str, vertical));
    }
    return join(lines, lang);
  }

  private static long signature(byte[] gray, int w, Box p) {
    long key = 31L * p.width() + 65537L * p.height();
    for (int y = p.t; y < p.b; y += Math.max(1, p.height() / 18))
      for (int x = p.l; x < p.r; x += Math.max(1, p.width() / 28))
        key = key * 131 + (gray[y * w + x] & 0xf0);
    return key;
  }

  // Connected components of the DB probability map. The output is already shrunk
  // by the text detector; restore the margins before CTC recognition.
  private List<Box> regions(int dw, int dh, int w, int h) {
    int n = dw * dh;
    ArrayList<Box> found = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      if (prob[i] < .31f) continue;
      int head = 0, end = 1, l = dw, r = 0, t = dh, b = 0;
      float sum = prob[i];
      prob[i] = 0;
      queue[0] = i;
      while (head < end) {
        int j = queue[head++], y = j / dw, x = j - y * dw;
        if (x < l) l = x;
        if (x > r) r = x;
        if (y < t) t = y;
        if (y > b) b = y;
        for (int v = Math.max(0, y - 1); v <= Math.min(y + 1, dh - 1); v++) {
          for (int u = Math.max(0, x - 1); u <= Math.min(x + 1, dw - 1); u++) {
            int id = v * dw + u;
            if (prob[id] > .31f) {
              sum += prob[id];
              prob[id] = 0;
              queue[end++] = id;
            }
          }
        }
      }
      int a = r - l + 1, d = b - t + 1;
      if (end < 19
          || sum / end < .54f
          || Math.min(a, d) < 3
          || Math.max(a, d) < 10
          || end < .19f * a * d) continue;
      float margin = Math.max(2f, .86f * a * d / (a + d));
      Box p =
          new Box(
              Math.max(0, (int) ((l - margin) * w / dw)),
              Math.max(0, (int) ((t - margin) * h / dh)),
              Math.min(w, (int) Math.ceil((r + 1 + margin) * w / dw)),
              Math.min(h, (int) Math.ceil((b + 1 + margin) * h / dh)));
      if (p.width() < 7
          || p.height() < 8
          || p.cy() < h * .034
          || p.cy() > h * .966
          || p.area() > w * h * .23) continue;
      if (Math.max(p.width(), p.height()) > Math.min(p.width(), p.height()) * 27) continue;
      found.add(p);
    }
    return found;
  }

  private String recognize(byte[] gray, int stride, Box p, boolean vert) throws OrtException {
    int sw = vert ? p.height() : p.width(), sh = vert ? p.width() : p.height();
    int rw = Math.max(16, Math.min(768, Math.round(48f * sw / sh)));
    int tw = Math.max(96, ((rw + 31) / 32) * 32), n = tw * 48;
    if (input.length < 3 * n) input = new float[3 * n];
    Arrays.fill(input, 0, 3 * n, 0f);
    for (int j = 0; j < 48; j++) {
      int sy = (sh * j + sh / 2) / 48;
      for (int i = 0; i < rw; i++) {
        int sx = (sw * i + sw / 2) / rw;
        int idx = vert ? (p.t + sx) * stride + p.r - 1 - sy : (p.t + sy) * stride + p.l + sx;
        int k = j * tw + i;
        input[k] = input[n + k] = input[2 * n + k] = (gray[idx] & 255) / 127.5f - 1f;
      }
    }
    try (OnnxTensor t = tensor(tw, 48);
        OrtSession.Result result = infer(recognizer, t)) {
      OnnxTensor out = (OnnxTensor) result.get(0);
      int classes = (int) out.getInfo().getShape()[2];
      FloatBuffer array = out.getFloatBuffer();
      float score = 0;
      int count = 0, last = 0;
      StringBuilder line = new StringBuilder();
      for (int offset = 0; offset + classes <= array.limit(); offset += classes) {
        int token = 0;
        float best = array.get(offset);
        if (best < .999f)
          for (int j = 1; j < classes; j++) {
            float a = array.get(offset + j);
            if (a > best) {
              best = a;
              token = j;
            }
          }
        if (token > 0 && token != last) {
          line.append(token > dictionary.length ? " " : dictionary[token - 1]);
          score += best;
          count++;
        }
        last = token;
      }
      if (count == 0 || score / count < .59f) return "";
      String text = Normalizer.normalize(line.toString(), Normalizer.Form.NFKC).trim();
      if (lang.equals("ja")) text = text.replace(" ", "");
      return plausible(text, lang) ? text : "";
    }
  }

  static boolean plausible(String text, String lang) {
    int letters = 0;
    boolean kana = false;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c >= 0x3041 && c < 0x3100) kana = true;
      if (lang.equals("en") && ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'))) letters++;
      if (lang.equals("ja") && ((c >= 0x3041 && c < 0x3100) || (c >= 0x3400 && c <= 0x9fff)))
        letters++;
      if (lang.equals("ko") && (c >= 0xac00 && c <= 0xd7a3 || c >= 0x3131 && c <= 0x318e))
        letters++;
    }
    // Large runs of hanzi without any kana are often Chinese UI or subtitles.
    if (lang.equals("ja") && !kana && (letters > 4 || text.matches(".*[这们吗译试读简页设屏开长悬隐显画语].*")))
      return false;
    return letters >= 2 || (letters == 1 && text.length() >= 2 && !lang.equals("en"));
  }

  private static boolean neighbors(Block a, Block b) {
    if (a.vertical != b.vertical) return false;
    Box p = a.box, q = b.box;
    int size = a.vertical ? p.width() : p.height(), other = a.vertical ? q.width() : q.height();
    if (Math.min(size, other) < Math.max(size, other) * .57) return false;
    int across = a.vertical ? Math.abs(p.cx() - q.cx()) : Math.abs(p.cy() - q.cy());
    int same =
        a.vertical
            ? Math.min(p.b, q.b) - Math.max(p.t, q.t)
            : Math.min(p.r, q.r) - Math.max(p.l, q.l);
    int length = a.vertical ? Math.min(p.height(), q.height()) : Math.min(p.width(), q.width());
    return across > .43 * Math.min(size, other)
        && across < .79 * (size + other)
        && same > length * .32;
  }

  static List<Block> join(List<Block> lines, String lang) {
    List<Block> blocks = new ArrayList<>();
    boolean[] seen = new boolean[lines.size()];
    for (int i = 0; i < seen.length; i++) {
      if (seen[i]) continue;
      seen[i] = true;
      List<Block> group = new ArrayList<>();
      group.add(lines.get(i));
      for (int k = 0; k < group.size(); k++)
        for (int j = 0; j < seen.length && group.size() < 7; j++) {
          if (!seen[j] && neighbors(group.get(k), lines.get(j))) {
            seen[j] = true;
            group.add(lines.get(j));
          }
        }
      boolean v = group.get(0).vertical;
      group.sort(Comparator.comparingInt(a -> v ? -a.box.cx() : a.box.cy()));
      StringBuilder text = new StringBuilder();
      Box b = group.get(0).box;
      for (Block line : group) {
        if (text.length() > 0 && !lang.equals("ja")) text.append(' ');
        text.append(line.text);
        b = b.union(line.box);
      }
      String str = text.toString();

      if (lang.equals("en") && str.length() > 5 && str.equals(str.toUpperCase(Locale.ROOT)))
        str = str.substring(0, 1) + str.substring(1).toLowerCase(Locale.ENGLISH);
      if (str.length() <= 200) blocks.add(new Block(b, str, v));
    }
    return blocks;
  }

  @Override
  public void close() throws OrtException {
    try {
      recognizer.close();
    } finally {
      detector.close();
    }
  }
}

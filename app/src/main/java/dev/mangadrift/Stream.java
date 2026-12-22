package dev.mangadrift;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.PixelFormat;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.MediaProjection;
import android.os.*;
import android.os.Process;
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.util.*;
import java.util.concurrent.*;

/**
 * Projection, registration, OCR and translation have separate scheduling domains. Only the newest
 * screen buffer is retained; neither inference stage gates touch or scrolling.
 */
final class Stream {
  interface Events {
    void display(Scene scene);

    List<Box> masks();

    void translate(List<String> texts);

    void error(String message);
  }

  static final class Label {
    final Box world;
    final String src, dst;

    Label(Box p, String src, String dst) {
      world = p;
      this.src = src;
      this.dst = dst;
    }
  }

  static final class Scene {
    final int w, h, dy, screenW, screenH;
    final List<Label> labels;

    Scene(int w, int h, int d, int sw, int sh, List<Label> list) {
      this.w = w;
      this.h = h;
      dy = d;
      screenW = sw;
      screenH = sh;
      labels = list;
    }
  }

  private final Context ctx;
  private final Options settings;
  private final Events ui;
  private final Handler main = new Handler(Looper.getMainLooper());
  private final HandlerThread thread =
      new HandlerThread("projection-motion", Process.THREAD_PRIORITY_DEFAULT);
  private final Handler frames;
  private final ExecutorService cpu =
      Executors.newSingleThreadExecutor(
          r ->
              new Thread(
                  () -> {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                    r.run();
                  },
                  "local-ocr"));
  private final MediaProjection projection;
  private final int density;
  private volatile boolean closed;
  private volatile int epoch;
  private int screenW, screenH, w, h, stride, dy;
  private int[] pixels = new int[0];
  private int[] snapshot = new int[0];
  private long nextFrame;
  private boolean framePending;
  private byte[] gray;
  private VirtualDisplay virtual;
  private ImageReader reader;
  private Motion motion;
  private OcrEngine engine;
  private boolean busy, paused, modelReady, need, hasFrame;
  private int lastPosition;
  private long lastStart, lastMove;
  private List<Box> masked = Collections.emptyList();
  private List<Label> labels = new ArrayList<>();
  private final Map<String, String> cache =
      new LinkedHashMap<String, String>(256, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> entry) {
          return size() > 360;
        }
      };
  private final Runnable settle =
      () -> {
        need = true;
        tryRead();
      };
  private final Runnable retry = this::tryRead;

  Stream(
      Context context,
      Options opts,
      MediaProjection projection,
      int sw,
      int sh,
      int dpi,
      Events ui) {
    ctx = context;
    settings = opts;
    this.projection = projection;
    this.ui = ui;
    density = dpi;
    thread.start();
    frames = new Handler(thread.getLooper());
    resize(sw, sh);
    cpu.execute(
        () -> {
          try {
            if (closed) return;
            engine = new OcrEngine(map("det"), map(opts.src()), opts.src(), opts.fine);
            frames.post(
                () -> {
                  modelReady = true;
                  tryRead();
                });
          } catch (Exception | LinkageError e) {
            error("识字模型未能启动，请检查手机内存或重新安装");
          }
        });
  }

  private ByteBuffer map(String key) throws IOException {
    try (AssetFileDescriptor afd = ctx.getAssets().openFd("ocr/" + key + ".onnx");
        FileInputStream f = afd.createInputStream()) {
      return f.getChannel()
          .map(FileChannel.MapMode.READ_ONLY, afd.getStartOffset(), afd.getLength());
    }
  }

  void resize(int sw, int sh) {
    frames.post(
        () -> {
          if (closed || sw < 80 || sh < 80 || screenW == sw && screenH == sh) return;
          screenW = sw;
          screenH = sh;
          float k = Math.min(1f, (settings.fine ? 2000f : 1280f) / Math.max(sw, sh));
          w = Math.max(2, Math.round(sw * k / 2) * 2);
          h = Math.max(2, Math.round(sh * k / 2) * 2);
          motion = new Motion(w, h);
          resetPage();
          try {
            if (virtual != null) virtual.setSurface(null);
            if (reader != null) reader.close();
            reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3);
            reader.setOnImageAvailableListener(this::scheduleFrame, frames);
            if (virtual == null) {
              virtual =
                  projection.createVirtualDisplay(
                      "MangaDrift",
                      w,
                      h,
                      density,
                      DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                      paused ? null : reader.getSurface(),
                      null,
                      frames);
              if (virtual == null) error("无法创建共享画面，请重试");
            } else {
              virtual.resize(w, h, density);
              if (!paused) virtual.setSurface(reader.getSurface());
            }
          } catch (RuntimeException e) {
            error("共享已停止，请重新授权");
          }
        });
  }

  void pause(boolean value) {
    frames.post(
        () -> {
          if (closed || value == paused) return;
          paused = value;
          resetPage();
          try {
            if (virtual != null) virtual.setSurface(paused ? null : reader.getSurface());
          } catch (RuntimeException e) {
            error("请重新开始共享");
          }
          if (value) {
            Arrays.fill(pixels, 0);
            if (!busy) clearCopy();
            cache.clear();
          }
        });
  }

  private void resetPage() {
    epoch++;
    dy = lastPosition = 0;
    lastMove = 0;
    need = true;
    hasFrame = false;
    lastStart = 0;
    if (motion != null) motion.reset();
    labels.clear();
    frames.removeCallbacks(settle);
    frames.removeCallbacks(retry);
    main.post(
        () -> {
          if (!closed) ui.translate(Collections.emptyList());
        });
    emit();
  }

  // Ignore our own captions only when they are actually composited into a
  // full-display stream. The mint registration bar is absent in app-only sharing.
  private List<Box> findOverlay() {
    List<Box> found = new ArrayList<>();
    for (Box box : ui.masks()) {
      int y = box.cy();
      if (y < 0 || y >= h) continue;
      int x0 = Math.max(0, box.l), x1 = Math.min(w, box.l + Math.max(8, w / 38));
      for (int x = x0; x < x1; x++) {
        int c = pixels[y * stride + x], r = c & 255, g = (c >> 8) & 255, b = (c >> 16) & 255;
        if (g - r > 68 && b - r > 31 && g > b + 7 && g > 130) {
          int side = pixels[y * stride + Math.max(0, Math.min(w - 1, box.l + 1))];
          if (((side >> 8) & 255) < 137) {
            found.add(box);
            break;
          }
        }
      }
    }
    return found;
  }

  // Coalesce fast display callbacks but never drop the last buffer when a gesture stops.
  // Avoid competing with the foreground comic app for a full CPU core at 90 or 120 Hz.
  private void scheduleFrame(ImageReader src) {
    if (closed || src != reader || framePending) return;
    long now = SystemClock.uptimeMillis();
    if (now >= nextFrame) onFrame(src);
    else {
      framePending = true;
      frames.postAtTime(
          () -> {
            framePending = false;
            if (!closed && reader != null) onFrame(reader);
          },
          nextFrame);
    }
  }

  private void onFrame(ImageReader src) {
    if (closed || src != reader) return;
    try (Image image = src.acquireLatestImage()) {
      if (image == null || paused) return;
      Image.Plane p = image.getPlanes()[0];
      stride = p.getRowStride() / 4;
      if (stride < w || p.getPixelStride() != 4) return;
      if (pixels.length < stride * h) pixels = new int[stride * h];
      IntBuffer raw = p.getBuffer().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
      if (raw.remaining() < stride * (h - 1) + w) return;
      raw.get(pixels, 0, Math.min(stride * h, raw.remaining()));
    } catch (IllegalStateException e) {
      return;
    }
    nextFrame = SystemClock.uptimeMillis() + 29;
    masked = findOverlay();
    int delta = motion.step(pixels, stride, masked);
    if (delta == Motion.CUT) {
      resetPage();
      motion.step(pixels, stride, masked);
    } else if (delta != 0) {
      dy += delta;
      lastMove = SystemClock.uptimeMillis();
      labels.removeIf(item -> item.world.b + dy < -h / 5 || item.world.t + dy > h * 6 / 5);
      emit();
      if (Math.abs(dy - lastPosition) >= Math.max(48, h / 10)) need = true;
      frames.removeCallbacks(settle);
      frames.postDelayed(settle, 145);
    }
    if (delta == 0 && motion.contentChanged) {
      frames.removeCallbacks(settle);
      frames.postDelayed(settle, 180);
    }
    hasFrame = true;
    tryRead();
  }

  private void tryRead() {
    if (closed || paused || !need || !modelReady || busy || !hasFrame) return;
    long t = SystemClock.uptimeMillis();
    if (t - lastStart < 230) {
      frames.removeCallbacks(retry);
      frames.postDelayed(retry, lastStart + 230 - t);
      return;
    }
    lastStart = t;
    lastPosition = dy;
    need = false;
    busy = true;
    if (gray == null || gray.length != w * h) gray = new byte[w * h];
    byte[] data = gray;
    final int pitch = stride;
    if (snapshot.length < pitch * h) snapshot = new int[pitch * h];
    // The UI-facing registration thread only performs one bulk copy. The CPU loop
    // and white masking below are performed by the lower-priority OCR worker.
    System.arraycopy(pixels, 0, snapshot, 0, pitch * h);
    final int[] copy = snapshot;
    // During scrolling existing speech bubbles are already registered. Mask their
    // source crops so recognizer time goes to newly exposed text first. A full
    // pass at rest corrects drift and recovers partially visible multi-line blocks.
    boolean moving = lastMove != 0 && t - lastMove < 140;
    List<Box> skip = new ArrayList<>(masked);
    if (moving)
      for (Label l : labels) {
        Box b = l.world.shift(dy);
        // A vertical column entering from an edge can grow taller; masking a
        // partial column would break it into independent fragments on each pass.
        if (b.t > 0 && b.b < h && b.height() < b.width() * 1.42f) skip.add(b);
      }
    final int sw = w, sh = h, e = epoch, position = dy;
    cpu.execute(
        () -> {
          try {
            prepare(copy, pitch, data, sw, sh, skip);
            List<OcrEngine.Block> blocks = engine.read(data, sw, sh, () -> closed || epoch != e);
            frames.post(
                () -> {
                  busy = false;
                  if (paused) clearCopy();
                  if (!closed && !paused && epoch == e) merge(blocks, position, moving);
                  tryRead();
                });
          } catch (Exception | LinkageError err) {
            error("识字运行异常，请关闭精细模式或重新开始");
          }
        });
  }

  private void clearCopy() {
    Arrays.fill(snapshot, 0);
    if (gray != null) Arrays.fill(gray, (byte) 0);
  }

  private static void prepare(int[] pixels, int stride, byte[] data, int w, int h, List<Box> skip) {
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++) {
        int c = pixels[y * stride + x];
        data[y * w + x] =
            (byte) (((c & 255) * 77 + ((c >> 8) & 255) * 150 + ((c >> 16) & 255) * 29) >>> 8);
      }
    for (Box p : skip) {
      int a = Math.max(0, p.l - 3), b = Math.min(w, p.r + 3);
      if (a < b)
        for (int y = Math.max(0, p.t - 3); y < Math.min(h, p.b + 3); y++)
          Arrays.fill(data, y * w + a, y * w + b, (byte) 255);
    }
  }

  private void merge(List<OcrEngine.Block> blocks, int pos, boolean moving) {
    // A result belongs to a document coordinate, never to the frame on which it returns.
    for (OcrEngine.Block b : blocks) {
      if (b.vertical && moving && !wholeColumn(b.box, h)) continue;
      Box world = b.box.shift(-pos);
      if (!world.shift(dy).visible(h)) continue;
      boolean incomplete = false;
      for (Label prev : labels) {
        // Keep a complete, already displayed result while the same bubble exits.
        if (moving
            && prev.dst != null
            && world.overlap(prev.world) > .66 * world.area()
            && world.area() < 1.15f * prev.world.area()) {
          incomplete = true;
          break;
        }
        if (world.overlap(prev.world) > .65 * world.area()
            && prev.world.area() > 1.26 * world.area()
            && (moving
                || b.box.t < h / 11
                || b.box.b > 10 * h / 11
                || prev.world.t + pos < 0
                || prev.world.b + pos > h)) {
          incomplete = true;
          break;
        }
      }
      if (incomplete) continue;
      labels.removeIf(
          old -> world.overlap(old.world) > .52 * Math.min(world.area(), old.world.area()));
      labels.add(new Label(world, b.text, cache.get(b.text)));
    }
    labels.removeIf(
        old ->
            !old.world.shift(dy).visible(h)
                || (!moving
                    && old.world.t + pos > h / 16
                    && old.world.b + pos < h * 15 / 16
                    && !matches(old, blocks, pos)));
    labels.sort(Comparator.comparingInt(old -> Math.abs(old.world.cy() + dy - h / 2)));
    if (labels.size() > 16) labels = new ArrayList<>(labels.subList(0, 16));
    ArrayList<String> request = new ArrayList<>();
    for (Label l : labels) if (l.dst == null) request.add(l.src);
    final int generation = epoch;
    main.post(
        () -> {
          if (!closed && generation == epoch) ui.translate(request);
        });
    emit();
  }

  static boolean wholeColumn(Box b, int height) {
    return b.t > height / 20 && b.b < height * 9 / 10;
  }

  private static boolean matches(Label old, List<OcrEngine.Block> items, int pos) {
    for (OcrEngine.Block b : items)
      if (b.text.equals(old.src) && old.world.shift(pos).overlap(b.box) > 0) return true;
    return false;
  }

  void translated(String src, String dst) {
    frames.post(
        () -> {
          if (closed || paused) return;
          cache.put(src, dst);
          boolean changed = false;
          for (int i = 0; i < labels.size(); i++) {
            Label p = labels.get(i);
            if (p.src.equals(src)) {
              labels.set(i, new Label(p.world, src, dst));
              changed = true;
            }
          }
          if (changed) emit();
        });
  }

  private Runnable nextPaint;

  private void emit() {
    Scene shot = new Scene(w, h, dy, screenW, screenH, new ArrayList<>(labels));
    int generation = epoch;
    if (nextPaint != null) main.removeCallbacks(nextPaint);
    nextPaint =
        () -> {
          if (!closed && generation == epoch) ui.display(shot);
        };
    main.post(nextPaint);
  }

  private void error(String msg) {
    main.post(
        () -> {
          if (!closed) ui.error(msg);
        });
  }

  void close() {
    closed = true;
    epoch++;
    frames.post(
        () -> {
          frames.removeCallbacksAndMessages(null);
          if (virtual != null) virtual.release();
          if (reader != null) reader.close();
          if (gray != null && !busy) Arrays.fill(gray, (byte) 0);
          pixels = new int[0];
          cpu.execute(
              () -> {
                try {
                  clearCopy();
                  if (engine != null) engine.close();
                } catch (Exception ignored) {
                }
              });
          cpu.shutdown();
          thread.quitSafely();
        });
  }
}

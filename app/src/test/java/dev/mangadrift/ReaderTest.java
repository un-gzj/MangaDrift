package dev.mangadrift;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public class ReaderTest {
  private static final int W = 360, H = 780;

  private static int[] paper(int offset, int seed) {
    int[] data = new int[(W + 8) * H];
    Random rng = new Random(seed);
    for (int y = 0; y < H; y++)
      for (int x = 0; x < W; x++) {
        int row = y + offset;
        int s = (row >> 2) * 54137 + (x >> 3) * 9043 + seed;
        int shade = ((s ^ (s >> 13)) * 0x6a09e667) >>> 24;
        if (x < W / 8 || x > W * 7 / 8 || row % 180 < 22) shade = 249;
        data[y * (W + 8) + x] = shade << 8;
      }
    return data;
  }

  @Test
  public void followsScrollAndReverseWithPaddedStride() {
    Motion motion = new Motion(W, H);
    int at = 0;
    motion.step(paper(0, 324), W + 8, Collections.emptyList());
    for (int delta : new int[] {3, 5, 14, 39, 67, 135, -27, -15, -1, 0}) {
      at += delta;
      assertEquals(-delta, motion.step(paper(at, 324), W + 8, Collections.emptyList()));
    }
  }

  @Test
  public void doesNotFollowItsOwnCaption() {
    Motion m = new Motion(W, H);
    m.step(paper(0, 5), W + 8, Collections.emptyList());
    int[] next = paper(37, 5);
    Box caption = new Box(46, 267, 321, 390);
    for (int y = caption.t; y < caption.b; y++)
      Arrays.fill(next, y * (W + 8) + caption.l, y * (W + 8) + caption.r, 0);
    assertEquals(-37, m.step(next, W + 8, Collections.singletonList(caption)));
  }

  @Test
  public void sceneReplacementInvalidatesOffsets() {
    Motion m = new Motion(W, H);
    m.step(paper(0, 5), W + 8, Collections.emptyList());
    int[] next = new int[(W + 8) * H];
    Arrays.fill(next, 0xff000000);
    assertEquals(Motion.CUT, m.step(next, W + 8, Collections.emptyList()));
    m.reset();
    assertEquals(0, m.step(paper(44, 38), W + 8, Collections.emptyList()));
  }

  @Test
  public void uniformPageDoesNotDrift() {
    Motion m = new Motion(W, H);
    int[] white = new int[W * H];
    Arrays.fill(white, -1);
    for (int k = 0; k < 12; k++) assertEquals(0, m.step(white, W, Collections.emptyList()));
  }

  @Test
  public void verticalJapaneseReadsRightToLeft() {
    OcrEngine.Block a = new OcrEngine.Block(new Box(40, 40, 66, 232), "行こう！", true);
    OcrEngine.Block b = new OcrEngine.Block(new Box(73, 41, 99, 200), "一緒に", true);
    OcrEngine.Block c = new OcrEngine.Block(new Box(200, 420, 243, 590), "ありがとう", true);
    List<OcrEngine.Block> result = OcrEngine.join(Arrays.asList(a, c, b), "ja");
    assertEquals(2, result.size());
    assertEquals("一緒に行こう！", result.get(0).text);
  }

  @Test
  public void menuAndNoiseNotRecirculated() {
    assertFalse(OcrEngine.plausible("简体中文", "ja"));
    assertFalse(OcrEngine.plausible("123.456", "en"));
    assertTrue(OcrEngine.plausible("元気ですか？", "ja"));
    assertTrue(OcrEngine.plausible("안녕하세요", "ko"));
    assertTrue(OcrEngine.plausible("Hi!", "en"));
  }

  @Test
  public void scrollDuringRecognitionHasWorldCoordinates() {
    int before = -130, after = -382;
    Box read = new Box(90, 482, 220, 561);
    Box world = read.shift(-before);
    assertEquals(230, world.shift(after).t);
    assertTrue(world.shift(after).visible(780));
    assertFalse(world.shift(-1200).visible(780));
  }

  @Test
  public void movingColumnIsNotTranslatedOneFragmentAtATime() {
    assertFalse(Stream.wholeColumn(new Box(480, 1100, 515, 1410), 1440));
    assertFalse(Stream.wholeColumn(new Box(480, 20, 515, 210), 1440));
    assertTrue(Stream.wholeColumn(new Box(480, 680, 515, 1210), 1440));
  }
}

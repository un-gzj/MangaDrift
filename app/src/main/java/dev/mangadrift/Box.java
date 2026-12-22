package dev.mangadrift;

/** Bounds in projection pixels, right/bottom exclusive. */
final class Box {
  final int l, t, r, b;

  Box(int l, int t, int r, int b) {
    this.l = l;
    this.t = t;
    this.r = r;
    this.b = b;
  }

  int width() {
    return r - l;
  }

  int height() {
    return b - t;
  }

  int area() {
    return width() * height();
  }

  int cx() {
    return (l + r) / 2;
  }

  int cy() {
    return (t + b) / 2;
  }

  Box shift(int dy) {
    return new Box(l, t + dy, r, b + dy);
  }

  Box union(Box other) {
    return new Box(
        Math.min(l, other.l), Math.min(t, other.t), Math.max(r, other.r), Math.max(b, other.b));
  }

  int overlap(Box q) {
    return Math.max(0, Math.min(r, q.r) - Math.max(l, q.l))
        * Math.max(0, Math.min(b, q.b) - Math.max(t, q.t));
  }

  boolean visible(int h) {
    return cy() >= 0 && cy() < h;
  }

  public String toString() {
    return l + "," + t + "-" + r + "," + b;
  }
}

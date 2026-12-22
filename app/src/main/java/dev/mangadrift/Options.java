package dev.mangadrift;

import android.content.*;
import android.os.*;

final class Options {
  static final String[] SRC = {"ja", "ko", "en"}, SRC_NAME = {"日语", "韩语", "英语"};
  static final String[] DST = {"zh", "en", "es", "fr"}, DST_NAME = {"简体中文", "英语", "西班牙语", "法语"};
  final SharedPreferences prefs;
  final int from, to, size;
  final boolean fine;

  Options(Context ctx) {
    prefs = ctx.getSharedPreferences("reader", Context.MODE_PRIVATE);
    from = prefs.getInt("from", 0);
    to = prefs.getInt("to", 0);
    size = prefs.getInt("size", 15);
    fine = prefs.getBoolean("fine", false);
  }

  String src() {
    return SRC[from];
  }

  String dst() {
    return DST[to];
  }

  String summary() {
    return SRC_NAME[from] + " → " + DST_NAME[to];
  }

  static int dp(Context c, float x) {
    return Math.round(x * c.getResources().getDisplayMetrics().density);
  }
}

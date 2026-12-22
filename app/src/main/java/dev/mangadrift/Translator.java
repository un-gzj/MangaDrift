package dev.mangadrift;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.*;
import android.webkit.*;
import java.io.*;
import java.util.*;
import org.json.*;

/**
 * A private, asset-only WebView hosts the MPL Bergamot engine. No JavaScript bridge, storage,
 * external URLs or network permission. Inference runs in the renderer.
 */
final class Translator {
  interface Events {
    void ready();

    void fail(String message);

    void result(String src, String translated);
  }

  private static final String ORIGIN = "https://appassets.androidplatform.net/";
  private final Handler main = new Handler(Looper.getMainLooper());
  private final Events events;
  private WebView view;
  private final LinkedHashSet<String> pending = new LinkedHashSet<>();
  private final HashSet<String> active = new HashSet<>();
  private boolean loaded, ended;
  private final Runnable timeout = () -> fail("翻译引擎响应超时，请更新系统 WebView 后重试");

  @SuppressLint("SetJavaScriptEnabled")
  Translator(Context ctx, Options cfg, Events listener) {
    events = listener;
    view = new WebView(ctx);
    WebSettings s = view.getSettings();
    s.setJavaScriptEnabled(true);
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);
    s.setBlockNetworkLoads(true);
    s.setCacheMode(WebSettings.LOAD_NO_CACHE);
    s.setDomStorageEnabled(false);
    view.setWebViewClient(
        new WebViewClient() {
          @Override
          public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            return true;
          }

          @Override
          public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
            String url = request.getUrl().toString();
            if (url.startsWith(ORIGIN)) {
              String path = url.substring(ORIGIN.length());
              if (path.matches(
                  "index\\.html|bergamot\\.(js|wasm)|translate\\.js|mt/[a-z]{4}-(model|lex|vocab|srcvocab|trgvocab)")) {
                String type =
                    path.endsWith(".html")
                        ? "text/html"
                        : path.endsWith(".js")
                            ? "application/javascript"
                            : path.endsWith(".wasm")
                                ? "application/wasm"
                                : "application/octet-stream";
                try {
                  return new WebResourceResponse(
                      type,
                      path.startsWith("mt/") || path.endsWith("wasm") ? null : "UTF-8",
                      ctx.getAssets().open(path));
                } catch (IOException ignored) {
                }
              }
            }
            return new WebResourceResponse(
                "text/plain",
                "UTF-8",
                404,
                "Missing",
                Collections.emptyMap(),
                new ByteArrayInputStream(new byte[0]));
          }

          @Override
          public void onPageFinished(WebView v, String url) {
            if (ended || !url.equals(ORIGIN + "index.html")) return;
            v.evaluateJavascript(
                "Drift.init('" + cfg.src() + "','" + cfg.dst() + "'); true", answer -> poll());
          }

          @Override
          public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
            main.post(() -> fail("手机内存不足或翻译引擎意外退出，请重新开始"));
            return true;
          }
        });
    main.postDelayed(timeout, 55000);
    view.loadUrl(ORIGIN + "index.html");
  }

  private void poll() {
    if (ended) return;
    view.evaluateJavascript(
        "Drift.status()",
        s -> {
          if (ended) return;
          if ("1".equals(s)) {
            loaded = true;
            main.removeCallbacks(timeout);
            events.ready();
            drain();
          } else if ("0".equals(s)) main.postDelayed(this::poll, 130);
          else fail("无法加载离线模型，请更新 Android 系统 WebView 后重试");
        });
  }

  // Each call describes the whole current viewport. Replace stale work instead of queueing pages.
  void want(List<String> text) {
    if (ended) return;
    pending.clear();
    pending.addAll(text);
    pending.removeAll(active);
    drain();
  }

  private void drain() {
    if (ended || !loaded || !active.isEmpty() || pending.isEmpty()) return;
    ArrayList<String> batch = new ArrayList<>();
    for (String s : pending) {
      batch.add(s);
      if (batch.size() == 3) break;
    }
    pending.removeAll(batch);
    active.addAll(batch);
    main.postDelayed(timeout, 30000);
    String args =
        new JSONArray(batch).toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
    view.evaluateJavascript(
        "Drift.run(" + args + ")",
        raw -> {
          if (ended) return;
          main.removeCallbacks(timeout);
          try {
            JSONArray values = new JSONArray(raw == null ? "null" : raw);
            for (int i = 0; i < batch.size(); i++) events.result(batch.get(i), values.getString(i));
          } catch (JSONException ex) {
            fail("离线翻译失败，请停止后重试");
            return;
          }
          active.clear();
          drain();
        });
  }

  private void fail(String msg) {
    if (!ended) {
      close();
      events.fail(msg);
    }
  }

  void close() {
    if (ended) return;
    ended = true;
    main.removeCallbacksAndMessages(null);
    view.destroy();
    view = null;
    pending.clear();
    active.clear();
  }
}

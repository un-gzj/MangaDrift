package dev.mangadrift;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.media.projection.*;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.Toast;
import java.util.*;

public final class ReaderService extends Service
    implements Overlay.Actions, Stream.Events, Translator.Events {
  static final String START = "start", END = "end", BALL = "ball", SWITCH = "switch";
  static final String CHANNEL = "reading";
  private static final int ID = 64;
  static volatile ReaderService current;
  private static boolean onSettings;

  static void settingsVisible(boolean visible) {
    onSettings = visible;
    if (current != null) current.refresh();
  }

  private MediaProjection projection;
  private Stream stream;
  private Translator translator;
  private Overlay overlay;
  private Options opts;
  private boolean ending, ready, screenVisible = true;
  boolean running = true, hidden = false;
  private boolean foreground;
  private final BroadcastReceiver lock =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
          finishReading();
        }
      };
  private final MediaProjection.Callback callback =
      new MediaProjection.Callback() {
        @Override
        public void onStop() {
          finishReading();
        }

        @Override
        public void onCapturedContentResize(int width, int height) {
          if (stream != null) stream.resize(width, height);
        }

        @Override
        public void onCapturedContentVisibilityChanged(boolean visible) {
          if (ending || screenVisible == visible) return;
          screenVisible = visible;
          refresh();
        }
      };

  @Override
  public IBinder onBind(Intent i) {
    return null;
  }

  @Override
  public void onCreate() {
    super.onCreate();
    opts = new Options(this);
    NotificationChannel c =
        new NotificationChannel(CHANNEL, "阅读控制", NotificationManager.IMPORTANCE_LOW);
    c.setDescription("暂停翻译、找回悬浮球或结束屏幕共享");
    c.setShowBadge(false);
    getSystemService(NotificationManager.class).createNotificationChannel(c);
    if (Build.VERSION.SDK_INT >= 33)
      registerReceiver(lock, new IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED);
    else registerReceiver(lock, new IntentFilter(Intent.ACTION_SCREEN_OFF));
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int id) {
    if (ending || intent == null) {
      finishReading();
      return START_NOT_STICKY;
    }
    String cmd = intent.getAction();
    if (START.equals(cmd) && projection == null) {
      try {
        Intent data = intent.getParcelableExtra("grant");
        if (data == null) {
          finishReading();
          return START_NOT_STICKY;
        }
        if (Build.VERSION.SDK_INT >= 29)
          startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(ID, notification());
        foreground = true;
        projection =
            getSystemService(MediaProjectionManager.class)
                .getMediaProjection(Activity.RESULT_OK, data);
        if (projection == null) {
          fail("请重新允许屏幕共享");
          return START_NOT_STICKY;
        }
        projection.registerCallback(callback, new Handler(Looper.getMainLooper()));
        current = this;
        overlay = new Overlay(this, opts, this);
        DisplayMetrics dm = metrics();
        stream =
            new Stream(
                this, opts, projection, dm.widthPixels, dm.heightPixels, dm.densityDpi, this);
        translator = new Translator(this, opts, this);
        refresh();
      } catch (RuntimeException | LinkageError e) {
        fail("启动失败，请检查悬浮窗授权和系统 WebView 组件");
      }
    } else if (END.equals(cmd) || projection == null) finishReading();
    else if (BALL.equals(cmd)) {
      if (hidden) restore();
      else hide();
    } else if (SWITCH.equals(cmd)) toggle();
    return START_NOT_STICKY;
  }

  private DisplayMetrics metrics() {
    DisplayMetrics m = new DisplayMetrics();
    getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(m);
    return m;
  }

  @Override
  public void onConfigurationChanged(Configuration newConfig) {
    super.onConfigurationChanged(newConfig);
    if (ending || overlay == null) return;
    overlay.geometry();
    if (Build.VERSION.SDK_INT < 34 && stream != null) {
      DisplayMetrics m = metrics();
      stream.resize(m.widthPixels, m.heightPixels);
    }
  }

  @Override
  public void toggle() {
    if (hidden) restore();
    else {
      running = !running;
      refresh();
    }
  }

  @Override
  public void hide() {
    hidden = true;
    running = false;
    refresh();
  }

  private void restore() {
    hidden = false;
    running = true;
    refresh();
  }

  @Override
  public void ready() {
    ready = true;
    refresh();
  }

  @Override
  public void fail(String message) {
    error(message);
  }

  @Override
  public void display(Stream.Scene s) {
    if (live() && overlay != null) overlay.update(s);
  }

  @Override
  public List<Box> masks() {
    Overlay o = overlay;
    return o == null ? Collections.emptyList() : o.masks();
  }

  @Override
  public void translate(List<String> texts) {
    if (translator != null) translator.want(live() ? texts : Collections.emptyList());
  }

  @Override
  public void result(String src, String dst) {
    if (live() && stream != null) stream.translated(src, dst);
  }

  @Override
  public void error(String message) {
    if (ending) return;
    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    finishReading();
  }

  private boolean live() {
    return !ending && running && !hidden && screenVisible && !onSettings;
  }

  private void refresh() {
    if (ending || overlay == null) return;
    try {
      overlay.show(!hidden && !onSettings && screenVisible, live(), ready);
      if (stream != null) stream.pause(!live());
      if (foreground) getSystemService(NotificationManager.class).notify(ID, notification());
    } catch (RuntimeException e) {
      error("悬浮窗暂时不可用，请检查权限");
    }
  }

  String status() {
    return hidden
        ? "球已隐藏 · 已暂停"
        : !running ? "翻译已暂停" : !screenVisible ? "等待回到共享的应用" : !ready ? "正在加载离线模型" : "正在翻译";
  }

  private Notification.Action button(String name, String action, int index) {
    PendingIntent pi =
        PendingIntent.getService(
            this,
            index,
            new Intent(this, ReaderService.class).setAction(action),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    return new Notification.Action.Builder(null, name, pi).build();
  }

  private Notification notification() {
    PendingIntent home =
        PendingIntent.getActivity(
            this,
            5,
            new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    Notification.Builder b =
        new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.notify_icon)
            .setContentTitle("漫译球  ·  " + status())
            .setContentText(opts.summary() + "    点击管理屏幕共享")
            .setContentIntent(home)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE);
    if (Build.VERSION.SDK_INT >= 31)
      b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
    if (!hidden) b.addAction(button(running ? "暂停" : "继续", SWITCH, 1));
    b.addAction(button(hidden ? "显示并继续" : "隐藏球", BALL, 2));
    b.addAction(button("结束共享", END, 3));
    return b.build();
  }

  private void finishReading() {
    if (ending) return;
    ending = true;
    current = null;
    if (stream != null) {
      stream.close();
      stream = null;
    }
    if (projection != null) {
      projection.unregisterCallback(callback);
      projection.stop();
      projection = null;
    }
    if (overlay != null) {
      try {
        overlay.close();
      } catch (RuntimeException ignored) {
      }
      overlay = null;
    }
    if (translator != null) {
      translator.close();
      translator = null;
    }
    if (foreground) {
      stopForeground(STOP_FOREGROUND_REMOVE);
      foreground = false;
    }
    stopSelf();
  }

  @Override
  public void onTaskRemoved(Intent rootIntent) {
    finishReading();
  }

  @Override
  public void onDestroy() {
    finishReading();
    unregisterReceiver(lock);
    super.onDestroy();
  }
}

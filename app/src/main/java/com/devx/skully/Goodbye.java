package com.devx.skully;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Takes Skully's card down once the music has been paused for a while. A sleeping phone stops timers, so it also looks at the clock when the screen comes on. */
final class Goodbye {
    static final long AFTER = 5 * 60000;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Context ctx;
    private final Runnable leave;
    private long since;   // 0 = playing, or already gone
    private final Runnable check = this::check;
    private final BroadcastReceiver screen = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { check(); } };

    Goodbye(Context c, Runnable leave) { ctx = c; this.leave = leave; c.registerReceiver(screen, new IntentFilter(Intent.ACTION_SCREEN_ON)); }

    /** call on every update; only the moment it was first paused counts */
    void state(boolean playing) {
        if (playing) { since = 0; h.removeCallbacks(check); }
        else if (since == 0) { since = SystemClock.elapsedRealtime(); h.postDelayed(check, AFTER); }
    }
    private void check() {
        if (since == 0) return;
        long left = since + AFTER - SystemClock.elapsedRealtime();
        h.removeCallbacks(check);
        if (left > 0) h.postDelayed(check, left); else { since = 0; leave.run(); }
    }
    void close() { since = 0; h.removeCallbacks(check); try { ctx.unregisterReceiver(screen); } catch (Exception ignored) { } }
}

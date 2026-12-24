package com.devx.skully;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import androidx.core.app.NotificationCompat;

import java.util.Locale;

/** Skully's own card in the pull-down: the moving face, the song line and the buttons. Used for his songs and for Spotify's. */
final class Card {
    private static final String CH = "skully_card";
    private static final String[] FACES = {"main", "chill", "love", "beast"};
    private static final int[][] FRAMES = {
            {R.drawable.sk_main_0, R.drawable.sk_main_1, R.drawable.sk_main_2, R.drawable.sk_main_3, R.drawable.sk_main_4, R.drawable.sk_main_5, R.drawable.sk_main_6, R.drawable.sk_main_7},
            {R.drawable.sk_chill_0, R.drawable.sk_chill_1, R.drawable.sk_chill_2, R.drawable.sk_chill_3, R.drawable.sk_chill_4, R.drawable.sk_chill_5, R.drawable.sk_chill_6, R.drawable.sk_chill_7},
            {R.drawable.sk_love_0, R.drawable.sk_love_1, R.drawable.sk_love_2, R.drawable.sk_love_3, R.drawable.sk_love_4, R.drawable.sk_love_5, R.drawable.sk_love_6, R.drawable.sk_love_7},
            {R.drawable.sk_beast_0, R.drawable.sk_beast_1, R.drawable.sk_beast_2, R.drawable.sk_beast_3, R.drawable.sk_beast_4, R.drawable.sk_beast_5, R.drawable.sk_beast_6, R.drawable.sk_beast_7}};
    private static final int[] BIG_FACE = {R.id.f0, R.id.f1, R.id.f2, R.id.f3, R.id.f4, R.id.f5, R.id.f6, R.id.f7};
    private static final int[] MINI_FACE = {R.id.m0, R.id.m1, R.id.m2, R.id.m3, R.id.m4, R.id.m5, R.id.m6, R.id.m7};
    private static final int[] BARS = {R.id.bar_main, R.id.bar_chill, R.id.bar_love, R.id.bar_beast};
    private static final int[] PANELS = {R.drawable.panel_main, R.drawable.panel_chill, R.drawable.panel_love, R.drawable.panel_beast};
    private static final int[] BUTTONS = {R.drawable.big_main, R.drawable.big_chill, R.drawable.big_love, R.drawable.big_beast};

    String title = "", artist = "";
    boolean spotify, playing, shuffle;
    long pos, dur;
    Bitmap cover;

    /** the vibe he started the music from picks the face (main, chill, love or beast) */
    static void setFace(Context c, String face) { Auth.prefs(c).edit().putString("face", face).apply(); }
    private static int face(Context c) {
        String f = Auth.prefs(c).getString("face", "main");
        for (int i = 0; i < FACES.length; i++) if (FACES[i].equals(f)) return i;
        return 0;
    }

    static boolean allowed(Context c) { return c.getSystemService(NotificationManager.class).areNotificationsEnabled(); }

    static void channel(Context c) {
        NotificationChannel ch = new NotificationChannel(CH, "Skully player", NotificationManager.IMPORTANCE_DEFAULT);   // shown open, near the top...
        ch.setSound(null, null); ch.enableVibration(false); ch.setShowBadge(false);                                      // ...but it never makes a sound
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        c.getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }

    Notification build(Context c, Class<? extends Service> svc) {
        channel(c);
        int f = playing || spotify ? face(c) : 1;   // his own song paused: Skully sleeps, in blue
        RemoteViews big = new RemoteViews(c.getPackageName(), R.layout.card_big), small = new RemoteViews(c.getPackageName(), R.layout.card_small);
        for (RemoteViews v : new RemoteViews[]{big, small}) {
            v.setTextViewText(R.id.title, title);
            v.setTextViewText(R.id.artist, artist);
            if (spotify) v.setInt(R.id.artist, "setMaxWidth", (int) (74 * c.getResources().getDisplayMetrics().density));   // room for the Spotify logo
            v.setViewVisibility(R.id.splogo, spotify ? View.VISIBLE : View.GONE);
            v.setViewVisibility(R.id.fbox, spotify ? View.GONE : View.VISIBLE);
            v.setViewVisibility(R.id.cover, spotify ? View.VISIBLE : View.GONE);
            if (spotify) { if (cover != null) v.setImageViewBitmap(R.id.cover, cover); else v.setImageViewResource(R.id.cover, R.drawable.c_nocover); }
            else skully(v, BIG_FACE, R.id.fflip, R.id.fsleep, f);
            v.setImageViewResource(R.id.pp, playing ? R.drawable.c_pause : R.drawable.c_play);
            v.setContentDescription(R.id.pp, playing ? "Pause" : "Play");
            v.setInt(R.id.pp, "setBackgroundResource", BUTTONS[f]);
            v.setOnClickPendingIntent(R.id.pp, act(c, svc, playing ? "pause" : "resume", 12));
            v.setOnClickPendingIntent(R.id.next, act(c, svc, "next", 13));
        }
        // beside a Spotify cover, never on it
        big.setViewVisibility(R.id.mbox, spotify ? View.VISIBLE : View.GONE);
        if (spotify) skully(big, MINI_FACE, R.id.mflip, R.id.msleep, f);
        big.setInt(R.id.panel, "setBackgroundResource", PANELS[f]);
        for (int i = 0; i < BARS.length; i++) big.setViewVisibility(BARS[i], i == f ? View.VISIBLE : View.GONE);
        big.setProgressBar(BARS[f], 1000, dur <= 0 ? 0 : (int) Math.min(1000, pos * 1000 / dur), false);
        big.setChronometer(R.id.pos, SystemClock.elapsedRealtime() - pos, null, playing);
        big.setTextViewText(R.id.dur, String.format(Locale.US, "%02d:%02d", dur / 60000, dur / 1000 % 60));
        big.setImageViewResource(R.id.shuf, shuffle ? R.drawable.c_shuffle_on : R.drawable.c_shuffle);
        big.setOnClickPendingIntent(R.id.shuf, act(c, svc, "shuffle", 14));
        big.setOnClickPendingIntent(R.id.prev, act(c, svc, "prev", 11));
        big.setOnClickPendingIntent(R.id.close, act(c, svc, "stop", 15));
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_note).setContentIntent(open).setOnlyAlertOnce(true).setOngoing(playing).setShowWhen(false)
                .setDeleteIntent(playing ? null : act(c, svc, "gone", 16))   // if his phone lets him swipe a paused card away, it stays away
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setColor(0xFF17103F).setColorized(true)
                .setContentTitle(title).setContentText(artist)
                .setCustomContentView(small).setCustomBigContentView(big)
                .setStyle(new NotificationCompat.DecoratedCustomViewStyle()).build();
    }

    private void skully(RemoteViews v, int[] ids, int flip, int sleep, int f) {
        v.setViewVisibility(flip, playing ? View.VISIBLE : View.GONE);
        v.setViewVisibility(sleep, playing ? View.GONE : View.VISIBLE);
        for (int i = 0; i < ids.length; i++) v.setImageViewResource(ids[i], FRAMES[f][i]);
    }

    private static PendingIntent act(Context c, Class<? extends Service> svc, String a, int rc) {
        return PendingIntent.getService(c, rc, new Intent(c, svc).setAction(a).putExtra("arg", "toggle"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}

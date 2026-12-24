package com.devx.skully;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/** Keeps Skully's card up while Spotify plays, also after Skully is closed. Spotify makes the sound; this is only the card and its buttons. */
public class SpotifyCard extends Service {
    private static SpotifyCard self;
    private static boolean wanted;
    private static final int ID = 8;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Goodbye bye;
    private int over;   // checks since the song should have ended

    /** Spotify told us something new */
    static void update(Context c) {
        SpotifyLink s = SpotifyLink.get(c);
        if (s.playing && !LocalPlayer.playing()) {
            LocalPlayer.stepAside();   // one Skully card at a time
            if (!Card.allowed(c)) return;
            if (self == null && !wanted) {
                wanted = true;
                try { c.startForegroundService(new Intent(c, SpotifyCard.class)); }
                catch (Exception e) { wanted = false; }   // Android only allows this while Skully is open; the next play from Skully shows it
                return;
            }
        }
        if (self != null) self.show();
    }

    static void hide() { if (self != null) self.end(); }

    @Override public IBinder onBind(Intent i) { return null; }
    @Override public void onCreate() { super.onCreate(); self = this; bye = new Goodbye(this, this::leave); }
    @Override public void onDestroy() { bye.close(); h.removeCallbacksAndMessages(null); if (self == this) { self = null; wanted = false; } super.onDestroy(); }

    /** Skully was swiped away: a paused card goes with it, a playing one stays */
    @Override public void onTaskRemoved(Intent i) { if (!SpotifyLink.get(this).playing) { leave(); SpotifyLink.get(this).disconnect(); } }

    /** done with the card; with Skully closed there's no need to keep listening to Spotify either */
    private void leave() { end(); if (!SpotifyLink.get(this).onScreen()) SpotifyLink.get(this).disconnect(); }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && "gone".equals(i.getAction())) { leave(); return START_NOT_STICKY; }
        self = this;
        SpotifyLink s = SpotifyLink.get(this);
        show();
        String a = i == null || i.getAction() == null ? "" : i.getAction();
        switch (a) {
            case "pause": s.pause(); break;
            case "resume": s.resume(); break;
            case "next": s.next(); break;
            case "prev": s.prev(); break;
            case "shuffle": s.shuffle(!s.card.shuffle); break;
            case "stop": s.pause(); end(); break;
            default: if (LocalPlayer.playing()) end(); break;   // his own song started in the meantime
        }
        return START_NOT_STICKY;
    }

    private void end() { bye.state(true); h.removeCallbacksAndMessages(null); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); self = null; wanted = false; }

    private void show() {
        SpotifyLink s = SpotifyLink.get(this);
        Notification n = s.cardNow().build(this, SpotifyCard.class);
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); else startForeground(ID, n);
        h.removeCallbacksAndMessages(null);
        bye.state(s.playing);
        if (s.playing) h.postDelayed(this::tick, 2000);
    }

    /** moves the song line; rests while the screen is off */
    private void tick() {
        SpotifyLink s = SpotifyLink.get(this);
        // Spotify was closed or went quiet without telling us
        over = s.cardNow().dur > 0 && s.card.pos >= s.card.dur ? over + 1 : 0;
        if (!s.connected() || over > 15) { leave(); return; }
        if (getSystemService(PowerManager.class).isInteractive()) show(); else h.postDelayed(this::tick, 2000);
    }
}

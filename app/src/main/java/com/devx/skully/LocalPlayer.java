package com.devx.skully;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.audiofx.Visualizer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;

/** Plays his own uploaded songs, with the screen off too: lock screen and earbud controls, and the live visualiser. */
public class LocalPlayer extends Service {
    interface Listener { void onLocal(String json); void onViz(float[] levels); void onError(String text); }
    static Listener listener;
    static LocalPlayer self;

    private MediaPlayer mp;
    private MediaSessionCompat session;
    private Visualizer viz;
    private AudioManager am;
    private AudioFocusRequest focus;
    private final Handler h = new Handler(Looper.getMainLooper());
    private JSONArray queue = new JSONArray();
    private int index = -1;
    private boolean repeat, shuffle;
    private static final String CH = "skully_play";
    private Goodbye bye;
    // Android may close a paused player after its card is gone; this lets Play carry on from the same place
    private static JSONArray keptQueue;
    private static int keptIndex = -1, keptPos;
    private boolean aside;   // paused, and Spotify has the card

    static boolean playing() { try { return self != null && self.mp != null && self.mp.isPlaying(); } catch (Exception e) { return false; } }
    /** Spotify is about to play */
    static void pauseIfOn() { if (playing()) self.pause(); }
    /** Spotify is playing: its card replaces this one (the song stays ready in the app) */
    static void stepAside() { if (self != null && !self.aside) { self.aside = true; self.foreground(false); } }

    static void command(android.content.Context c, String action, String arg) {
        Intent i = new Intent(c, LocalPlayer.class).setAction(action).putExtra("arg", arg == null ? "" : arg);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        self = this;
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "Playing", NotificationManager.IMPORTANCE_LOW));
        session = new MediaSessionCompat(this, "Skully");
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { skip(1); }
            @Override public void onSkipToPrevious() { skip(-1); }
            @Override public void onSeekTo(long pos) { if (mp != null) { mp.seekTo((int) pos); report(); } }
            @Override public void onStop() { stopAll(); }
        });
        session.setActive(true);
        bye = new Goodbye(this, this::leave);
        if (keptQueue != null) { queue = keptQueue; index = keptIndex; keptQueue = null; }
    }

    /** Skully was swiped away: a paused card goes with it, a playing one stays */
    @Override public void onTaskRemoved(Intent i) { if (!playing()) stopAll(); }

    /** paused for a while, or he swiped the card away. With Skully still open the song stays ready in the app. */
    private void leave() { if (listener == null) stopAll(); else stepAside(); }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && "gone".equals(i.getAction())) { leave(); return START_NOT_STICKY; }
        foreground(true);
        String a = i == null ? "" : String.valueOf(i.getAction()), arg = i == null ? "" : i.getStringExtra("arg");
        try {
            switch (a) {
                case "play": { JSONObject j = new JSONObject(arg); queue = j.getJSONArray("ids"); start(j.optInt("index", 0)); break; }
                case "pause": pause(); break;
                case "resume": resume(); break;
                case "next": skip(1); break;
                case "prev": skip(-1); break;
                case "seek": if (mp != null) { mp.seekTo(Integer.parseInt(arg)); report(); } break;
                case "shuffle": shuffle = "toggle".equals(arg) ? !shuffle : "1".equals(arg); report(); break;
                case "repeat": repeat = "1".equals(arg); report(); break;
                case "stop": stopAll(); break;
                default: break;
            }
        } catch (Exception e) { report(); }
        return START_NOT_STICKY;
    }

    private JSONObject current() { return index < 0 || index >= queue.length() ? null : Uploads.find(this, queue.optString(index)); }

    private void start(int i) {
        release();
        index = i;
        JSONObject s = current();
        if (s == null) { stopAll(); return; }
        File f = new File(Uploads.dir(this), s.optString("file"));
        try {
            if (!f.exists() || f.length() == 0) throw new Exception("the file is missing on this phone. Delete it and add it again.");
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            // open the file ourselves and hand the player the open file (works where a path can be refused)
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { mp.setDataSource(in.getFD()); }
            mp.setOnCompletionListener(m -> { if (repeat) { mp.seekTo(0); mp.start(); report(); } else skip(1); });
            mp.setOnErrorListener((m, what, extra) -> { err(s, "the player stopped (" + what + "/" + extra + ")"); release(); report(); return true; });
            mp.prepare();
            if (!askFocus()) { err(s, "another app is holding the sound. Try again."); }
            else mp.start();
        } catch (Exception e) { err(s, e.getMessage()); release(); }
        // the visualiser never stops a song from playing
        if (mp != null) try { visualiser(); } catch (Throwable t) { viz = null; }
        meta(s); report(); tick();
    }

    // ONE sound request for the whole time we play. (A new request per song made Android tell the old one it lost
    // the sound, and that paused the song that had just started: only the first song ever played.)
    private boolean pausedByOthers;
    private boolean askFocus() {
        if (focus == null) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setOnAudioFocusChangeListener(ch -> {
                        if (ch == AudioManager.AUDIOFOCUS_LOSS) { pausedByOthers = false; pause(); }
                        else if (ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) { pausedByOthers = mp != null && mp.isPlaying(); pause(); }   // a call, a voice note
                        else if (ch == AudioManager.AUDIOFOCUS_GAIN && pausedByOthers) { pausedByOthers = false; if (mp != null) { mp.start(); report(); tick(); } }
                    }, h)
                    .build();
        }
        return am.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void err(JSONObject s, String why) {
        if (listener != null) listener.onError("Couldn't play " + s.optString("title") + ": " + (why == null ? "unknown error" : why));
    }

    void pause() { if (mp != null && mp.isPlaying()) mp.pause(); report(); }
    void resume() { if (mp != null && !mp.isPlaying() && askFocus()) { mp.start(); tick(); } else if (mp == null && current() != null) { start(index); if (mp != null && keptPos > 0) mp.seekTo(keptPos); } keptPos = 0; report(); }

    private void skip(int d) {
        int n = queue.length();
        if (n == 0) { stopAll(); return; }
        if (d < 0 && mp != null && mp.getCurrentPosition() > 3000) { mp.seekTo(0); report(); return; }
        int next = shuffle ? (int) (Math.random() * n) : index + d;
        if (next >= n) { pause(); if (mp != null) mp.seekTo(0); report(); return; }   // end of the list: stop on the last song
        start(Math.max(0, next));
    }

    private void stopAll() {
        release(); index = -1; report();
        if (focus != null) { am.abandonAudioFocusRequest(focus); focus = null; }
        foreground(false); stopSelf();
    }

    private void release() {
        try { if (viz != null) { viz.setEnabled(false); viz.release(); } } catch (Exception ignored) { }
        viz = null;
        try { if (mp != null) mp.release(); } catch (Exception ignored) { }
        mp = null;
    }

    private void visualiser() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        try {
            viz = new Visualizer(mp.getAudioSessionId());
            viz.setCaptureSize(Visualizer.getCaptureSizeRange()[1] >= 512 ? 512 : Visualizer.getCaptureSizeRange()[1]);
            viz.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer v, byte[] w, int r) { }
                @Override public void onFftDataCapture(Visualizer v, byte[] fft, int r) {
                    if (listener == null) return;
                    float[] out = new float[48]; int bins = fft.length / 2;
                    for (int k = 0; k < 48; k++) {
                        int b = 1 + (int) Math.floor(Math.pow((k + 1) / 48.0, 2.0) * (bins - 2));
                        float re = fft[2 * b], im = fft[2 * b + 1];
                        out[k] = (float) Math.min(1.0, Math.log10(1 + Math.hypot(re, im)) / 2.1);
                    }
                    listener.onViz(out);
                }
            }, Math.min(Visualizer.getMaxCaptureRate(), 20000), false, true);
            viz.setEnabled(true);
        } catch (Exception e) { viz = null; }
    }

    private int ticks;
    private void tick() {
        h.removeCallbacksAndMessages(null);
        h.postDelayed(new Runnable() { @Override public void run() { if (mp != null && mp.isPlaying()) { report(false); if (++ticks % 2 == 0 && getSystemService(android.os.PowerManager.class).isInteractive()) foreground(true); h.postDelayed(this, 1000); } } }, 1000);
    }

    private void meta(JSONObject s) {
        session.setMetadata(new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, s.optString("title"))
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, s.optString("artist"))
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, s.optLong("dur")).build());
    }

    void report() { report(true); }

    private void report(boolean card) {
        boolean playing = mp != null && mp.isPlaying();
        if (playing) { if (aside) card = true; aside = false; SpotifyCard.hide(); }
        long pos = 0;
        try { pos = mp == null ? 0 : mp.getCurrentPosition(); } catch (Exception ignored) { }
        session.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE | PlaybackStateCompat.ACTION_PLAY_PAUSE
                        | PlaybackStateCompat.ACTION_SKIP_TO_NEXT | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS | PlaybackStateCompat.ACTION_SEEK_TO | PlaybackStateCompat.ACTION_STOP)
                .setState(playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED, pos, 1f).build());
        JSONObject s = current();
        bye.state(playing || s == null || aside);
        if (card) foreground(s != null && !aside);
        if (listener != null) {
            try {
                listener.onLocal(new JSONObject().put("id", s == null ? "" : s.optString("id")).put("pos", pos)
                        .put("paused", !playing).put("repeat", repeat).put("shuffle", shuffle).put("index", index).toString());
            } catch (Exception ignored) { }
        }
    }

    private void foreground(boolean on) {
        if (!on) { stopForeground(STOP_FOREGROUND_REMOVE); return; }
        JSONObject s = current();
        boolean playing = mp != null && mp.isPlaying();
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_note).setContentIntent(open).setOnlyAlertOnce(true).setOngoing(playing)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentTitle(s == null ? "Skully" : s.optString("title")).setContentText(s == null ? "" : s.optString("artist"))
                .addAction(android.R.drawable.ic_media_previous, "Previous", act("prev", 1))
                .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, playing ? "Pause" : "Play", act(playing ? "pause" : "resume", 2))
                .addAction(android.R.drawable.ic_media_next, "Next", act("next", 3))
                .setStyle(new androidx.media.app.NotificationCompat.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        Notification n = b.build();
        // Skully's own card. (Without notification permission Android only shows its plain player, so that one stays as the fallback.)
        if (s != null && Card.allowed(this)) {
            Card k = new Card();
            k.title = s.optString("title"); k.artist = s.optString("artist") + (s.optString("album").isEmpty() ? "" : " · " + s.optString("album"));
            k.playing = playing; k.shuffle = shuffle; k.dur = s.optLong("dur");
            try { k.pos = mp == null ? 0 : mp.getCurrentPosition(); } catch (Exception ignored) { }
            n = k.build(this, LocalPlayer.class);
        }
        if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); else startForeground(7, n);
    }

    private PendingIntent act(String a, int rc) {
        return PendingIntent.getService(this, rc, new Intent(this, LocalPlayer.class).setAction(a), PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onDestroy() {
        bye.close();
        if (index >= 0 && listener != null) { keptQueue = queue; keptIndex = index; try { keptPos = mp == null ? 0 : mp.getCurrentPosition(); } catch (Exception e) { keptPos = 0; } }
        release(); session.release(); h.removeCallbacksAndMessages(null); self = null; super.onDestroy(); }
}

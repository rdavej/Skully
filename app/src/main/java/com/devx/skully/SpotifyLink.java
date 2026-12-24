package com.devx.skully;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Base64;

import com.spotify.android.appremote.api.ConnectionParams;
import com.spotify.android.appremote.api.Connector;
import com.spotify.android.appremote.api.SpotifyAppRemote;
import com.spotify.protocol.client.Subscription;
import com.spotify.protocol.types.Image;
import com.spotify.protocol.types.ImageUri;
import com.spotify.protocol.types.PlayerState;
import com.spotify.protocol.types.Repeat;
import com.spotify.protocol.types.Track;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;

/** The Spotify app plays the sound; Skully is the remote (Spotify's App Remote library). */
final class SpotifyLink {
    interface Out { void send(String type, String json); }

    private static SpotifyLink one;
    /** one link for the whole app: the screen and the pull-down card share it, and it outlives the screen */
    static synchronized SpotifyLink get(Context c) { if (one == null) one = new SpotifyLink(c); return one; }

    private final Context ctx;
    private Out screen;
    private final Out out = (type, json) -> { if (screen != null) screen.send(type, json); };
    // what the card shows
    final Card card = new Card();
    boolean playing;
    private long at;
    private String coverOf = "";
    private SpotifyAppRemote remote;
    private Subscription<PlayerState> sub;
    private String lastImage = "";
    private boolean connecting;

    private SpotifyLink(Context c) { ctx = c.getApplicationContext(); card.spotify = true; }

    void attach(Out o) { screen = o; lastImage = ""; }
    boolean onScreen() { return screen != null; }
    void detach(Out o) { if (screen == o) screen = null; }

    /** the card with the song's position as of now */
    Card cardNow() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (playing) card.pos = Math.min(card.dur, card.pos + now - at);
        at = now;
        return card;
    }

    boolean connected() { return remote != null && remote.isConnected(); }

    void connect() {
        if (connected() || connecting) { if (connected()) {
            out.send("remote", "{\"ok\":true}");
            remote.getPlayerApi().getPlayerState().setResultCallback(this::state);   // a freshly opened screen gets the song that's already on
        } return; }
        if (!Auth.configured()) { fail("Spotify isn't set up in this build yet."); return; }
        if (!SpotifyAppRemote.isSpotifyInstalled(ctx)) { fail("Install the Spotify app first, and log in to it."); return; }
        connecting = true;
        ConnectionParams p = new ConnectionParams.Builder(BuildConfig.SPOTIFY_CLIENT_ID)
                .setRedirectUri(Auth.REDIRECT).showAuthView(true).build();
        SpotifyAppRemote.connect(ctx, p, new Connector.ConnectionListener() {
            @Override public void onConnected(SpotifyAppRemote r) {
                connecting = false; remote = r;
                out.send("remote", "{\"ok\":true}");
                sub = r.getPlayerApi().subscribeToPlayerState();
                sub.setEventCallback(SpotifyLink.this::state);
            }
            @Override public void onFailure(Throwable t) {
                connecting = false; remote = null; playing = false;
                SpotifyCard.hide();
                fail(nice(t));
            }
        });
    }

    void disconnect() {
        try { if (sub != null) sub.cancel(); } catch (Exception ignored) { }
        if (remote != null) SpotifyAppRemote.disconnect(remote);
        remote = null; sub = null; playing = false;
        SpotifyCard.hide();
    }

    private void fail(String msg) {
        try { out.send("remote", new JSONObject().put("ok", false).put("error", msg).toString()); } catch (Exception ignored) { }
    }

    private static String nice(Throwable t) {
        String n = t.getClass().getSimpleName(), m = String.valueOf(t.getMessage());
        if (n.contains("NotLoggedIn")) return "Open the Spotify app and log in first.";
        if (n.contains("UserNotAuthorized")) return "Spotify didn't allow Skully yet. Check the app is set up in your Spotify dashboard.";
        if (n.contains("CouldNotFindSpotifyApp")) return "Install the Spotify app first.";
        if (n.contains("UnsupportedFeatureVersion") || n.contains("OfflineMode")) return "Update the Spotify app, and make sure it's online.";
        return "Couldn't reach Spotify: " + (m.length() > 120 ? m.substring(0, 120) : m);
    }

    private void state(PlayerState s) {
        try {
            forCard(s);
            JSONObject j = new JSONObject();
            Track t = s.track;
            if (t != null) {
                j.put("uri", t.uri).put("name", t.name).put("dur", t.duration)
                        .put("artist", t.artist != null ? t.artist.name : "").put("album", t.album != null ? t.album.name : "");
                if (t.imageUri != null && !t.imageUri.raw.equals(lastImage)) image(t.imageUri, t.uri);
            }
            j.put("pos", s.playbackPosition).put("paused", s.isPaused);
            if (s.playbackOptions != null) j.put("shuffle", s.playbackOptions.isShuffling).put("repeat", s.playbackOptions.repeatMode != Repeat.OFF);
            out.send("spot", j.toString());
        } catch (Exception ignored) { }
    }

    private void forCard(PlayerState s) {
        Track t = s.track;
        if (t == null) return;
        String img = t.imageUri == null || t.imageUri.raw == null ? "" : t.imageUri.raw;
        if (!img.equals(coverOf)) card.cover = null;
        card.title = t.name == null ? "" : t.name;
        card.artist = t.artist == null || t.artist.name == null ? "" : t.artist.name;
        card.dur = t.duration; card.pos = s.playbackPosition; at = android.os.SystemClock.elapsedRealtime();
        card.playing = playing = !s.isPaused;
        if (s.playbackOptions != null) card.shuffle = s.playbackOptions.isShuffling;
        SpotifyCard.update(ctx);
    }

    private void image(ImageUri u, String trackUri) {
        if (!connected()) return;
        lastImage = u.raw;
        remote.getImagesApi().getImage(u, Image.Dimension.MEDIUM).setResultCallback((Bitmap b) -> {
            if (u.raw.equals(lastImage)) { coverOf = u.raw; card.cover = Bitmap.createScaledBitmap(b, 240, 240, true); SpotifyCard.update(ctx); }
            try {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.JPEG, 85, o);
                out.send("art", new JSONObject().put("uri", trackUri)
                        .put("src", "data:image/jpeg;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)).toString());
            } catch (Exception ignored) { }
        });
    }

    // ---- the remote control ----
    void play(String uri) { if (connected()) remote.getPlayerApi().play(uri); }
    void playAt(String contextUri, int index) { if (connected()) remote.getPlayerApi().skipToIndex(contextUri, index); }
    void pause() { if (connected()) remote.getPlayerApi().pause(); }
    void resume() { if (connected()) remote.getPlayerApi().resume(); }
    void next() { if (connected()) remote.getPlayerApi().skipNext(); }
    void prev() { if (connected()) remote.getPlayerApi().skipPrevious(); }
    void seek(long ms) { if (connected()) remote.getPlayerApi().seekTo(ms); }
    void shuffle(boolean on) { if (connected()) remote.getPlayerApi().setShuffle(on); }
    void repeat(boolean on) { if (connected()) remote.getPlayerApi().setRepeat(on ? Repeat.ONE : Repeat.OFF); }

    void like(String uri, boolean on) {
        if (!connected()) return;
        if (on) remote.getUserApi().addToLibrary(uri); else remote.getUserApi().removeFromLibrary(uri);
        liked(uri);
    }

    void liked(String uri) {
        if (!connected()) return;
        remote.getUserApi().getLibraryState(uri).setResultCallback(ls -> {
            try { out.send("liked", new JSONObject().put("uri", ls.uri).put("on", ls.isAdded).toString()); } catch (Exception ignored) { }
        });
    }
}

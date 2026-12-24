package com.devx.skully;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Skully's one screen: the app's look is a page (app/src/main/assets/www) talking to Spotify and the song player here. */
public class MainActivity extends Activity {
    private WebView web;
    private SpotifyLink spot;
    private final SpotifyLink.Out toPage = this::send;
    private final Handler main = new Handler(Looper.getMainLooper());
    static final ExecutorService BG = Executors.newCachedThreadPool();
    private static final int PICK = 41, MIC = 42, PICK_ART = 43, NOTIF = 44, TALK = 45;
    private String artFor = "";
    private boolean pageReady;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.parseColor("#04040F"));
        getWindow().setNavigationBarColor(Color.parseColor("#04040F"));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#04040F"));
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return loader.shouldInterceptRequest(r.getUrl()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("appassets.androidplatform.net".equals(u.getHost())) return false;
                startActivity(new Intent(Intent.ACTION_VIEW, u));   // Spotify links, GitHub, etc. open outside
                return true;
            }
            @Override public void onPageFinished(WebView v, String url) { pageReady = true; if (LocalPlayer.self != null) LocalPlayer.self.report(); }
        });
        web.addJavascriptInterface(new Bridge(), "Native");
        spot = SpotifyLink.get(this);
        spot.attach(toPage);
        LocalPlayer.listener = new LocalPlayer.Listener() {
            @Override public void onLocal(String json) { send("local", json); }
            @Override public void onError(String text) { send("toast", obj("text", text)); }
            @Override public void onViz(float[] l) {
                StringBuilder sb = new StringBuilder("[");
                for (int i = 0; i < l.length; i++) { if (i > 0) sb.append(','); sb.append(Math.round(l[i] * 100) / 100f); }
                send("viz", sb.append(']').toString());
            }
        };
        web.loadUrl("https://appassets.androidplatform.net/assets/www/index.html");
        handle(getIntent());
        checkUpdate(false);
        // the card in the pull-down needs this; Android asks once
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIF);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handle(i); }

    @Override protected void onResume() { super.onResume(); if (Auth.loggedIn(this)) spot.connect(); }

    @Override protected void onDestroy() { spot.detach(toPage); LocalPlayer.listener = null; web = null; super.onDestroy(); }   // the Spotify link stays: the card still needs it

    @Override public void onBackPressed() { send("back", "{}"); }

    /** the Spotify login comes back here */
    private void handle(Intent i) {
        Uri u = i == null ? null : i.getData();
        if (u == null || !"skully".equals(u.getScheme())) return;
        if ("atlas".equals(u.getHost())) {   // Atlas's connect page hands over its one-time code
            final String code = u.getQueryParameter("code");
            i.setData(null);
            if (code == null || code.isEmpty()) return;
            BG.execute(() -> {
                try { Atlas.join(this, code); send("atlasLink", obj("ok", true)); }
                catch (Exception e) { send("atlasLink", obj("ok", false, "error", e.getMessage())); }
            });
            return;
        }
        BG.execute(() -> {
            try { Auth.finish(this, u); send("login", "{\"ok\":true}"); main.post(spot::connect); }
            catch (Exception e) { send("login", obj("ok", false, "error", e.getMessage())); }
        });
    }

    private static String obj(Object... kv) {
        try { JSONObject j = new JSONObject(); for (int i = 0; i < kv.length; i += 2) j.put(String.valueOf(kv[i]), kv[i + 1]); return j.toString(); }
        catch (Exception e) { return "{}"; }
    }

    /** native → page: window.skEvent(type, data) */
    void send(String type, String json) {
        main.post(() -> {
            if (web == null) return;
            if (!pageReady && !"viz".equals(type)) { main.postDelayed(() -> send(type, json), 300); return; }
            web.evaluateJavascript("window.skEvent&&window.skEvent(" + JSONObject.quote(type) + "," + json + ")", null);
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == TALK) {
            java.util.List<String> said = res == RESULT_OK && data != null ? data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS) : null;
            send("said", obj("text", said == null || said.isEmpty() ? "" : said.get(0)));
            return;
        }
        if (req == PICK_ART) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            final Uri u = data.getData(); final String album = artFor;
            BG.execute(() -> {
                try { Uploads.setArt(this, album, u); send("toast", obj("text", "Album art saved")); }
                catch (Exception e) { send("toast", obj("text", e.getMessage())); }
                send("uploads", uploadsJson());
            });
            return;
        }
        if (req != PICK) return;
        if (res != RESULT_OK || data == null) { send("uploading", "{\"done\":true,\"added\":0}"); return; }
        final java.util.List<Uri> us = new java.util.ArrayList<>();
        ClipData cd = data.getClipData();
        if (cd != null) for (int i = 0; i < cd.getItemCount(); i++) us.add(cd.getItemAt(i).getUri());
        else if (data.getData() != null) us.add(data.getData());
        BG.execute(() -> {
            int added = 0;
            for (int i = 0; i < us.size(); i++) {
                send("uploading", obj("n", i + 1, "of", us.size()));
                try { Uploads.add(this, us.get(i)); added++; }
                catch (Exception e) { send("toast", obj("text", e.getMessage())); }
            }
            send("uploading", obj("done", true, "added", added));
            send("uploads", uploadsJson());
        });
    }

    private String uploadsJson() {
        return obj("list", Uploads.list(this), "used", Uploads.used(this), "arts", Uploads.arts(this));
    }

    private long versionCode() {
        try { return Build.VERSION.SDK_INT >= 28 ? getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode() : getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; }
        catch (Exception e) { return 0; }
    }

    /** newer build on the Skully GitHub page? offer it (downloads in the browser; Android asks before installing) */
    private void checkUpdate(boolean asked) {
        long last = Auth.prefs(this).getLong("updateCheckAt", 0L);
        if (!asked && System.currentTimeMillis() - last < 6 * 3600_000L) return;
        Auth.prefs(this).edit().putLong("updateCheckAt", System.currentTimeMillis()).apply();
        BG.execute(() -> {
            JSONObject rel = null;
            try {
                HttpURLConnection h = (HttpURLConnection) new URL("https://api.github.com/repos/" + BuildConfig.REPO + "/releases/latest").openConnection();
                h.setRequestProperty("Accept", "application/vnd.github+json"); h.setConnectTimeout(10000); h.setReadTimeout(15000);
                if (h.getResponseCode() == 200) try (InputStream in = h.getInputStream(); Scanner sc = new Scanner(in, "UTF-8").useDelimiter("\\A")) { rel = new JSONObject(sc.hasNext() ? sc.next() : "{}"); }
            } catch (Exception ignored) { }
            final JSONObject r = rel;
            main.post(() -> {
                if (isFinishing()) return;
                long code = 0; String url = "";
                if (r != null) {
                    String tag = r.optString("tag_name");   // v1.0.<code>
                    try { code = Long.parseLong(tag.substring(tag.lastIndexOf('.') + 1)); } catch (Exception ignored) { }
                    JSONArray as = r.optJSONArray("assets");
                    if (as != null) for (int i = 0; i < as.length(); i++) if (as.optJSONObject(i).optString("name").endsWith(".apk")) url = as.optJSONObject(i).optString("browser_download_url");
                }
                if (r == null) { if (asked) send("toast", obj("text", "Couldn't check right now.")); return; }
                if (code > versionCode() && !url.isEmpty()) {
                    final String dl = url;
                    new AlertDialog.Builder(this).setTitle("New Skully").setMessage("Version " + r.optString("tag_name").replace("v", "") + " is ready. Download and install it?")
                            .setPositiveButton("Download", (d, w) -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(dl))))
                            .setNegativeButton("Later", null).show();
                } else if (asked) send("toast", obj("text", "You have the newest Skully."));
            });
        });
    }

    @Override public void onRequestPermissionsResult(int req, String[] p, int[] g) {
        super.onRequestPermissionsResult(req, p, g);
        if (req == NOTIF && (g.length == 0 || g[0] != PackageManager.PERMISSION_GRANTED)) send("toast", obj("text", "Skully's top bar card needs notifications on. You can turn them on in your phone's settings."));
        if (req == MIC) send("mic", obj("ok", g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED));
    }

    /** page → native */
    class Bridge {
        @JavascriptInterface public String info() {
            return obj("configured", Auth.configured(), "loggedIn", Auth.loggedIn(MainActivity.this), "version", BuildConfig.VERSION_NAME,
                    "spotifyApp", com.spotify.android.appremote.api.SpotifyAppRemote.isSpotifyInstalled(MainActivity.this),
                    "mic", checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED);
        }
        @JavascriptInterface public void login() { main.post(() -> { try { Auth.start(MainActivity.this); } catch (Exception e) { send("login", obj("ok", false, "error", e.getMessage())); } }); }
        @JavascriptInterface public void logout() { Auth.logout(MainActivity.this); main.post(spot::disconnect); }
        /** the page asks for a token; it arrives as the "token" event (refreshed off the main thread if needed) */
        @JavascriptInterface public void token(String reqId) { BG.execute(() -> send("token", obj("id", reqId, "token", Auth.token(MainActivity.this)))); }
        @JavascriptInterface public void connect() { main.post(spot::connect); }
        @JavascriptInterface public void play(String uri) { main.post(() -> { LocalPlayer.pauseIfOn(); spot.play(uri); }); }
        @JavascriptInterface public void playAt(String ctx, int i) { main.post(() -> { LocalPlayer.pauseIfOn(); spot.playAt(ctx, i); }); }
        /** the vibe picks Skully's face on the card */
        @JavascriptInterface public void face(String f) { Card.setFace(MainActivity.this, f); }
        @JavascriptInterface public void pause() { main.post(spot::pause); }
        @JavascriptInterface public void resume() { main.post(spot::resume); }
        @JavascriptInterface public void next() { main.post(spot::next); }
        @JavascriptInterface public void prev() { main.post(spot::prev); }
        @JavascriptInterface public void seek(double ms) { main.post(() -> spot.seek((long) ms)); }
        @JavascriptInterface public void shuffle(boolean on) { main.post(() -> spot.shuffle(on)); }
        @JavascriptInterface public void repeat(boolean on) { main.post(() -> spot.repeat(on)); }
        @JavascriptInterface public void like(String uri, boolean on) { main.post(() -> spot.like(uri, on)); }
        @JavascriptInterface public void liked(String uri) { main.post(() -> spot.liked(uri)); }
        @JavascriptInterface public void openSpotify(String uri) {
            main.post(() -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage("com.spotify.music")); }
                catch (Exception e) { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com"))); }
            });
        }
        // ---- mini Atlas ----
        @JavascriptInterface public boolean atlasLinked() { return Atlas.linked(MainActivity.this); }
        @JavascriptInterface public void atlasConnect() { main.post(() -> { try { startActivity(Atlas.connect()); } catch (Exception e) { send("toast", obj("text", "Couldn't open your browser.")); } }); }
        @JavascriptInterface public void atlasUnlink() { Atlas.unlink(MainActivity.this); }
        @JavascriptInterface public void atlasUnlock(String pin) {
            BG.execute(() -> {
                try { Atlas.unlock(MainActivity.this, pin); send("atlasLink", obj("ok", true)); }
                catch (Exception e) { send("atlasLink", obj("ok", false, "pin", Atlas.linked(MainActivity.this), "error", e.getMessage())); }
            });
        }
        @JavascriptInterface public void atlas(String id, String what, String body) {
            BG.execute(() -> {
                try { send("atlas", obj("id", id, "data", Atlas.ask(MainActivity.this, what, body))); }
                catch (Atlas.Fail e) { send("atlas", obj("id", id, "status", e.status, "error", e.getMessage())); }
                catch (Exception e) { send("atlas", obj("id", id, "status", -1, "error", "Something went wrong. Try again.")); }
            });
        }
        /** the phone's own speech box; the words go into Atlas's chat */
        @JavascriptInterface public void talk() {
            main.post(() -> {
                try { startActivityForResult(new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Tell Atlas how you're feeling"), TALK); }
                catch (Exception e) { send("toast", obj("text", "This phone has no speech box. Type it instead.")); }
            });
        }
        // ---- his own songs ----
        @JavascriptInterface public String uploads() { return uploadsJson(); }
        @JavascriptInterface public void pick() {
            main.post(() -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("audio/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PICK));
        }
        @JavascriptInterface public void removeUpload(String id) { LocalPlayer.command(MainActivity.this, "stop", ""); Uploads.remove(MainActivity.this, id); send("uploads", uploadsJson()); }
        @JavascriptInterface public void renameUpload(String id, String t, String a) { Uploads.rename(MainActivity.this, id, t, a); send("uploads", uploadsJson()); }
        @JavascriptInterface public void setAlbum(String id, String album) { Uploads.setAlbum(MainActivity.this, id, album); send("uploads", uploadsJson()); }
        @JavascriptInterface public void renameAlbum(String from, String to) { Uploads.renameAlbum(MainActivity.this, from, to); send("uploads", uploadsJson()); }
        @JavascriptInterface public void clearArt(String album) { Uploads.clearArt(MainActivity.this, album); send("uploads", uploadsJson()); }
        @JavascriptInterface public void pickArt(String album) {
            main.post(() -> { artFor = album; startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK_ART); });
        }
        @JavascriptInterface public void localPlay(String idsJson, int index) {
            main.post(() -> { spot.pause(); LocalPlayer.command(MainActivity.this, "play", obj("ids", toArr(idsJson), "index", index)); });
        }
        @JavascriptInterface public void local(String action, String arg) { main.post(() -> LocalPlayer.command(MainActivity.this, action, arg)); }
        @JavascriptInterface public void askMic() { main.post(() -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC)); }
        @JavascriptInterface public void checkUpdate() { main.post(() -> MainActivity.this.checkUpdate(true)); }
        @JavascriptInterface public void exit() { main.post(() -> moveTaskToBack(true)); }
        @JavascriptInterface public void haptic() { main.post(() -> web.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)); }
    }

    private static JSONArray toArr(String s) { try { return new JSONArray(s); } catch (Exception e) { return new JSONArray(); } }
}

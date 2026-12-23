package com.devx.skully;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.SecureRandom;

/** Spotify login on the phone (PKCE: no secret in the app). Keeps the access and refresh tokens in private prefs. */
final class Auth {
    static final String REDIRECT = "skully://callback";
    static final String SCOPES = "playlist-read-private playlist-read-collaborative playlist-modify-private playlist-modify-public "
            + "user-library-read user-library-modify user-read-private user-read-playback-state user-modify-playback-state "
            + "user-read-currently-playing user-read-recently-played app-remote-control";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("skully", Context.MODE_PRIVATE); }
    static boolean configured() { return !BuildConfig.SPOTIFY_CLIENT_ID.isEmpty(); }
    static boolean loggedIn(Context c) { return !prefs(c).getString("refresh", "").isEmpty(); }

    private static String b64(byte[] b) { return Base64.encodeToString(b, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING); }

    /** opens Spotify's login page; it comes back to MainActivity on skully://callback */
    static void start(Context c) throws Exception {
        byte[] r = new byte[48]; new SecureRandom().nextBytes(r);
        String verifier = b64(r);
        String challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("US-ASCII")));
        byte[] s = new byte[12]; new SecureRandom().nextBytes(s);
        String state = b64(s);
        prefs(c).edit().putString("verifier", verifier).putString("state", state).apply();
        Uri u = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
                .appendQueryParameter("client_id", BuildConfig.SPOTIFY_CLIENT_ID)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("redirect_uri", REDIRECT)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("state", state)
                .appendQueryParameter("scope", SCOPES).build();
        c.startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** the redirect: swap the code for tokens (runs off the main thread) */
    static void finish(Context c, Uri back) throws Exception {
        String err = back.getQueryParameter("error");
        if (err != null) throw new Exception(err.equals("access_denied") ? "Login was cancelled." : "Spotify said: " + err);
        SharedPreferences p = prefs(c);
        if (!p.getString("state", "").equals(back.getQueryParameter("state"))) throw new Exception("That login link didn't match. Try again.");
        String body = "grant_type=authorization_code&code=" + enc(back.getQueryParameter("code")) + "&redirect_uri=" + enc(REDIRECT)
                + "&client_id=" + enc(BuildConfig.SPOTIFY_CLIENT_ID) + "&code_verifier=" + enc(p.getString("verifier", ""));
        save(c, post(body));
        p.edit().remove("verifier").remove("state").apply();
    }

    /** a working access token, refreshed when it's about to run out ("" if logged out or refused) */
    static synchronized String token(Context c) {
        SharedPreferences p = prefs(c);
        String refresh = p.getString("refresh", "");
        if (refresh.isEmpty()) return "";
        if (System.currentTimeMillis() < p.getLong("expires", 0) - 60_000) return p.getString("access", "");
        try {
            save(c, post("grant_type=refresh_token&refresh_token=" + enc(refresh) + "&client_id=" + enc(BuildConfig.SPOTIFY_CLIENT_ID)));
            return p.getString("access", "");
        } catch (Exception e) {
            // Spotify refresh tokens can expire: then he logs in again
            if (String.valueOf(e.getMessage()).contains("invalid_grant")) logout(c);
            return "";
        }
    }

    static void logout(Context c) { prefs(c).edit().remove("access").remove("refresh").remove("expires").apply(); }

    private static void save(Context c, JSONObject j) {
        SharedPreferences.Editor e = prefs(c).edit().putString("access", j.optString("access_token"))
                .putLong("expires", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000L);
        String r = j.optString("refresh_token", "");
        if (!r.isEmpty()) e.putString("refresh", r);
        e.apply();
    }

    private static String enc(String s) throws Exception { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); }

    private static JSONObject post(String body) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL("https://accounts.spotify.com/api/token").openConnection();
        h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(15000); h.setReadTimeout(20000);
        h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream o = h.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
        int code = h.getResponseCode();
        InputStream in = code < 400 ? h.getInputStream() : h.getErrorStream();
        ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
        if (in != null) while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        String s = b.toString("UTF-8");
        if (code >= 400) throw new Exception(s.isEmpty() ? "Spotify login failed (" + code + ")" : s);
        return new JSONObject(s);
    }
}

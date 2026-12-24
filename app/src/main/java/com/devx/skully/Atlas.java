package com.devx.skully;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;

/**
 * Mini Atlas: Skully's line to her own server. The sign-in lives here, never in the page, and only opens Skully's part of her.
 * Only his own songs' names are sent. Spotify's rules don't allow its content in an AI, so nothing from Spotify goes through here.
 */
final class Atlas {
    static final String HOME = "https://atlas2.poweredbydevx.com";
    static final class Fail extends Exception { final int status; Fail(int s, String m) { super(m); status = s; } }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("atlas", Context.MODE_PRIVATE); }
    static boolean linked(Context c) { return !prefs(c).getString("secret", "").isEmpty(); }
    static void unlink(Context c) { prefs(c).edit().clear().apply(); }

    /** he taps Connect: his browser, where he's already signed in to Atlas, hands Skully a one-time code (skully://atlas) */
    static Intent connect() { return new Intent(Intent.ACTION_VIEW, Uri.parse(HOME + "/skully-connect")); }

    static void join(Context c, String code) throws Exception {
        JSONObject j = send("POST", "/api/atlas2/skully/join", new JSONObject().put("code", code), "");
        JSONObject d = j.getJSONObject("device");
        prefs(c).edit().putString("id", d.getString("id")).putString("secret", d.getString("secret")).putString("token", j.getString("token")).apply();
    }

    /** after 30 days she asks for his PIN again. It's only passed on, never kept. */
    static void unlock(Context c, String pin) throws Exception {
        SharedPreferences p = prefs(c);
        try {
            JSONObject j = send("POST", "/api/atlas/unlock", new JSONObject().put("deviceId", p.getString("id", "")).put("deviceSecret", p.getString("secret", "")).put("pin", pin), "");
            p.edit().putString("token", j.getString("token")).apply();
        } catch (Fail f) { if (f.getMessage().contains("isn't set up")) unlink(c); throw f; }
    }

    /** what: "" (labels), chat, labels, taste */
    static JSONObject ask(Context c, String what, String body) throws Exception {
        if (!what.matches("chat|labels|taste|")) throw new Fail(400, "Unknown request.");
        return send(what.isEmpty() ? "GET" : "POST", "/api/atlas2/skully" + (what.isEmpty() ? "" : "/" + what), what.isEmpty() ? null : new JSONObject(body), prefs(c).getString("token", ""));
    }

    private static JSONObject send(String method, String path, JSONObject body, String token) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(HOME + path).openConnection();
        try {
            h.setInstanceFollowRedirects(false);
            h.setRequestMethod(method); h.setConnectTimeout(12000); h.setReadTimeout(40000);
            if (!token.isEmpty()) h.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                h.setDoOutput(true); h.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes("UTF-8")); }
            }
            int s = h.getResponseCode(); String t = "";
            try (InputStream in = s < 400 ? h.getInputStream() : h.getErrorStream()) {
                if (in != null) { Scanner sc = new Scanner(in, "UTF-8").useDelimiter("\\A"); t = sc.hasNext() ? sc.next() : ""; }
            }
            JSONObject j; try { j = new JSONObject(t); } catch (Exception e) { j = new JSONObject(); }
            if (s != 200) throw new Fail(s, j.optString("error", "Atlas didn't answer (" + s + ")."));
            return j;
        } catch (java.io.IOException e) { throw new Fail(0, "I can't reach Atlas right now. Check your internet."); }
        finally { h.disconnect(); }
    }
}

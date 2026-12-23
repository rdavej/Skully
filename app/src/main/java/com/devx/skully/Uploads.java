package com.devx.skully;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.UUID;

/** His own songs: copied into the app's private storage, so they always play (offline too). */
final class Uploads {
    static File dir(Context c) { File d = new File(c.getFilesDir(), "music"); d.mkdirs(); return d; }

    static synchronized JSONArray list(Context c) {
        try { return new JSONArray(Auth.prefs(c).getString("uploads", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private static synchronized void save(Context c, JSONArray a) { Auth.prefs(c).edit().putString("uploads", a.toString()).apply(); }

    static JSONObject find(Context c, String id) {
        JSONArray a = list(c);
        for (int i = 0; i < a.length(); i++) if (id.equals(a.optJSONObject(i).optString("id"))) return a.optJSONObject(i);
        return null;
    }

    /** copy one picked file in and read its name, artist, length and cover */
    static JSONObject add(Context c, Uri u) throws Exception {
        String name = "Song";
        try (Cursor q = c.getContentResolver().query(u, null, null, null, null)) {
            if (q != null && q.moveToFirst()) { int i = q.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) name = q.getString(i); }
        }
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.')).toLowerCase() : ".mp3";
        if (ext.length() > 6) ext = ".mp3";
        String id = UUID.randomUUID().toString().substring(0, 12);
        File f = new File(dir(c), id + ext);
        long size = 0;
        try (InputStream in = c.getContentResolver().openInputStream(u); FileOutputStream o = new FileOutputStream(f)) {
            byte[] b = new byte[64 * 1024]; int n;
            while ((n = in.read(b)) > 0) { o.write(b, 0, n); size += n; }
        }
        String base = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
        String title = base, artist = "Your file", art = "", album = "";
        int track = 0;
        long dur = 0;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            String t = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            String a = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (t != null && !t.trim().isEmpty()) title = t.trim();
            else if (base.contains(" - ")) { artist = base.substring(0, base.indexOf(" - ")).trim(); title = base.substring(base.indexOf(" - ") + 3).trim(); }
            if (a != null && !a.trim().isEmpty()) artist = a.trim();
            if (d != null) dur = Long.parseLong(d);
            String al = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM);
            if (al != null) album = al.trim();
            String tn = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER);   // "3" or "3/11"
            if (tn != null) try { track = Integer.parseInt(tn.split("/")[0].trim()); } catch (Exception ignored) { }
            byte[] pic = r.getEmbeddedPicture();
            if (pic != null) {
                Bitmap bm = BitmapFactory.decodeByteArray(pic, 0, pic.length);
                if (bm != null) {
                    Bitmap s = Bitmap.createScaledBitmap(bm, 300, 300 * bm.getHeight() / Math.max(1, bm.getWidth()), true);
                    ByteArrayOutputStream o = new ByteArrayOutputStream(); s.compress(Bitmap.CompressFormat.JPEG, 82, o);
                    art = "data:image/jpeg;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
                }
            }
        } catch (Exception ignored) { } finally { try { r.release(); } catch (Exception ignored) { } }
        if (dur == 0) { f.delete(); throw new Exception(name + " isn't a song this phone can play."); }
        JSONObject j = new JSONObject().put("id", id).put("title", title).put("artist", artist).put("dur", dur)
                .put("file", f.getName()).put("size", size).put("art", art).put("added", System.currentTimeMillis())
                .put("album", album).put("track", track);
        JSONArray a = list(c); JSONArray n = new JSONArray(); n.put(j);
        for (int i = 0; i < a.length(); i++) n.put(a.get(i));
        save(c, n);
        return j;
    }

    static void remove(Context c, String id) {
        JSONArray a = list(c), n = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject j = a.optJSONObject(i);
            if (id.equals(j.optString("id"))) new File(dir(c), j.optString("file")).delete(); else n.put(j);
        }
        save(c, n);
    }

    static void rename(Context c, String id, String title, String artist) {
        try {
            JSONArray a = list(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.optJSONObject(i);
                if (id.equals(j.optString("id"))) { if (!title.isEmpty()) j.put("title", title); if (!artist.isEmpty()) j.put("artist", artist); }
            }
            save(c, a);
        } catch (Exception ignored) { }
    }

    /** put a song into an album (last in its order), or take it out with "" */
    static void setAlbum(Context c, String id, String album) {
        try {
            JSONArray a = list(c); int last = 0;
            for (int i = 0; i < a.length(); i++) { JSONObject j = a.optJSONObject(i); if (album.equals(j.optString("album"))) last = Math.max(last, j.optInt("track")); }
            for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.optJSONObject(i);
                if (id.equals(j.optString("id"))) { j.put("album", album); j.put("track", album.isEmpty() ? 0 : last + 1); }
            }
            save(c, a);
        } catch (Exception ignored) { }
    }

    static void renameAlbum(Context c, String from, String to) {
        try {
            JSONArray a = list(c);
            for (int i = 0; i < a.length(); i++) { JSONObject j = a.optJSONObject(i); if (from.equals(j.optString("album"))) j.put("album", to); }
            save(c, a);
            JSONObject arts = arts(c);
            if (arts.has(from)) { arts.put(to, arts.get(from)); arts.remove(from); Auth.prefs(c).edit().putString("albumArt", arts.toString()).apply(); }
        } catch (Exception ignored) { }
    }

    /** his own album covers: album name -> picture (kept on the phone) */
    static JSONObject arts(Context c) { try { return new JSONObject(Auth.prefs(c).getString("albumArt", "{}")); } catch (Exception e) { return new JSONObject(); } }

    static void setArt(Context c, String album, Uri u) throws Exception {
        Bitmap bm;
        try (InputStream in = c.getContentResolver().openInputStream(u)) { bm = BitmapFactory.decodeStream(in); }
        if (bm == null) throw new Exception("That picture couldn't be opened.");
        int s = Math.min(bm.getWidth(), bm.getHeight());
        Bitmap sq = Bitmap.createBitmap(bm, (bm.getWidth() - s) / 2, (bm.getHeight() - s) / 2, s, s);   // square, from the middle
        Bitmap out = Bitmap.createScaledBitmap(sq, 640, 640, true);
        ByteArrayOutputStream o = new ByteArrayOutputStream(); out.compress(Bitmap.CompressFormat.JPEG, 86, o);
        JSONObject arts = arts(c);
        arts.put(album, "data:image/jpeg;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP));
        Auth.prefs(c).edit().putString("albumArt", arts.toString()).apply();
    }

    static void clearArt(Context c, String album) {
        JSONObject arts = arts(c); arts.remove(album);
        Auth.prefs(c).edit().putString("albumArt", arts.toString()).apply();
    }

    static long used(Context c) { long t = 0; File[] fs = dir(c).listFiles(); if (fs != null) for (File f : fs) t += f.length(); return t; }
}

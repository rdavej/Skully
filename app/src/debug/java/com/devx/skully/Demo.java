package com.devx.skully;
import android.content.*;import android.graphics.*;import android.net.Uri;import java.io.*;
public class Demo extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    try {
      String m = i.getStringExtra("m"); Card.setFace(c, i.getStringExtra("f") == null ? "main" : i.getStringExtra("f"));
      SpotifyLink s = SpotifyLink.get(c);
      if ("own".equals(m)) {
        File f = new File(c.getCacheDir(), "Rajeev - Test Song.wav"); int n = 16000 * 60;
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)))) {
          o.writeBytes("RIFF"); o.writeInt(Integer.reverseBytes(36 + n)); o.writeBytes("WAVEfmt "); o.writeInt(Integer.reverseBytes(16)); o.writeShort(Short.reverseBytes((short) 1)); o.writeShort(Short.reverseBytes((short) 1));
          o.writeInt(Integer.reverseBytes(16000)); o.writeInt(Integer.reverseBytes(16000)); o.writeShort(Short.reverseBytes((short) 1)); o.writeShort(Short.reverseBytes((short) 8)); o.writeBytes("data"); o.writeInt(Integer.reverseBytes(n)); for (int k = 0; k < n; k++) o.write(128);
        }
        // the app's own importer needs a content/file Uri with a name
        String id = Uploads.add(c, Uri.fromFile(f)).getString("id"); Uploads.rename(c, id, "Midnight Reps", "Rajeev");
        s.playing = false;
        LocalPlayer.command(c, "play", new org.json.JSONObject().put("ids", new org.json.JSONArray().put(id)).put("index", 0).toString());
      } else if ("sp".equals(m)) {
        LocalPlayer.pauseIfOn(); Bitmap b = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888); new Canvas(b).drawColor(0xFF7A2020);
        s.card.cover = b; s.card.title = "They Don't Care About Us"; s.card.artist = "Saliva"; s.card.dur = 244000; s.card.pos = 61000; s.card.playing = s.playing = true;
        s.cardNow(); s.card.pos = 61000; SpotifyCard.update(c);
      } else if ("sppause".equals(m)) { s.card.playing = s.playing = false; SpotifyCard.update(c); }
    } catch (Exception e) { android.util.Log.e("DEMO", "x", e); }
  }
}

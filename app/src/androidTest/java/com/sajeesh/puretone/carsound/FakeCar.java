package com.sajeesh.puretone.carsound;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.net.Uri;
import android.os.Bundle;

/** Stands in for Android Auto in the tests. Java, because it runs outside the app where Kotlin isn't loaded. */
public class FakeCar extends ContentProvider {
    private static volatile int type = 0;

    @Override public boolean onCreate() { return true; }
    private static AudioTrack track;

    @Override public Bundle call(String method, String arg, Bundle extras) {
        if (method.equals("set")) { type = Integer.parseInt(arg); return null; }
        if (track != null) { track.release(); track = null; }
        if (!method.equals("play")) return null;
        // A music player living in another app, like Spotify: own process, own user id, own session.
        int n = 48000, hz = Integer.parseInt(arg);
        short[] pcm = new short[n * 2];
        for (int i = 0; i < n; i++) pcm[2 * i] = pcm[2 * i + 1] = (short) (Math.sin(2 * Math.PI * hz * i / n) * 3276);
        track = new AudioTrack(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build(),
            new AudioFormat.Builder().setSampleRate(n).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build(),
            pcm.length * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
        track.write(pcm, 0, pcm.length);
        track.setLoopPoints(0, n, -1);
        track.play();
        Bundle b = new Bundle();
        b.putInt("session", track.getAudioSessionId());
        b.putInt("uid", android.os.Process.myUid());
        return b;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        MatrixCursor c = new MatrixCursor(new String[]{"CarConnectionState"});
        c.addRow(new Object[]{type});
        return c;
    }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}

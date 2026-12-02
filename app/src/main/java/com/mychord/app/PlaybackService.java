package com.mychord.app;

import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.ResolvingDataSource;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PlaybackService extends MediaSessionService {
    private ExoPlayer player;
    private MediaSession session;
    private int errorStreak = 0;
    private final android.os.Handler fader = new android.os.Handler(android.os.Looper.getMainLooper());
    private long fadeInStart = 0;
    private final Runnable fadeTick = new Runnable() {
        @Override
        public void run() {
            if (player != null) {
                float vol = 1f;
                if (AddonManager.installed("crossfade") && Prefs.getB("crossfade", true)) {
                    long fadeMs = Prefs.getI("crossfadeSec", 4) * 1000L;
                    long dur = player.getDuration(), pos = player.getCurrentPosition();
                    if (player.isPlaying() && dur > fadeMs * 2 && player.hasNextMediaItem() && dur - pos < fadeMs) {
                        vol = Math.max(0.05f, (dur - pos) / (float) fadeMs);
                    }
                    long since = System.currentTimeMillis() - fadeInStart;
                    if (since < fadeMs / 2) vol = Math.min(vol, Math.max(0.1f, since / (fadeMs / 2f)));
                }
                if (Math.abs(player.getVolume() - vol) > 0.01f) player.setVolume(vol);
            }
            fader.postDelayed(this, 120);
        }
    };
    private boolean retried = false;

    public static MediaItem buildItem(String mediaId, String title, String artist, String art, String badge) {
        Uri uri;
        String mime = null;
        if (mediaId.startsWith("yt:")) {
            uri = Uri.parse("mychord://yt/" + mediaId.substring(3));
        } else if (mediaId.startsWith("q:")) {
            uri = new Uri.Builder().scheme("mychord").authority("q")
                    .appendQueryParameter("s", mediaId.substring(2)).build();
        } else if (mediaId.startsWith("local:")) {
            uri = Uri.parse(mediaId.substring(6));
        } else if (mediaId.startsWith("url:")) {
            String u = mediaId.substring(4);
            uri = Uri.parse(u);
            if (u.contains(".m3u8")) mime = MimeTypes.APPLICATION_M3U8;
        } else if (mediaId.startsWith("radio:")) {
            String u = mediaId.substring(6);
            uri = Uri.parse(u);
            if (u.contains(".m3u8")) mime = MimeTypes.APPLICATION_M3U8;
        } else {
            uri = Uri.parse(mediaId);
        }
        Bundle ex = new Bundle();
        ex.putString("badge", badge == null ? "" : badge);
        MediaMetadata md = new MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(art == null || art.isEmpty() ? null : Uri.parse(art))
                .setExtras(ex)
                .build();
        MediaItem.Builder b = new MediaItem.Builder().setMediaId(mediaId).setUri(uri).setMediaMetadata(md);
        if (mime != null) b.setMimeType(mime);
        return b.build();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(OkDownloader.UA)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000);
        DataSource.Factory base = new DefaultDataSource.Factory(this, new ChunkedDataSource.Factory(http));
        DataSource.Factory resolving = new ResolvingDataSource.Factory(base, Resolver::resolve);

        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();

        // Hi-Res: upsample ke 96 kHz apabila kualiti lossless dipilih
        boolean losslessMode = Prefs.currentQuality() >= 3;
        HiResProcessor hiResProc = new HiResProcessor();
        hiResProc.setEnabled(losslessMode);
        HiFi.hiResProcessor = hiResProc;

        // Hi-Fi: laluan 32-bit float supaya FLAC 24-bit tidak dipotong ke 16-bit
        boolean floatOutput = HiFi.pureOn() || losslessMode;
        android.content.Context ctx = this;
        androidx.media3.exoplayer.DefaultRenderersFactory rf =
                new androidx.media3.exoplayer.DefaultRenderersFactory(this) {
                    @Override
                    protected androidx.media3.exoplayer.audio.AudioSink buildAudioSink(
                            android.content.Context context,
                            boolean enableFloatOutput,
                            boolean enableAudioTrackPlaybackParams) {
                        return new DefaultAudioSink.Builder(context)
                                .setEnableFloatOutput(floatOutput)
                                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                                .setAudioProcessors(new AudioProcessor[]{hiResProc})
                                .build();
                    }
                };

        player = new ExoPlayer.Builder(this, rf)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(resolving))
                .setAudioAttributes(attrs, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                        // simpan sehingga 2 minit lagu ke depan; mula main selepas 2 s, sambung selepas 4 s
                        .setBufferDurationsMs(30_000, 120_000, 2_000, 4_000)
                        .build())
                .build();

        Effects.attach(this, player.getAudioSessionId());
        player.addAnalyticsListener(HiFi.listener());
        if (HiFi.bitPerfectOn()) HiFi.applyBitPerfect(this);

        player.addListener(new Player.Listener() {
            @Override
            public void onAudioSessionIdChanged(int audioSessionId) {
                Effects.attach(PlaybackService.this, audioSessionId);
            }

            @Override
            public void onMediaItemTransition(@Nullable MediaItem item, int reason) {
                retried = false;
                HiFi.reset();
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) fadeInStart = System.currentTimeMillis();
                if (item != null) Store.addHistory(Track.fromMediaItem(item));
                NowPlayingWidget.refreshAll(PlaybackService.this);
                // Auto-queue: bila hampir habis queue, tambah lagu berkaitan
                autoQueueIfNeeded();
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying) errorStreak = 0;
                NowPlayingWidget.refreshAll(PlaybackService.this);
            }

            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                if (!retried) {
                    // Pautan mungkin tamat tempoh — dapatkan semula
                    retried = true;
                    Resolver.clear();
                    player.prepare();
                    player.play();
                    return;
                }
                errorStreak++;
                if (errorStreak < 4 && player.hasNextMediaItem()) {
                    retried = false;
                    player.seekToNextMediaItem();
                    player.prepare();
                    player.play();
                }
            }
        });

        fader.post(fadeTick);

        Intent open = new Intent(this, PlayerActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        session = new MediaSession.Builder(this, player)
                .setSessionActivity(pi)
                .setCallback(new MediaSession.Callback() {
                    @NonNull
                    @Override
                    public ListenableFuture<List<MediaItem>> onAddMediaItems(
                            @NonNull MediaSession s, @NonNull MediaSession.ControllerInfo c,
                            @NonNull List<MediaItem> items) {
                        List<MediaItem> out = new ArrayList<>();
                        for (MediaItem it : items) {
                            MediaMetadata m = it.mediaMetadata;
                            String badge = m.extras != null ? m.extras.getString("badge", "") : "";
                            out.add(buildItem(it.mediaId,
                                    m.title != null ? m.title.toString() : "",
                                    m.artist != null ? m.artist.toString() : "",
                                    m.artworkUri != null ? m.artworkUri.toString() : "",
                                    badge));
                        }
                        return Futures.immediateFuture(out);
                    }
                })
                .build();
    }

    @Nullable
    @Override
    public MediaSession onGetSession(@NonNull MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    @Override
    public void onTaskRemoved(@Nullable Intent rootIntent) {
        if (player == null || !player.getPlayWhenReady() || player.getMediaItemCount() == 0) {
            stopSelf();
        }
    }

    // ── Auto-queue: cadangkan lagu seterusnya berdasarkan algoritma pengguna ──
    private boolean autoQueuing = false;

    private void autoQueueIfNeeded() {
        if (player == null || autoQueuing) return;
        int count = player.getMediaItemCount();
        int current = player.getCurrentMediaItemIndex();
        // Tambah lagu bila tinggal 1-2 lagu dalam queue
        if (count - current > 2) return;
        MediaItem cur = player.getCurrentMediaItem();
        if (cur == null) return;
        Track t = Track.fromMediaItem(cur);
        if (t.mediaId == null || !t.mediaId.startsWith("yt:")) return;

        autoQueuing = true;
        // Kumpul ID sedia ada di main thread (Media3 Player wajib main thread)
        Set<String> existing = new HashSet<>();
        for (int i = 0; i < count; i++) {
            existing.add(player.getMediaItemAt(i).mediaId);
        }
        List<Track> hist = Store.history();
        for (int i = 0; i < Math.min(hist.size(), 20); i++) {
            existing.add(hist.get(i).mediaId);
        }
        App.IO.execute(() -> {
            try {

                // Cari berdasarkan artis + tajuk semasa
                String query = t.artist + " " + t.title;
                List<Track> results = YtMusic.search(query);
                List<Track> filtered = DiscoverShelves.filterHindi(results);

                // Pilih maks 5 lagu baru yang belum dalam queue
                List<MediaItem> toAdd = new ArrayList<>();
                for (Track r : filtered) {
                    if (!existing.contains(r.mediaId) && toAdd.size() < 5) {
                        toAdd.add(r.toMediaItem());
                        existing.add(r.mediaId);
                    }
                }

                // Jika tak cukup, cari berdasarkan artis sahaja
                if (toAdd.size() < 3) {
                    List<Track> more = YtMusic.search(t.artist);
                    more = DiscoverShelves.filterHindi(more);
                    for (Track r : more) {
                        if (!existing.contains(r.mediaId) && toAdd.size() < 5) {
                            toAdd.add(r.toMediaItem());
                            existing.add(r.mediaId);
                        }
                    }
                }

                if (!toAdd.isEmpty()) {
                    App.MAIN.post(() -> {
                        if (player != null) {
                            for (MediaItem mi : toAdd) player.addMediaItem(mi);
                        }
                        autoQueuing = false;
                    });
                } else {
                    autoQueuing = false;
                }
            } catch (Exception e) {
                autoQueuing = false;
            }
        });
    }

    @Override
    public void onDestroy() {
        fader.removeCallbacksAndMessages(null);
        Effects.release();
        if (session != null) {
            session.release();
            session = null;
        }
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }
}

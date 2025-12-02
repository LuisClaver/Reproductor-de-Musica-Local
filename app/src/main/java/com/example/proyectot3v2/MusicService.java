package com.example.proyectot3v2;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.media.app.NotificationCompat.MediaStyle;

import java.io.IOException;
import java.util.List;

public class MusicService extends Service implements MediaPlayer.OnPreparedListener, AudioManager.OnAudioFocusChangeListener, MediaPlayer.OnCompletionListener {

    private MediaPlayer mediaPlayer;
    private List<Song> songList;
    private int currentSongPosition;

    private static final int NOTIFICATION_ID = 1;
    private static final String CHANNEL_ID = "MusicServiceChannel";

    // Notification Actions
    public static final String ACTION_PLAY_PAUSE = "com.example.proyectot3v2.ACTION_PLAY_PAUSE";
    public static final String ACTION_NEXT = "com.example.proyectot3v2.ACTION_NEXT";
    public static final String ACTION_PREVIOUS = "com.example.proyectot3v2.ACTION_PREVIOUS";

    private final IBinder binder = new LocalBinder();

    private AudioManager audioManager;
    private NotificationManager notificationManager;

    private Handler notificationHandler = new Handler();
    private Runnable updateNotificationProgressRunnable = new Runnable() {
        @Override
        public void run() {
            if (mediaPlayer!= null && mediaPlayer.isPlaying()) {
                updateNotification();
            }
            notificationHandler.postDelayed(this, 1000);
        }
    };

    public interface MusicServiceListener {
        void onPlaybackStarted();
    }

    private MusicServiceListener musicServiceListener;

    public void setMusicServiceListener(MusicServiceListener listener) {
        this.musicServiceListener = listener;
    }

    public class LocalBinder extends Binder {
        public MusicService getService() {
            // Devuelve esta instancia de MusicService para que los clientes puedan llamar a sus métodos públicos.
            return MusicService.this;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mediaPlayer = new MediaPlayer();
        mediaPlayer.setOnPreparedListener(this);
        mediaPlayer.setOnCompletionListener(this);
        // Configurar otros listeners como OnCompletionListener aquí

        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            String action = intent.getAction();
            switch (action) {
                case ACTION_PLAY_PAUSE:
                    if (mediaPlayer.isPlaying()) {
                        pauseSong();
                    } else {
                        resumeSong();
                    }
                    break;
                case ACTION_NEXT:
                    playNext();
                    break;
                case ACTION_PREVIOUS:
                    playPrevious();
                    break;
            }
            updateNotification();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        abandonAudioFocus(); // Abandona el foco de audio
        notificationHandler.removeCallbacks(updateNotificationProgressRunnable); // Stop notification updates
        if (mediaPlayer!= null) {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.stop();
            }
            mediaPlayer.release(); // Libera recursos
            mediaPlayer = null;
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    public void setSongList(List<Song> songs) {
        this.songList = songs;
    }

    public void playSong(int position) {
        if (songList == null || songList.isEmpty()) return;
        
        if (!requestAudioFocus()) {
            // No se pudo obtener el foco, no inicia la reproducción.
            return;
        }

        currentSongPosition = position;
        Song songToPlay = songList.get(currentSongPosition);

        try {
            mediaPlayer.reset();
            mediaPlayer.setDataSource(songToPlay.getPath());
            mediaPlayer.prepareAsync(); // Preparación asíncrona
            loadExtendedMetadata(songToPlay); // Carga metadatos adicionales
        } catch (IOException e) {
            e.printStackTrace();
        }
        // Notifica a la UI que los datos han cambiado (se implementará más adelante)
    }

    @Override
    public void onPrepared(MediaPlayer mp) {
        // El MediaPlayer está listo. Inicia la reproducción.
        mp.start();
        startForegroundService(); // Promueve a servicio en primer plano
        if (musicServiceListener!= null) {
            musicServiceListener.onPlaybackStarted();
        }
        notificationHandler.post(updateNotificationProgressRunnable);
        updateNotification();
    }

    public void onCompletion(MediaPlayer mp) {
        // La canción ha terminado. Reproducir la siguiente.
        playNext();
    }

    public void pauseSong() {
        if (mediaPlayer!= null && mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            notificationHandler.removeCallbacks(updateNotificationProgressRunnable);
            updateNotification();
        }
    }

    public void resumeSong() {
        if (mediaPlayer!= null &&!mediaPlayer.isPlaying()) {
            mediaPlayer.start();
            notificationHandler.post(updateNotificationProgressRunnable);
            updateNotification();
        }
    }

    public void seekToPosition(int position) {
        if (mediaPlayer!= null) {
            mediaPlayer.seekTo(position);
            updateNotification();
        }
    }

    public void playNext() { 
        if (songList!= null &&!songList.isEmpty()) {
            currentSongPosition = (currentSongPosition + 1) % songList.size();
            playSong(currentSongPosition);
            updateNotification();
        }
    }

    public void playPrevious() { 
        if (songList!= null &&!songList.isEmpty()) {
            currentSongPosition = (currentSongPosition - 1 + songList.size()) % songList.size();
            playSong(currentSongPosition);
            updateNotification();
        }
    }

    // Métodos para que la UI obtenga información
    public boolean isPlaying() {
        return mediaPlayer!= null && mediaPlayer.isPlaying();
    }

    public int getCurrentPosition() {
        return mediaPlayer!= null? mediaPlayer.getCurrentPosition() : 0;
    }

    public int getDuration() {
        return mediaPlayer!= null? mediaPlayer.getDuration() : 0;
    }

    private void startForegroundService() {
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());
    }

    private Notification buildNotification() {
        if (songList == null || songList.isEmpty() || currentSongPosition < 0 || currentSongPosition >= songList.size()) {
            return new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setContentTitle("No song playing")
                    .setSmallIcon(R.drawable.ic_music_note)
                    .build();
        }

        Song currentSong = songList.get(currentSongPosition);

        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent contentPendingIntent = PendingIntent.getActivity(this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE);


        PendingIntent prevPendingIntent = PendingIntent.getService(this, 0, new Intent(this, MusicService.class).setAction(ACTION_PREVIOUS), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent playPausePendingIntent = PendingIntent.getService(this, 0, new Intent(this, MusicService.class).setAction(ACTION_PLAY_PAUSE), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent nextPendingIntent = PendingIntent.getService(this, 0, new Intent(this, MusicService.class).setAction(ACTION_NEXT), PendingIntent.FLAG_IMMUTABLE);


        int playPauseIcon = mediaPlayer.isPlaying() ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
               .setContentTitle(currentSong.getTitle())
               .setContentText(currentSong.getArtist())
               .setSmallIcon(R.drawable.ic_music_note)
               .setContentIntent(contentPendingIntent)
               .setOngoing(mediaPlayer.isPlaying())
               .addAction(android.R.drawable.ic_media_previous, "Previous", prevPendingIntent)
               .addAction(playPauseIcon, "Play/Pause", playPausePendingIntent)
               .addAction(android.R.drawable.ic_media_next, "Next", nextPendingIntent)
               .setStyle(new MediaStyle()
                       .setShowActionsInCompactView(0, 1, 2)
                       .setMediaSession(null));

        if (currentSong.getAlbumArt() != null) {
            builder.setLargeIcon(currentSong.getAlbumArt());
        } else {
            builder.setLargeIcon(BitmapFactory.decodeResource(getResources(), R.drawable.ic_music_note));
        }

        if (mediaPlayer.isPlaying() && mediaPlayer.getDuration() > 0) {
            builder.setProgress(mediaPlayer.getDuration(), mediaPlayer.getCurrentPosition(), false);
            builder.setWhen(System.currentTimeMillis() - mediaPlayer.getCurrentPosition());
            builder.setUsesChronometer(true);
        } else {
            builder.setProgress(0, 0, false);
            builder.setUsesChronometer(false);
        }

        return builder.build();
    }

    private void updateNotification() {
        notificationManager.notify(NOTIFICATION_ID, buildNotification());
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel serviceChannel = new NotificationChannel(
                    CHANNEL_ID,
                    "Music Service Channel",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(serviceChannel);
        }
    }

    public void stopPlayback() {
        if (mediaPlayer!= null) {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.stop();
            }
            notificationHandler.removeCallbacks(updateNotificationProgressRunnable);
            stopForeground(true); // Detiene el servicio en primer plano
            stopSelf(); // Detiene el servicio por completo
        }
    }

    private void loadExtendedMetadata(Song song) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(song.getPath());

            String year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR);
            String trackNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER);
            
            song.setYear(year);
            song.setTrackNumber(trackNumber);

            byte[] art = retriever.getEmbeddedPicture();
            if (art!= null) {
                Bitmap albumArt = BitmapFactory.decodeByteArray(art, 0, art.length);
                song.setAlbumArt(albumArt);
            } else {
                song.setAlbumArt(null); // O una imagen por defecto
            }
        } catch (Exception e) {
            // Maneja error si el archivo no puede ser leído
            e.printStackTrace();
        } finally {
            if (retriever!= null) {
                try {
                    retriever.release(); // Siempre liberar los recursos
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }
    }
    
    public Song getCurrentSong() {
        if (songList!= null &&!songList.isEmpty() && currentSongPosition >= 0 && currentSongPosition < songList.size()) {
            return songList.get(currentSongPosition);
        }
        return null;
    }

    private boolean requestAudioFocus() {
        int result = audioManager.requestAudioFocus(
                this,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN);
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonAudioFocus() {
        audioManager.abandonAudioFocus(this);
    }

    @Override
    public void onAudioFocusChange(int focusChange) {
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_GAIN:
                // Se ha recuperado el foco. Reanuda la reproducción.
                resumeSong();
                // Opcionalmente, restaura el volumen a la normalidad.
                break;
            case AudioManager.AUDIOFOCUS_LOSS:
                // Pérdida permanente del foco. Detiene la reproducción y liberar recursos.
                pauseSong(); // O stopPlayback() si se quiere detener completamente.
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                // Pérdida temporal. Pausa la reproducción.
                pauseSong();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                // Pérdida temporal, pero se puede seguir reproduciendo a un volumen más bajo ("ducking").
                // Por ahora, simplemente pausamos.
                pauseSong();
                break;
        }
    }
}
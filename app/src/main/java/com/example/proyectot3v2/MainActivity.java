package com.example.proyectot3v2;

import android.Manifest;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.ServiceConnection;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.IBinder;
import android.os.Handler;
import android.provider.MediaStore;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.WindowCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.appbar.AppBarLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity implements MusicService.MusicServiceListener, SearchView.OnQueryTextListener, SearchView.OnCloseListener {

    private static final String TAG = "MainActivity"; // Add TAG for logging
    private static final int PERMISSION_REQUEST_CODE_STORAGE = 101; // Renamed for clarity
    private static final int PERMISSION_REQUEST_CODE_NOTIFICATIONS = 102; // New constant
    private RecyclerView recyclerView;
    private SongAdapter songAdapter;
    private List<Song> songList;
    private List<Song> filteredSongList;

    private MusicService musicService;
    private boolean isBound = false;

    private SeekBar seekBar;
    private TextView currentTimeTextView, totalTimeTextView;
    private ImageButton playPauseButton;
    private ImageView currentAlbumArt;
    private TextView currentSongTitle;
    private TextView currentSongArtist;

    private Handler handler = new Handler();
    private Runnable updateSeekBarRunnable;

    private ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            Log.d(TAG, "Service Connected");
            MusicService.LocalBinder binder = (MusicService.LocalBinder) service;
            musicService = binder.getService();
            isBound = true;
            musicService.setMusicServiceListener(MainActivity.this);
            updateUI(); 
            handler.post(updateSeekBarRunnable);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            Log.d(TAG, "Service Disconnected");
            isBound = false;
            musicService = null;
            handler.removeCallbacks(updateSeekBarRunnable);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Log.d(TAG, "onCreate started.");
        // Esta llamada debe hacerse ANTES de setContentView()
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        AppBarLayout appBarLayout = findViewById(R.id.app_bar_layout);

        ViewCompat.setOnApplyWindowInsetsListener(appBarLayout, (v, windowInsets) -> {
            // Obtene los insets de las barras del sistema (estado y navegación)
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            
            // Aplica el inset superior como padding superior a la AppBarLayout
            v.setPadding(v.getPaddingLeft(), insets.top, v.getPaddingRight(), v.getPaddingBottom());
            
            // Devuelve los insets para que otras vistas descendientes también puedan procesarlos
            return windowInsets;
        });

        recyclerView = findViewById(R.id.recycler_view_songs);
        ViewCompat.setOnApplyWindowInsetsListener(recyclerView, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            
            // Aplica los insets izquierdo, derecho e inferior como padding
            v.setPadding(insets.left, v.getPaddingTop(), insets.right, insets.bottom);
            
            return windowInsets;
        });

        songList = new ArrayList<>(); 
        filteredSongList = new ArrayList<>(); 
        songAdapter = new SongAdapter(filteredSongList);

        checkAndRequestPermissions();

        // Initialize UI elements for current song playback
        playPauseButton = findViewById(R.id.btn_play_pause);
        ImageButton nextButton = findViewById(R.id.btn_next);
        ImageButton prevButton = findViewById(R.id.btn_previous);
        currentAlbumArt = findViewById(R.id.album_art);
        currentSongTitle = findViewById(R.id.song_title);
        currentSongArtist = findViewById(R.id.song_artist);

        playPauseButton.setOnClickListener(v -> {
            if (isBound) {
                if (musicService.isPlaying()) {
                    musicService.pauseSong();
                } else {
                    musicService.resumeSong();
                }
                updatePlayPauseButton();
            }
        });

        nextButton.setOnClickListener(v -> {
            if (isBound) {
                musicService.playNext();
            }
        });

        prevButton.setOnClickListener(v -> {
            if (isBound) {
                musicService.playPrevious();
            }
        });

        seekBar = findViewById(R.id.seek_bar);
        currentTimeTextView = findViewById(R.id.current_time);
        totalTimeTextView = findViewById(R.id.total_time);

        setupSeekBarUpdater();

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && isBound) {
                    // Actualiza el texto del tiempo actual mientras se arrastra
                    currentTimeTextView.setText(formatTime(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                // El usuario ha empezado a arrastrar. Se puede pausar la actualización automática.
                handler.removeCallbacks(updateSeekBarRunnable);
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                // El usuario ha soltado. Envia la nueva posición al servicio.q
                if (isBound) {
                    musicService.seekToPosition(seekBar.getProgress());
                }
                // Reanuda la actualización automática.
                handler.post(updateSeekBarRunnable);
            }
        });
        Log.d(TAG, "onCreate finished.");
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        Log.d(TAG, "onCreateOptionsMenu called.");
        getMenuInflater().inflate(R.menu.main_menu, menu);
        MenuItem searchItem = menu.findItem(R.id.action_search);
        if (searchItem != null) {
            SearchView searchView = (SearchView) searchItem.getActionView();
            if (searchView != null) {
                searchView.setOnQueryTextListener(this);
                searchView.setOnCloseListener(this);
                Log.d(TAG, "SearchView listeners set.");
            } else {
                Log.e(TAG, "SearchView is null after getting actionView.");
            }
        } else {
            Log.e(TAG, "Search MenuItem is null.");
        }
        return true;
    }

    @Override
    protected void onStart() {
        Log.d(TAG, "onStart called.");
        super.onStart();
        Intent intent = new Intent(this, MusicService.class);
        startService(intent); // Inicia el servicio para que se ejecute indefinidamente
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE); // Vincula la actividad al servicio
    }

    @Override
    protected void onDestroy() {
        Log.d(TAG, "onDestroy called.");
        super.onDestroy();
        handler.removeCallbacks(updateSeekBarRunnable);
        if (isBound) {
            unbindService(serviceConnection);
            isBound = false;
        }
    }

    @Override
    public void onPlaybackStarted() {
        Log.d(TAG, "onPlaybackStarted callback received. Updating UI.");
        updateUI();
    }

    private boolean checkAndRequestPermissions() {
        Log.d(TAG, "checkAndRequestPermissions called.");
        List<String> permissionsNeeded = new ArrayList<>();

        // Storage permissions
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { // API 33+
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                permissionsNeeded.add(Manifest.permission.READ_MEDIA_AUDIO);
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                permissionsNeeded.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            }
        }

        // Notification permission for Android 13+ (API 33+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissionsNeeded.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        }

        if (!permissionsNeeded.isEmpty()) {
            Log.d(TAG, "Requesting permissions: " + permissionsNeeded);
            ActivityCompat.requestPermissions(this, permissionsNeeded.toArray(new String[0]), PERMISSION_REQUEST_CODE_STORAGE); 
            return false;
        } else {
            Log.d(TAG, "All permissions already granted. Proceeding to load music.");
            handleAllPermissionsGranted();
            return true;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Log.d(TAG, "onRequestPermissionsResult called for request code: " + requestCode);
        if (requestCode == PERMISSION_REQUEST_CODE_STORAGE) { 
            boolean allPermissionsGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allPermissionsGranted = false;
                    break;
                }
            }
            if (allPermissionsGranted) {
                Log.d(TAG, "All requested permissions granted by user.");
                handleAllPermissionsGranted(); 
            } else {
                Toast.makeText(this, "Required permissions denied. Cannot load music or post notifications.", Toast.LENGTH_SHORT).show();
                Log.e(TAG, "One or more required permissions denied.");
            }
        }
    }

    private void handleAllPermissionsGranted() {
        Log.d(TAG, "handleAllPermissionsGranted: Loading music and setting up RecyclerView.");
        songList = loadMusicFiles(); 
        filteredSongList.clear();
        filteredSongList.addAll(songList); 
        setupRecyclerView(); 
        songAdapter.notifyDataSetChanged();
    }

    private void loadMusicAndSetupRecyclerView() {

        Log.w(TAG, "loadMusicAndSetupRecyclerView called directly. This method should be managed by permission flow.");

    }

    private void setupRecyclerView() {
        Log.d(TAG, "setupRecyclerView called.");

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(songAdapter);

        songAdapter.setOnItemClickListener(position -> {
            if (isBound) {
                musicService.setSongList(filteredSongList);
                musicService.playSong(position);

            }
        });
        Log.d(TAG, "RecyclerView setup complete.");
    }

    private List<Song> loadMusicFiles() {
        Log.d(TAG, "Loading music files...");
        List<Song> loadedSongs = new ArrayList<>();
        ContentResolver contentResolver = getContentResolver();
        Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;

        String musicFolderPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).getPath();
        
        String selection = MediaStore.Audio.Media.DATA + " LIKE?";
        String[] selectionArgs = new String[]{musicFolderPath + File.separator + "%"};

        String[] projection = {
                MediaStore.Audio.Media.DATA,        // Path del archivo
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION
        };

        Cursor cursor = contentResolver.query(uri, projection, selection, selectionArgs, null);

        if (cursor!= null && cursor.moveToFirst()) {
            int pathColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA);
            int titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
            int artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
            int albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM);
            int durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);

            do {
                String path = cursor.getString(pathColumn);
                String title = cursor.getString(titleColumn);
                String artist = cursor.getString(artistColumn);
                String album = cursor.getString(albumColumn);
                long duration = cursor.getLong(durationColumn);

                loadedSongs.add(new Song(path, title, artist, album, duration));
            } while (cursor.moveToNext());
            
            cursor.close();
        }

        Log.d(TAG, "Found " + loadedSongs.size() + " songs.");
        return loadedSongs;
    }

    private void setupSeekBarUpdater() {
        updateSeekBarRunnable = new Runnable() {
            @Override
            public void run() {
                if (isBound && musicService!= null) {
                    if (musicService.isPlaying()) {
                        int currentPosition = musicService.getCurrentPosition();
                        int totalDuration = musicService.getDuration();
                        
                        seekBar.setMax(totalDuration);
                        seekBar.setProgress(currentPosition);
                        
                        currentTimeTextView.setText(formatTime(currentPosition));
                        totalTimeTextView.setText(formatTime(totalDuration));
                    } else {

                        currentTimeTextView.setText(formatTime(musicService.getCurrentPosition()));
                        totalTimeTextView.setText(formatTime(musicService.getDuration()));
                    }
                } else if (musicService == null) {
                    Log.w(TAG, "musicService is null in updateSeekBarRunnable. Cannot update seek bar.");
                }
                handler.postDelayed(this, 500); // Actualizar cada 500 ms
            }
        };

    }

    private String formatTime(int millis) {
        long minutes = (millis / 1000) / 60;
        long seconds = (millis / 1000) % 60;
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds);
    }

    private void updateUI() {
        Log.d(TAG, "updateUI called.");
        if (isBound && musicService!= null && musicService.getCurrentSong() != null) {
            Song current = musicService.getCurrentSong();
            currentSongTitle.setText(current.getTitle());
            currentSongArtist.setText(current.getArtist());
            if (current.getAlbumArt() != null) {
                currentAlbumArt.setImageBitmap(current.getAlbumArt());
            } else {
                currentAlbumArt.setImageResource(R.drawable.ic_music_note); // Fallback
            }
            updatePlayPauseButton();
            Log.d(TAG, "UI updated for: " + current.getTitle());
        } else {
            Log.d(TAG, "updateUI: No song playing or service not bound.");
            currentSongTitle.setText(R.string.song_title_placeholder);
            currentSongArtist.setText(R.string.song_artist_placeholder);
            currentAlbumArt.setImageResource(R.drawable.ic_music_note);
            playPauseButton.setImageResource(android.R.drawable.ic_media_play);
        }
    }

    private void updatePlayPauseButton() {
        if (isBound && musicService!= null && musicService.isPlaying()) {
            playPauseButton.setImageResource(android.R.drawable.ic_media_pause);
        } else {
            playPauseButton.setImageResource(android.R.drawable.ic_media_play);
        }
    }

    @Override
    public boolean onQueryTextSubmit(String query) {
        Log.d(TAG, "onQueryTextSubmit: " + query);
        filterSongs(query);
        return true;
    }

    @Override
    public boolean onQueryTextChange(String newText) {
        Log.d(TAG, "onQueryTextChange: " + newText);
        filterSongs(newText);
        return true;
    }

    @Override
    public boolean onClose() {
        Log.d(TAG, "onClose called. Resetting song list.");
        if (songAdapter != null) {
            filteredSongList.clear();
            filteredSongList.addAll(songList);
            songAdapter.notifyDataSetChanged();
        } else {
            Log.e(TAG, "songAdapter is null in onClose. Cannot reset list.");
        }
        return false;
    }

    private void filterSongs(String query) {
        Log.d(TAG, "Filtering songs with query: " + query);
        if (songAdapter == null) { 
            Log.e(TAG, "songAdapter is null in filterSongs. Cannot filter.");
            return;
        }

        filteredSongList.clear();
        if (query.isEmpty()) {
            filteredSongList.addAll(songList);
        } else {
            for (Song song : songList) {
                if (song.getTitle().toLowerCase(Locale.getDefault()).contains(query.toLowerCase(Locale.getDefault()))) {
                    filteredSongList.add(song);
                }
            }
        }
        songAdapter.notifyDataSetChanged();
        Log.d(TAG, "Filtered list size: " + filteredSongList.size());
    }
}

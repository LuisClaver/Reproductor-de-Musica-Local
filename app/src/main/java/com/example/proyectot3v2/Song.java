package com.example.proyectot3v2;
import android.graphics.Bitmap;

public class Song {
    private final String path;
    private final String title;
    private final String artist;
    private final String album;
    private final long duration;
    private String year;
    private String trackNumber;
    private Bitmap albumArt;

    public Song(String path, String title, String artist, String album, long duration) {
        this.path = path;
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.duration = duration;
    }

    // Getters
    public String getPath() { return path; }
    public String getTitle() { return title; }
    public String getArtist() { return artist; }
    public String getAlbum() { return album; }
    public long getDuration() { return duration; }
    public String getYear() { return year; }
    public String getTrackNumber() { return trackNumber; }
    public Bitmap getAlbumArt() { return albumArt; }

    // Setters para metadatos adicionales
    public void setYear(String year) { this.year = year; }
    public void setTrackNumber(String trackNumber) { this.trackNumber = trackNumber; }
    public void setAlbumArt(Bitmap albumArt) { this.albumArt = albumArt; }
}

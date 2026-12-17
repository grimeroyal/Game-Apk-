package com.grimeroyal.tebakbola;

import android.app.Activity;
import android.media.AudioManager;
import android.os.Bundle;

public class MainActivity extends Activity {
    private GameView gameView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        gameView = new GameView(this);
        setContentView(gameView);
        // Tombol volume HP mengatur volume efek suara game
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Saat bermain, tombol kembali membawa ke menu pengaturan
        if (!gameView.onBack()) super.onBackPressed();
    }
}

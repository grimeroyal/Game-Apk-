package com.grimeroyal.tebakbola;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowSystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class GameViewRenderTest {

    private static final int W = 720, H = 1440;

    private void shot(View v, String name) throws Exception {
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bmp));
        File out = new File(System.getProperty("shotDir", "build/shots"), name + ".png");
        out.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    private void tap(View v, float x, float y) {
        MotionEvent e = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0);
        v.onTouchEvent(e);
        e.recycle();
    }

    private void tap(View v, RectF r) {
        tap(v, r.centerX(), r.centerY());
    }

    private Canvas frame;

    private void advance(View v, long ms) {
        if (frame == null) frame = new Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888));
        // maju bertahap agar state machine berjalan seperti di perangkat
        for (long t = 0; t < ms; t += 16) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16));
            v.draw(frame);
        }
    }

    private GameView newView() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        GameView v = new GameView(a);
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, W, H);
        return v;
    }

    @Test
    public void settingsAreClampedAndSaved() {
        GameView v = newView();
        for (int i = 0; i < 10; i++) tap(v, v.btnCupsPlus);
        assertEquals(GameView.MAX_CUPS, v.cupCount);
        for (int i = 0; i < 10; i++) tap(v, v.btnCupsMinus);
        assertEquals(GameView.MIN_CUPS, v.cupCount);
        for (int i = 0; i < 10; i++) tap(v, v.btnSpeedPlus);
        assertEquals(4, v.speedIndex);
        tap(v, v.btnCupsPlus);
        for (int i = 0; i < 10; i++) tap(v, v.btnDurPlus);
        assertEquals(GameView.DURATION_SEC.length - 1, v.durationIndex);
        tap(v, v.btnDurMinus);

        GameView reopened = newView();
        assertEquals(3, reopened.cupCount);
        assertEquals(4, reopened.speedIndex);
        assertEquals(GameView.DURATION_SEC.length - 2, reopened.durationIndex);
    }

    @Test
    public void shuffleLastsChosenDuration() {
        GameView v = newView();
        // default: kecepatan Sedang (400 ms/tukar); pilih lama acak 3 detik
        while (v.durationIndex > 0) tap(v, v.btnDurMinus);
        tap(v, v.btnStart);
        advance(v, 1850); // fase lihat bola
        assertEquals(GameView.State.SHUFFLE, v.state);
        advance(v, 2900);
        assertEquals(GameView.State.SHUFFLE, v.state);
        advance(v, 600);
        assertEquals(GameView.State.PICK, v.state);
    }

    @Test
    public void soundsAreAudibleAndNotClipped() throws Exception {
        for (short[] pcm : new short[][]{SoundFx.correctPcm(), SoundFx.wrongPcm()}) {
            int peak = 0;
            for (short x : pcm) peak = Math.max(peak, Math.abs((int) x));
            assertTrue("peak " + peak, peak > 8000 && peak < 32000);
            assertEquals(0, pcm[0]); // mulai dari nol: tanpa bunyi klik
        }
        writeWav(SoundFx.correctPcm(), "benar.wav");
        writeWav(SoundFx.wrongPcm(), "salah.wav");
    }

    private void writeWav(short[] pcm, String name) throws Exception {
        File out = new File(System.getProperty("shotDir", "build/shots"), name);
        out.getParentFile().mkdirs();
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + pcm.length * 2)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + pcm.length * 2).put("WAVEfmt ".getBytes())
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(SoundFx.RATE)
                .putInt(SoundFx.RATE * 2).putShort((short) 2).putShort((short) 16)
                .put("data".getBytes()).putInt(pcm.length * 2);
        for (short x : pcm) b.putShort(x);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(b.array());
        }
    }

    @Test
    public void renderStates() throws Exception {
        GameView v = newView();
        shot(v, "1_menu");

        tap(v, v.btnCupsPlus);
        tap(v, v.btnCupsPlus); // 5 gelas
        tap(v, v.btnSpeedPlus); // Cepat
        tap(v, v.btnDurPlus); // 8 detik
        shot(v, "2_menu_5_cepat_8dtk");

        tap(v, v.btnStart);
        advance(v, 700);
        shot(v, "3_show");
        advance(v, 1300);
        advance(v, 140);
        shot(v, "4_shuffle");
        advance(v, 15000);
        assertEquals(GameView.State.PICK, v.state);
        shot(v, "5_pick");

        // Salah terus sampai habis nyawa -> game over
        for (int round = 0; round < 10 && v.state != GameView.State.GAME_OVER; round++) {
            tap(v, W / 10f, v.baseY - 60);
            advance(v, 1300);
            if (round == 0) shot(v, "6_reveal");
            tap(v, W / 2f, H * 0.95f);
            advance(v, 700);
            if (v.state == GameView.State.SHOW) advance(v, 2000 + 9000);
        }
        assertEquals(GameView.State.GAME_OVER, v.state);
        shot(v, "7_game_over");

        tap(v, W / 2f, H * 0.95f);
        assertEquals(GameView.State.MENU, v.state);
    }
}

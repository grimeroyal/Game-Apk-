package com.grimeroyal.tebakbola;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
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

    private void advance(View v, long ms) throws Exception {
        // maju bertahap agar state machine berjalan seperti di perangkat
        for (long t = 0; t < ms; t += 16) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16));
            v.draw(new Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)));
        }
    }

    @Test
    public void renderStates() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        GameView v = new GameView(a);
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, W, H);

        shot(v, "1_idle");
        tap(v, W / 2f, H / 2f);
        advance(v, 700);
        shot(v, "2_show");
        advance(v, 1300);
        advance(v, 150);
        shot(v, "3_shuffle");
        advance(v, 8000);
        shot(v, "4_pick");
        tap(v, W / 6f, H * 0.62f - 100);
        advance(v, 1300);
        shot(v, "5_reveal");
    }
}

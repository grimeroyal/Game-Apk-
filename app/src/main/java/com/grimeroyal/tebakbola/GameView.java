package com.grimeroyal.tebakbola;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/**
 * Permainan tebak posisi bola di bawah gelas terbalik.
 * Alur: menu (atur jumlah gelas & kecepatan) -> lihat bola -> gelas diacak
 * -> pilih gelas -> hasil.
 */
public class GameView extends View {

    enum State { MENU, SHOW, SHUFFLE, PICK, REVEAL, GAME_OVER }

    static final int MIN_CUPS = 2;
    static final int MAX_CUPS = 6;
    private static final int MAX_LIVES = 3;
    private static final long SHOW_MS = 1600;
    private static final long LIFT_MS = 300;

    /** Durasi satu pertukaran gelas (ms) untuk tiap tingkat kecepatan. */
    private static final long[] SPEED_MS = {750, 550, 400, 280, 180};
    private static final String[] SPEED_NAMES = {"Sangat Lambat", "Lambat", "Sedang", "Cepat", "Sangat Cepat"};

    /** Lama pengacakan (detik). */
    static final int[] DURATION_SEC = {3, 5, 8, 12, 20};

    private final Random random = new Random();
    private final SharedPreferences prefs;
    private final SoundFx sound = new SoundFx();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    // Pengaturan (disimpan)
    int cupCount;
    int speedIndex;
    int durationIndex;

    // Tombol (untuk hit-test)
    final RectF btnCupsMinus = new RectF(), btnCupsPlus = new RectF();
    final RectF btnSpeedMinus = new RectF(), btnSpeedPlus = new RectF();
    final RectF btnDurMinus = new RectF(), btnDurPlus = new RectF();
    final RectF btnStart = new RectF(), btnMenu = new RectF();

    // Geometri
    private final float[] slotX = new float[MAX_CUPS];
    float baseY;
    private float cupW, cupH, ballR;

    // Keadaan gelas: slot tempat gelas i berada, dan tinggi angkat (0..1)
    private final int[] cupSlot = new int[MAX_CUPS];
    private final float[] lift = new float[MAX_CUPS];
    private int ballCup;

    // Keadaan permainan
    State state = State.MENU;
    private long phaseStart;
    private int score, lives = MAX_LIVES, best;
    private int pickedCup = -1;
    private boolean lastCorrect;

    // Pengacakan
    private int swapsLeft;
    private long swapMs;
    private int swapA = -1, swapB = -1; // indeks gelas yang sedang ditukar
    private long swapStart;

    public GameView(Context context) {
        super(context);
        prefs = context.getSharedPreferences("tebakbola", Context.MODE_PRIVATE);
        cupCount = clamp(prefs.getInt("cups", 3), MIN_CUPS, MAX_CUPS);
        speedIndex = clamp(prefs.getInt("speed", 2), 0, SPEED_MS.length - 1);
        durationIndex = clamp(prefs.getInt("duration", 1), 0, DURATION_SEC.length - 1);
        best = loadBest();
        resetCups();
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        baseY = h * 0.62f;
        layoutCups();
        layoutButtons(w, h);
    }

    private void layoutCups() {
        int w = getWidth(), h = getHeight();
        if (w == 0) return;
        float gap = w / (float) cupCount;
        for (int i = 0; i < cupCount; i++) slotX[i] = gap * (i + 0.5f);
        cupW = Math.min(Math.min(gap * 0.78f, h * 0.2f), w * 0.24f);
        cupH = cupW * 1.15f;
        ballR = cupW * 0.24f;
    }

    private void layoutButtons(int w, int h) {
        float b = w * 0.12f;          // ukuran tombol - / +
        float left = w * 0.08f, right = w * 0.92f;
        float y1 = h * 0.23f, y2 = h * 0.325f, y3 = h * 0.42f;
        btnCupsMinus.set(left, y1 - b / 2, left + b, y1 + b / 2);
        btnCupsPlus.set(right - b, y1 - b / 2, right, y1 + b / 2);
        btnSpeedMinus.set(left, y2 - b / 2, left + b, y2 + b / 2);
        btnSpeedPlus.set(right - b, y2 - b / 2, right, y2 + b / 2);
        btnDurMinus.set(left, y3 - b / 2, left + b, y3 + b / 2);
        btnDurPlus.set(right - b, y3 - b / 2, right, y3 + b / 2);
        btnStart.set(w * 0.25f, h * 0.76f, w * 0.75f, h * 0.76f + b * 1.1f);
        btnMenu.set(w * 0.03f, h * 0.025f, w * 0.25f, h * 0.025f + b * 0.7f);
    }

    // ---------------------------------------------------------- pengaturan

    private String bestKey() {
        return "best_" + cupCount + "_" + speedIndex + "_" + durationIndex;
    }

    private int loadBest() {
        return prefs.getInt(bestKey(), 0);
    }

    private void changeCups(int delta) {
        int n = clamp(cupCount + delta, MIN_CUPS, MAX_CUPS);
        if (n == cupCount) return;
        cupCount = n;
        saveSettings();
        resetCups();
        layoutCups();
    }

    private void changeSpeed(int delta) {
        int s = clamp(speedIndex + delta, 0, SPEED_MS.length - 1);
        if (s == speedIndex) return;
        speedIndex = s;
        saveSettings();
    }

    private void changeDuration(int delta) {
        int d = clamp(durationIndex + delta, 0, DURATION_SEC.length - 1);
        if (d == durationIndex) return;
        durationIndex = d;
        saveSettings();
    }

    private void saveSettings() {
        prefs.edit().putInt("cups", cupCount).putInt("speed", speedIndex)
                .putInt("duration", durationIndex).apply();
        best = loadBest();
        invalidate();
    }

    // ---------------------------------------------------------------- alur

    private void resetCups() {
        for (int i = 0; i < MAX_CUPS; i++) {
            cupSlot[i] = i;
            lift[i] = 0f;
        }
        ballCup = cupCount / 2;
    }

    private void newGame() {
        score = 0;
        lives = MAX_LIVES;
        best = loadBest();
        startRound();
    }

    private void startRound() {
        resetCups();
        ballCup = random.nextInt(cupCount);
        pickedCup = -1;
        // Jumlah pertukaran = lama acak / durasi satu pertukaran
        swapMs = SPEED_MS[speedIndex];
        swapsLeft = Math.max(1, Math.round(DURATION_SEC[durationIndex] * 1000f / swapMs));
        setState(State.SHOW);
    }

    void goToMenu() {
        resetCups();
        swapA = swapB = -1;
        setState(State.MENU);
    }

    /** Tombol kembali: keluar ke menu bila sedang bermain. */
    boolean onBack() {
        if (state == State.MENU) return false;
        goToMenu();
        return true;
    }

    private void setState(State s) {
        state = s;
        phaseStart = SystemClock.uptimeMillis();
        invalidate();
    }

    private void nextSwap(long now) {
        int sa = random.nextInt(cupCount);
        int sb = (sa + 1 + random.nextInt(cupCount - 1)) % cupCount;
        swapA = cupAtSlot(sa);
        swapB = cupAtSlot(sb);
        swapStart = now;
    }

    private int cupAtSlot(int slot) {
        for (int i = 0; i < cupCount; i++) if (cupSlot[i] == slot) return i;
        return 0;
    }

    private void update(long now) {
        long t = now - phaseStart;
        switch (state) {
            case SHOW: {
                // Angkat gelas berisi bola, tahan, lalu turunkan
                float v;
                if (t < LIFT_MS) v = t / (float) LIFT_MS;
                else if (t < SHOW_MS - LIFT_MS) v = 1f;
                else v = Math.max(0f, (SHOW_MS - t) / (float) LIFT_MS);
                lift[ballCup] = ease(v);
                if (t >= SHOW_MS + 200) {
                    lift[ballCup] = 0f;
                    setState(State.SHUFFLE);
                    nextSwap(SystemClock.uptimeMillis());
                }
                break;
            }
            case SHUFFLE: {
                if (now - swapStart >= swapMs) {
                    int tmp = cupSlot[swapA];
                    cupSlot[swapA] = cupSlot[swapB];
                    cupSlot[swapB] = tmp;
                    swapsLeft--;
                    if (swapsLeft <= 0) {
                        swapA = swapB = -1;
                        setState(State.PICK);
                    } else {
                        nextSwap(now);
                    }
                }
                break;
            }
            case REVEAL: {
                lift[pickedCup] = ease(Math.min(1f, t / (float) LIFT_MS));
                if (!lastCorrect && t > 600) {
                    lift[ballCup] = ease(Math.min(1f, (t - 600) / (float) LIFT_MS));
                }
                break;
            }
            default:
                break;
        }
    }

    private void onPick(int cup) {
        pickedCup = cup;
        lastCorrect = cup == ballCup;
        if (lastCorrect) {
            score++;
            sound.playCorrect();
        } else {
            lives--;
            sound.playWrong();
        }
        if (score > best) {
            best = score;
            prefs.edit().putInt(bestKey(), best).apply();
        }
        setState(State.REVEAL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        float x = e.getX(), y = e.getY();
        long t = SystemClock.uptimeMillis() - phaseStart;

        if (state != State.MENU && hit(btnMenu, x, y)) {
            goToMenu();
            return true;
        }
        switch (state) {
            case MENU:
                if (hit(btnCupsMinus, x, y)) changeCups(-1);
                else if (hit(btnCupsPlus, x, y)) changeCups(1);
                else if (hit(btnSpeedMinus, x, y)) changeSpeed(-1);
                else if (hit(btnSpeedPlus, x, y)) changeSpeed(1);
                else if (hit(btnDurMinus, x, y)) changeDuration(-1);
                else if (hit(btnDurPlus, x, y)) changeDuration(1);
                else if (hit(btnStart, x, y)) newGame();
                break;
            case PICK: {
                int cup = hitCup(x, y);
                if (cup >= 0) onPick(cup);
                break;
            }
            case REVEAL:
                if (t > 1000) {
                    if (lives <= 0) setState(State.GAME_OVER);
                    else startRound();
                }
                break;
            case GAME_OVER:
                if (t > 600) {
                    if (hit(btnStart, x, y)) newGame();
                    else goToMenu();
                }
                break;
            default:
                break;
        }
        return true;
    }

    private static boolean hit(RectF r, float x, float y) {
        // sedikit diperbesar agar mudah disentuh
        float pad = r.height() * 0.2f;
        return x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad;
    }

    private int hitCup(float x, float y) {
        float top = baseY - cupH - cupH * 0.3f;
        float bottom = baseY + cupH * 0.3f;
        if (y < top || y > bottom) return -1;
        int bestCup = -1;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < cupCount; i++) {
            float d = Math.abs(x - slotX[cupSlot[i]]);
            if (d < bestDist) {
                bestDist = d;
                bestCup = i;
            }
        }
        return bestDist < cupW * 0.7f ? bestCup : -1;
    }

    // -------------------------------------------------------------- gambar

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        update(now);

        int w = getWidth(), h = getHeight();

        // Latar meja
        paint.setColor(Color.BLACK);
        paint.setShader(new LinearGradient(0, 0, 0, h,
                Color.rgb(20, 70, 40), Color.rgb(8, 35, 20), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        paint.setColor(Color.argb(60, 0, 0, 0));
        c.drawRect(0, baseY, w, h, paint);

        // Posisi x dan offset y tiap gelas
        float[] cx = new float[cupCount];
        float[] dy = new float[cupCount];
        for (int i = 0; i < cupCount; i++) cx[i] = slotX[cupSlot[i]];
        if (state == State.SHUFFLE && swapA >= 0) {
            float p = ease(Math.min(1f, (now - swapStart) / (float) swapMs));
            float xa = slotX[cupSlot[swapA]], xb = slotX[cupSlot[swapB]];
            cx[swapA] = xa + (xb - xa) * p;
            cx[swapB] = xb + (xa - xb) * p;
            float arc = (float) Math.sin(Math.PI * p);
            dy[swapA] = -arc * cupH * 0.25f;
            dy[swapB] = arc * cupH * 0.08f;
        }

        // Bola (di bawah gelas)
        float bx = cx[ballCup];
        float by = baseY + dy[ballCup] - ballR; // bola ikut terbawa gelasnya
        if (dy[ballCup] == 0f) drawShadow(c, bx, baseY, ballR * 1.1f, 1f);
        paint.setColor(Color.BLACK); // alpha penuh untuk shader
        paint.setShader(new RadialGradient(bx - ballR * 0.35f, by - ballR * 0.35f, ballR * 1.3f,
                Color.rgb(255, 245, 180), Color.rgb(230, 160, 20), Shader.TileMode.CLAMP));
        c.drawCircle(bx, by, ballR, paint);
        paint.setShader(null);

        // Gelas: yang sedang "naik" digambar terakhir agar di depan
        for (int i = 0; i < cupCount; i++) if (i != swapA) drawCup(c, cx[i], baseY + dy[i], lift[i]);
        if (swapA >= 0) drawCup(c, cx[swapA], baseY + dy[swapA], lift[swapA]);

        if (state == State.MENU) drawMenu(c, w, h);
        else drawHud(c, w, h);

        if (state == State.SHOW || state == State.SHUFFLE || state == State.REVEAL) {
            postInvalidateOnAnimation();
        }
    }

    private void drawShadow(Canvas c, float x, float y, float rx, float alpha) {
        paint.setColor(Color.argb((int) (90 * alpha), 0, 0, 0));
        rect.set(x - rx, y - rx * 0.18f, x + rx, y + rx * 0.18f);
        c.drawOval(rect, paint);
    }

    private void drawCup(Canvas c, float x, float groundY, float liftV) {
        float bottom = groundY - liftV * cupH * 0.75f;
        float top = bottom - cupH;
        float bw = cupW / 2f, tw = cupW * 0.33f;

        drawShadow(c, x, baseY, bw * (1f - 0.3f * liftV), 1f - 0.5f * liftV);

        path.reset();
        path.moveTo(x - bw, bottom);
        path.lineTo(x - tw, top);
        path.lineTo(x + tw, top);
        path.lineTo(x + bw, bottom);
        path.close();
        paint.setColor(Color.BLACK); // alpha penuh untuk shader
        paint.setShader(new LinearGradient(x - bw, 0, x + bw, 0,
                new int[]{Color.rgb(120, 15, 15), Color.rgb(235, 70, 60), Color.rgb(150, 20, 20)},
                new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        paint.setShader(null);

        // Pita dekorasi
        paint.setColor(Color.rgb(255, 210, 80));
        float bandY = top + cupH * 0.3f;
        float bandHalf = tw + (bw - tw) * 0.3f;
        rect.set(x - bandHalf, bandY, x + bandHalf, bandY + cupH * 0.06f);
        c.drawRect(rect, paint);

        // Bibir gelas
        paint.setColor(Color.rgb(100, 10, 10));
        rect.set(x - bw - cupW * 0.03f, bottom - cupH * 0.08f, x + bw + cupW * 0.03f, bottom);
        c.drawRoundRect(rect, cupW * 0.04f, cupW * 0.04f, paint);

        // Dasar atas
        paint.setColor(Color.rgb(170, 30, 25));
        rect.set(x - tw, top - cupH * 0.04f, x + tw, top + cupH * 0.04f);
        c.drawOval(rect, paint);
    }

    private void drawButton(Canvas c, RectF r, String label, boolean enabled, int fill, float textSize) {
        paint.setColor(enabled ? fill : Color.argb(60, 255, 255, 255));
        float rad = r.height() * 0.3f;
        c.drawRoundRect(r, rad, rad, paint);
        textPaint.setTextSize(textSize);
        textPaint.setColor(enabled ? Color.WHITE : Color.argb(110, 255, 255, 255));
        float ty = r.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f;
        c.drawText(label, r.centerX(), ty, textPaint);
    }

    private void drawSetting(Canvas c, int w, RectF minus, RectF plus, String label, String value,
                             boolean canMinus, boolean canPlus, float s) {
        int btnColor = Color.rgb(60, 130, 80);
        drawButton(c, minus, "\u2212", canMinus, btnColor, s * 1.3f);
        drawButton(c, plus, "+", canPlus, btnColor, s * 1.3f);
        textPaint.setColor(Color.argb(190, 255, 255, 255));
        textPaint.setTextSize(s * 0.7f);
        c.drawText(label, w / 2f, minus.centerY() - s * 0.35f, textPaint);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(s * 1.05f);
        c.drawText(value, w / 2f, minus.centerY() + s * 0.75f, textPaint);
    }

    private void drawMenu(Canvas c, int w, int h) {
        float s = w / 20f;

        textPaint.setTextSize(s * 1.6f);
        textPaint.setColor(Color.rgb(255, 215, 90));
        c.drawText("TEBAK BOLA", w / 2f, h * 0.1f, textPaint);
        textPaint.setTextSize(s * 0.75f);
        textPaint.setColor(Color.argb(200, 255, 255, 255));
        c.drawText("Terbaik (pengaturan ini): " + best, w / 2f, h * 0.17f, textPaint);

        drawSetting(c, w, btnCupsMinus, btnCupsPlus, "Jumlah gelas", String.valueOf(cupCount),
                cupCount > MIN_CUPS, cupCount < MAX_CUPS, s);
        drawSetting(c, w, btnSpeedMinus, btnSpeedPlus, "Kecepatan acak", SPEED_NAMES[speedIndex],
                speedIndex > 0, speedIndex < SPEED_MS.length - 1, s);
        drawSetting(c, w, btnDurMinus, btnDurPlus, "Lama acak", DURATION_SEC[durationIndex] + " detik",
                durationIndex > 0, durationIndex < DURATION_SEC.length - 1, s);

        drawButton(c, btnStart, "MULAI", true, Color.rgb(230, 150, 20), s * 1.1f);
    }

    private void drawHud(Canvas c, int w, int h) {
        float s = w / 20f;

        drawButton(c, btnMenu, "\u2039 Menu", true, Color.argb(70, 255, 255, 255), s * 0.65f);

        textPaint.setTextSize(s * 1.6f);
        textPaint.setColor(Color.rgb(255, 215, 90));
        c.drawText("TEBAK BOLA", w / 2f, h * 0.1f, textPaint);

        textPaint.setTextSize(s * 0.8f);
        textPaint.setColor(Color.WHITE);
        c.drawText("Skor " + score + "     Terbaik " + best,
                w / 2f, h * 0.17f, textPaint);
        textPaint.setTextSize(s * 0.6f);
        textPaint.setColor(Color.argb(170, 255, 255, 255));
        c.drawText(cupCount + " gelas \u2022 " + SPEED_NAMES[speedIndex] + " \u2022 "
                + DURATION_SEC[durationIndex] + " detik", w / 2f, h * 0.21f, textPaint);

        StringBuilder hearts = new StringBuilder();
        for (int i = 0; i < MAX_LIVES; i++) hearts.append(i < lives ? "\u2665" : "\u2661");
        textPaint.setColor(Color.rgb(255, 90, 90));
        textPaint.setTextSize(s * 1.1f);
        c.drawText(hearts.toString(), w / 2f, h * 0.27f, textPaint);

        String msg, sub = null;
        int color = Color.WHITE;
        switch (state) {
            case SHOW:
                msg = "Perhatikan bolanya!";
                break;
            case SHUFFLE:
                msg = "Mengacak...";
                long left = swapsLeft * swapMs - (SystemClock.uptimeMillis() - swapStart);
                sub = "Sisa " + Math.max(1, (left + 999) / 1000) + " detik";
                break;
            case PICK:
                msg = "Di gelas mana bolanya?";
                sub = "Ketuk salah satu gelas";
                break;
            case REVEAL:
                if (lastCorrect) {
                    msg = "Benar! +1";
                    color = Color.rgb(120, 255, 120);
                } else {
                    msg = "Salah!";
                    color = Color.rgb(255, 110, 110);
                }
                if (SystemClock.uptimeMillis() - phaseStart > 1000) {
                    sub = lives <= 0 ? "Ketuk untuk lanjut" : "Ketuk untuk ronde berikutnya";
                }
                break;
            case GAME_OVER:
            default:
                msg = "Permainan Selesai \u2022 Skor " + score;
                sub = "Ketuk di luar tombol untuk ke menu";
                color = Color.rgb(255, 215, 90);
                break;
        }
        textPaint.setColor(color);
        textPaint.setTextSize(s * 1.1f);
        c.drawText(msg, w / 2f, h * 0.72f, textPaint);
        if (state == State.GAME_OVER) {
            drawButton(c, btnStart, "MAIN LAGI", true, Color.rgb(230, 150, 20), s * 1.0f);
        }
        if (sub != null) {
            textPaint.setColor(Color.argb(200, 255, 255, 255));
            textPaint.setTextSize(s * 0.7f);
            c.drawText(sub, w / 2f, state == State.GAME_OVER ? h * 0.9f : h * 0.78f, textPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        sound.release();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static float ease(float t) {
        return t * t * (3f - 2f * t);
    }
}

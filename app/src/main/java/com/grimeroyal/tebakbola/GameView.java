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
 * Permainan tebak posisi bola di bawah 3 gelas terbalik.
 * Alur: lihat bola -> gelas ditutup -> gelas diacak -> pilih gelas -> hasil.
 */
public class GameView extends View {

    private enum State { IDLE, SHOW, SHUFFLE, PICK, REVEAL, GAME_OVER }

    private static final int CUPS = 3;
    private static final int MAX_LIVES = 3;
    private static final long SHOW_MS = 1600;
    private static final long LIFT_MS = 300;

    private final Random random = new Random();
    private final SharedPreferences prefs;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    // Geometri
    private final float[] slotX = new float[CUPS];
    private float baseY, cupW, cupH, ballR;

    // Keadaan gelas: slot tempat gelas i berada, dan tinggi angkat (0..1)
    private final int[] cupSlot = {0, 1, 2};
    private final float[] lift = new float[CUPS];
    private int ballCup = 1;

    // Keadaan permainan
    private State state = State.IDLE;
    private long phaseStart;
    private int score, level = 1, lives = MAX_LIVES, best;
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
        best = prefs.getInt("best", 0);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float gap = w / 3f;
        for (int i = 0; i < CUPS; i++) slotX[i] = gap * (i + 0.5f);
        cupW = Math.min(gap * 0.78f, h * 0.2f);
        cupH = cupW * 1.15f;
        ballR = cupW * 0.24f;
        baseY = h * 0.62f;
    }

    // ---------------------------------------------------------------- alur

    private void startRound() {
        for (int i = 0; i < CUPS; i++) {
            cupSlot[i] = i;
            lift[i] = 0f;
        }
        ballCup = random.nextInt(CUPS);
        pickedCup = -1;
        swapsLeft = Math.min(4 + level * 2, 30);
        swapMs = Math.max(160, 520 - (level - 1) * 40);
        setState(State.SHOW);
    }

    private void setState(State s) {
        state = s;
        phaseStart = SystemClock.uptimeMillis();
        invalidate();
    }

    private void nextSwap(long now) {
        int sa = random.nextInt(CUPS);
        int sb = (sa + 1 + random.nextInt(CUPS - 1)) % CUPS;
        swapA = cupAtSlot(sa);
        swapB = cupAtSlot(sb);
        swapStart = now;
    }

    private int cupAtSlot(int slot) {
        for (int i = 0; i < CUPS; i++) if (cupSlot[i] == slot) return i;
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
            level++;
        } else {
            lives--;
        }
        if (score > best) {
            best = score;
            prefs.edit().putInt("best", best).apply();
        }
        setState(State.REVEAL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        long t = SystemClock.uptimeMillis() - phaseStart;
        switch (state) {
            case IDLE:
                startRound();
                break;
            case PICK: {
                int cup = hitCup(e.getX(), e.getY());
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
                    score = 0;
                    level = 1;
                    lives = MAX_LIVES;
                    startRound();
                }
                break;
            default:
                break;
        }
        return true;
    }

    private int hitCup(float x, float y) {
        float top = baseY - cupH - cupH * 0.3f;
        float bottom = baseY + cupH * 0.3f;
        if (y < top || y > bottom) return -1;
        for (int i = 0; i < CUPS; i++) {
            float cx = slotX[cupSlot[i]];
            if (Math.abs(x - cx) < cupW * 0.65f) return i;
        }
        return -1;
    }

    // -------------------------------------------------------------- gambar

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        update(now);

        int w = getWidth(), h = getHeight();

        // Latar meja
        paint.setShader(new LinearGradient(0, 0, 0, h,
                Color.rgb(20, 70, 40), Color.rgb(8, 35, 20), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        paint.setColor(Color.argb(60, 0, 0, 0));
        c.drawRect(0, baseY, w, h, paint);

        // Posisi x dan offset y tiap gelas
        float[] cx = new float[CUPS];
        float[] dy = new float[CUPS];
        for (int i = 0; i < CUPS; i++) cx[i] = slotX[cupSlot[i]];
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
        for (int i = 0; i < CUPS; i++) if (i != swapA) drawCup(c, cx[i], baseY + dy[i], lift[i]);
        if (swapA >= 0) drawCup(c, cx[swapA], baseY + dy[swapA], lift[swapA]);

        drawHud(c, w, h);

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

    private void drawHud(Canvas c, int w, int h) {
        float s = w / 20f;

        textPaint.setTextSize(s * 1.6f);
        textPaint.setColor(Color.rgb(255, 215, 90));
        c.drawText("TEBAK BOLA", w / 2f, h * 0.1f, textPaint);

        textPaint.setTextSize(s * 0.8f);
        textPaint.setColor(Color.WHITE);
        StringBuilder hearts = new StringBuilder();
        for (int i = 0; i < MAX_LIVES; i++) hearts.append(i < lives ? "\u2665" : "\u2661");
        c.drawText("Skor " + score + "   Level " + level + "   Terbaik " + best,
                w / 2f, h * 0.17f, textPaint);
        textPaint.setColor(Color.rgb(255, 90, 90));
        textPaint.setTextSize(s * 1.1f);
        c.drawText(hearts.toString(), w / 2f, h * 0.23f, textPaint);

        String msg, sub = null;
        int color = Color.WHITE;
        switch (state) {
            case IDLE:
                msg = "Ketuk untuk mulai";
                sub = "Ingat gelas yang berisi bola";
                break;
            case SHOW:
                msg = "Perhatikan bolanya!";
                break;
            case SHUFFLE:
                msg = "Mengacak...";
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
                msg = "Permainan Selesai";
                sub = "Skor: " + score + "  \u2022  Ketuk untuk main lagi";
                color = Color.rgb(255, 215, 90);
                break;
        }
        textPaint.setColor(color);
        textPaint.setTextSize(s * 1.2f);
        c.drawText(msg, w / 2f, h * 0.8f, textPaint);
        if (sub != null) {
            textPaint.setColor(Color.argb(200, 255, 255, 255));
            textPaint.setTextSize(s * 0.75f);
            c.drawText(sub, w / 2f, h * 0.86f, textPaint);
        }
    }

    private static float ease(float t) {
        return t * t * (3f - 2f * t);
    }
}

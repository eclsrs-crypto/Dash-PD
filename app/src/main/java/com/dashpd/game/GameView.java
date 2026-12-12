package com.dashpd.game;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

public class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

    private Thread gameThread;
    private boolean isRunning = false;
    private final SurfaceHolder holder;

    // Кисти
    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint();
    private final Paint playerPaint = new Paint();

    // Размеры
    private int screenWidth;
    private int screenHeight;

    // Игрок
    private float playerX = 0f;
    private float playerY = 0f;
    private final float playerSize = 80f;
    private final float playerSpeed = 300f; // пикселей в секунду

    // Джойстик
    private Joystick joystick;

    public GameView(Context context) {
        super(context);
        holder = getHolder();
        holder.addCallback(this);
        setFocusable(true); // нужно для обработки касаний

        bgPaint.setColor(Color.parseColor("#1A1A1A"));
        gridPaint.setColor(Color.parseColor("#333333"));
        gridPaint.setStrokeWidth(2f);
        playerPaint.setColor(Color.parseColor("#4CAF50"));

        joystick = new Joystick();
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        screenWidth = getWidth();
        screenHeight = getHeight();
        joystick.setScreenHeight(screenHeight);

        // Центрируем игрока при старте
        playerX = (screenWidth - playerSize) / 2f;
        playerY = (screenHeight - playerSize) / 2f;

        isRunning = true;
        gameThread = new Thread(this);
        gameThread.start();
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        screenWidth = width;
        screenHeight = height;
        joystick.setScreenHeight(screenHeight);
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        isRunning = false;
        try {
            if (gameThread != null) gameThread.join();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Передаем все касания джойстику
        joystick.onTouchEvent(event);
        return true;
    }

    @Override
    public void run() {
        long lastTime = System.nanoTime();
        final double NS_PER_SECOND = 1_000_000_000.0;

        while (isRunning) {
            long now = System.nanoTime();
            double deltaTime = (now - lastTime) / NS_PER_SECOND;
            lastTime = now;

            update(deltaTime);
            draw();
        }
    }

    private void update(double deltaTime) {
        // Получаем направление от джойстика (-1.0 до 1.0)
        float dx = joystick.getDirX();
        float dy = joystick.getDirY();

        // Двигаем игрока: скорость * время * направление
        playerX += dx * playerSpeed * deltaTime;
        playerY += dy * playerSpeed * deltaTime;

        // Простые коллизии со стенами экрана (не выпускаем за края)
        if (playerX < 0) playerX = 0;
        if (playerX + playerSize > screenWidth) playerX = screenWidth - playerSize;
        if (playerY < 0) playerY = 0;
        if (playerY + playerSize > screenHeight) playerY = screenHeight - playerSize;
    }

    private void draw() {
        Canvas canvas = holder.lockCanvas();
        if (canvas != null) {
            // Фон
            canvas.drawColor(bgPaint.getColor());

            // Сетка
            int gridSize = 100;
            for (int x = 0; x < screenWidth; x += gridSize) {
                canvas.drawLine(x, 0, x, screenHeight, gridPaint);
            }
            for (int y = 0; y < screenHeight; y += gridSize) {
                canvas.drawLine(0, y, screenWidth, y, gridPaint);
            }

            // Игрок
            canvas.drawRect(playerX, playerY, playerX + playerSize, playerY + playerSize, playerPaint);

            // Джойстик (рисуем поверх всего)
            joystick.draw(canvas);

            holder.unlockCanvasAndPost(canvas);
        }
    }
}

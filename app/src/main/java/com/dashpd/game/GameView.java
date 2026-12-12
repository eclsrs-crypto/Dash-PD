package com.dashpd.game;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

public class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

    private Thread gameThread;
    private boolean isRunning = false;
    private final SurfaceHolder holder;

    // Кисти для рисования
    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint();
    private final Paint playerPaint = new Paint();

    // Размеры экрана
    private int screenWidth;
    private int screenHeight;

    // Параметры игрока
    private float playerX = 0f;
    private float playerY = 0f;
    private final float playerSize = 80f; // размер квадрата в пикселях

    public GameView(Context context) {
        super(context);
        holder = getHolder();
        holder.addCallback(this);

        // Настройка кистей
        bgPaint.setColor(Color.parseColor("#1A1A1A")); // темно-серый
        gridPaint.setColor(Color.parseColor("#333333")); // цвет линий сетки
        gridPaint.setStrokeWidth(2f);
        playerPaint.setColor(Color.parseColor("#4CAF50")); // зеленый игрок
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        // Экран создан, можно запускать цикл
        screenWidth = getWidth();
        screenHeight = getHeight();

        // Ставим игрока в центр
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
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        // Экран уничтожен (свернули приложение), останавливаем цикл
        isRunning = false;
        try {
            if (gameThread != null) {
                gameThread.join();
            }
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    @Override
    public void run() {
        long lastTime = System.nanoTime();
        final double NS_PER_SECOND = 1_000_000_000.0;

        // Игровой цикл
        while (isRunning) {
            long now = System.nanoTime();
            double deltaTime = (now - lastTime) / NS_PER_SECOND; // время с прошлого кадра в секундах
            lastTime = now;

            update(deltaTime);
            draw();
        }
    }

    private void update(double deltaTime) {
        // Пока здесь пусто. На этапе 3 тут будет логика движения.
    }

    private void draw() {
        Canvas canvas = holder.lockCanvas();
        if (canvas != null) {
            // 1. Фон
            canvas.drawColor(bgPaint.getColor());

            // 2. Сетка (клетки по 100 пикселей)
            int gridSize = 100;
            for (int x = 0; x < screenWidth; x += gridSize) {
                canvas.drawLine(x, 0, x, screenHeight, gridPaint);
            }
            for (int y = 0; y < screenHeight; y += gridSize) {
                canvas.drawLine(0, y, screenWidth, y, gridPaint);
            }

            // 3. Игрок
            canvas.drawRect(playerX, playerY, playerX + playerSize, playerY + playerSize, playerPaint);

            holder.unlockCanvasAndPost(canvas);
        }
    }
                             }

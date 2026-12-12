package com.dashpd.game;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import java.util.Random;

public class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

    private Thread gameThread;
    private boolean isRunning = false;
    private final SurfaceHolder holder;
    private final Random random = new Random();

    // Кисти
    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint();
    private final Paint playerPaint = new Paint();
    private final Paint foodPaint = new Paint();
    private final Paint hudBgPaint = new Paint();
    private final Paint hpPaint = new Paint();
    private final Paint hungerPaint = new Paint();
    private final Paint textPaint = new Paint();

    // Размеры
    private int screenWidth;
    private int screenHeight;

    // Игрок
    private float playerX = 0f;
    private float playerY = 0f;
    private final float playerSize = 80f;
    private final float playerSpeed = 300f;

    // Характеристики
    private float maxHp = 100f;
    private float currentHp = 100f;
    private float maxHunger = 100f;
    private float currentHunger = 100f;
    private float hungerTimer = 0f;
    private final float hungerTickTime = 1.5f; // Голод падает на 1 ед. каждые 1.5 секунды

    // Еда
    private float foodX, foodY;
    private final float foodSize = 60f;

    // Состояние игры
    private boolean isGameOver = false;
    private Joystick joystick;

    public GameView(Context context) {
        super(context);
        holder = getHolder();
        holder.addCallback(this);
        setFocusable(true);

        // Настройка цветов
        bgPaint.setColor(Color.parseColor("#1A1A1A"));
        gridPaint.setColor(Color.parseColor("#333333"));
        gridPaint.setStrokeWidth(2f);
        playerPaint.setColor(Color.parseColor("#4CAF50"));
        foodPaint.setColor(Color.parseColor("#FF9800")); // Оранжевый
        
        hudBgPaint.setColor(Color.parseColor("#AA000000")); // Полупрозрачный черный
        hpPaint.setColor(Color.parseColor("#F44336")); // Красный
        hungerPaint.setColor(Color.parseColor("#FFC107")); // Желтый
        
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(50f);
        textPaint.setTextAlign(Paint.Align.CENTER);

        joystick = new Joystick();
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        screenWidth = getWidth();
        screenHeight = getHeight();
        joystick.setScreenHeight(screenHeight);

        resetGame();

        isRunning = true;
        gameThread = new Thread(this);
        gameThread.start();
    }

    private void resetGame() {
        playerX = (screenWidth - playerSize) / 2f;
        playerY = (screenHeight - playerSize) / 2f;
        
        currentHp = maxHp;
        currentHunger = maxHunger;
        hungerTimer = 0f;
        isGameOver = false;
        
        spawnFood();
    }

    private void spawnFood() {
        // Спавним еду в случайном месте, отступая от краев
        foodX = 100f + random.nextFloat() * (screenWidth - 200f - foodSize);
        foodY = 200f + random.nextFloat() * (screenHeight - 400f - foodSize); // Отступ сверху для HUD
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
        if (isGameOver) {
            // Обработка нажатия на кнопку "Заново"
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                float btnX = screenWidth / 2f;
                float btnY = screenHeight / 2f + 150f;
                // Простая проверка попадания по кнопке (радиус 150)
                if (Math.hypot(event.getX() - btnX, event.getY() - btnY) < 200) {
                    resetGame();
                }
            }
            return true;
        }
        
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

            if (!isGameOver) {
                update(deltaTime);
            }
            draw();
        }
    }

    private void update(double deltaTime) {
        // 1. Движение игрока
        float dx = joystick.getDirX();
        float dy = joystick.getDirY();
        playerX += dx * playerSpeed * deltaTime;
        playerY += dy * playerSpeed * deltaTime;

        // 2. Коллизии со стенами экрана
        if (playerX < 0) playerX = 0;
        if (playerX + playerSize > screenWidth) playerX = screenWidth - playerSize;
        if (playerY < 0) playerY = 0;
        if (playerY + playerSize > screenHeight) playerY = screenHeight - playerSize;

        // 3. Голод (падает со временем)
        hungerTimer += deltaTime;
        if (hungerTimer >= hungerTickTime) {
            hungerTimer -= hungerTickTime;
            currentHunger -= 1f;
        }

        // 4. Урон от голода (если голод <= 0)
        if (currentHunger <= 0) {
            currentHunger = 0;
            currentHp -= 2f * (float)deltaTime; // 2 HP в секунду
        }

        // 5. Проверка на смерть
        if (currentHp <= 0) {
            currentHp = 0;
            isGameOver = true;
        }

        // 6. Подбор еды (AABB коллизия)
        if (playerX < foodX + foodSize && playerX + playerSize > foodX &&
            playerY < foodY + foodSize && playerY + playerSize > foodY) {
            
            // Восстанавливаем голод, но не больше максимума
            currentHunger += 30f;
            if (currentHunger > maxHunger) currentHunger = maxHunger;
            
            // Спавним новую еду
            spawnFood();
        }
    }

    private void draw() {
        Canvas canvas = holder.lockCanvas();
        if (canvas != null) {
            // Фон
            canvas.drawColor(bgPaint.getColor());

            // Сетка
            int gridSize = 100;
            for (int x = 0; x < screenWidth; x += gridSize) canvas.drawLine(x, 0, x, screenHeight, gridPaint);
            for (int y = 0; y < screenHeight; y += gridSize) canvas.drawLine(0, y, screenWidth, y, gridPaint);

            // Еда
            canvas.drawRect(foodX, foodY, foodX + foodSize, foodY + foodSize, foodPaint);

            // Игрок
            canvas.drawRect(playerX, playerY, playerX + playerSize, playerY + playerSize, playerPaint);

            // Джойстик
            joystick.draw(canvas);

            // HUD (полоски сверху)
            drawHud(canvas);

            // Экран Game Over
            if (isGameOver) {
                drawGameOver(canvas);
            }

            holder.unlockCanvasAndPost(canvas);
        }
    }

    private void drawHud(Canvas canvas) {
        // Фон для HUD
        canvas.drawRect(0, 0, screenWidth, 120, hudBgPaint);

        float barWidth = screenWidth * 0.4f;
        float barHeight = 30f;
        float margin = 40f;

        // HP Bar
        float hpPercent = currentHp / maxHp;
        canvas.drawRect(margin, 30, margin + barWidth, 30 + barHeight, hudBgPaint); // фон
        canvas.drawRect(margin, 30, margin + (barWidth * hpPercent), 30 + barHeight, hpPaint); // заполнение
        canvas.drawText("HP", margin + barWidth / 2, 25, textPaint);

        // Hunger Bar
        float hungerPercent = currentHunger / maxHunger;
        float hungerX = screenWidth - margin - barWidth;
        canvas.drawRect(hungerX, 30, hungerX + barWidth, 30 + barHeight, hudBgPaint); // фон
        canvas.drawRect(hungerX, 30, hungerX + (barWidth * hungerPercent), 30 + barHeight, hungerPaint); // заполнение
        canvas.drawText("FOOD", hungerX + barWidth / 2, 25, textPaint);
    }

    private void drawGameOver(Canvas canvas) {
        // Затемняем экран
        Paint overlay = new Paint();
        overlay.setColor(Color.parseColor("#CC000000"));
        canvas.drawRect(0, 0, screenWidth, screenHeight, overlay);

        Paint gameOverText = new Paint();
        gameOverText.setColor(Color.RED);
        gameOverText.setTextSize(100f);
        gameOverText.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("GAME OVER", screenWidth / 2f, screenHeight / 2f - 100, gameOverText);

        Paint restartText = new Paint();
        restartText.setColor(Color.WHITE);
        restartText.setTextSize(60f);
        restartText.setTextAlign(Paint.Align.CENTER);
        
        // Кнопка "Заново"
        float btnX = screenWidth / 2f;
        float btnY = screenHeight / 2f + 150f;
        canvas.drawText("[ RESTART ]", btnX, btnY, restartText);
    }
            }

package com.dashpd.game;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.Random;

public class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

    private Thread gameThread;
    private boolean isRunning = false;
    private final SurfaceHolder holder;
    private final Random random = new Random();

    // Размеры и сетка
    private int screenWidth;
    private int screenHeight;
    private final int TILE_SIZE = 100;
    private int cols, rows;
    private int[][] map; // 0 - пусто, 1 - стена

    // Кисти
    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint();
    private final Paint wallPaint = new Paint();
    private final Paint playerPaint = new Paint();
    private final Paint playerRegenPaint = new Paint(); 
    private final Paint foodPaint = new Paint();
    private final Paint enemyPaint = new Paint();
    private final Paint hudBgPaint = new Paint();
    private final Paint hpPaint = new Paint();
    private final Paint hungerPaint = new Paint();
    private final Paint textPaint = new Paint();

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
    private final float hungerTickTime = 1.5f;

    // Механика восстановления
    private float regenTimer = 0f;
    private final float regenDuration = 5.0f; 
    private final float regenRate = 8f; 

    // Бой
    private int kills = 0;
    private long playerLastAttackTime = 0;
    private final long attackCooldown = 500;

    // Еда
    private float foodX, foodY;
    private final float foodSize = 60f;

    // Враги
    private List<Enemy> enemies = new ArrayList<>();
    private float enemySpawnTimer = 0f;
    private final float enemySpawnInterval = 4f;

    // Состояние игры
    private boolean isGameOver = false;
    private Joystick joystick;

    public GameView(Context context) {
        super(context);
        holder = getHolder();
        holder.addCallback(this);
        setFocusable(true);

        bgPaint.setColor(Color.parseColor("#1A1A1A"));
        gridPaint.setColor(Color.parseColor("#2A2A2A"));
        gridPaint.setStrokeWidth(1f);
        
        wallPaint.setColor(Color.parseColor("#4A4A4A"));
        playerPaint.setColor(Color.parseColor("#4CAF50"));
        
        playerRegenPaint.setColor(Color.parseColor("#B9F6CA")); 
        playerRegenPaint.setStyle(Paint.Style.STROKE);
        playerRegenPaint.setStrokeWidth(8f);

        foodPaint.setColor(Color.parseColor("#FF9800"));
        enemyPaint.setColor(Color.parseColor("#F44336"));
        
        hudBgPaint.setColor(Color.parseColor("#AA000000"));
        hpPaint.setColor(Color.parseColor("#F44336"));
        hungerPaint.setColor(Color.parseColor("#FFC107"));
        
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
        
        cols = screenWidth / TILE_SIZE + 1;
        rows = screenHeight / TILE_SIZE + 1;
        map = new int[rows][cols];

        resetGame();
        isRunning = true;
        gameThread = new Thread(this);
        gameThread.start();
    }

    private void resetGame() {
        generateMap();
        
        int startCol = cols / 2;
        int startRow = rows / 2;
        while (map[startRow][startCol] == 1) {
            startCol = random.nextInt(cols);
            startRow = random.nextInt(rows);
        }
        
        playerX = startCol * TILE_SIZE + (TILE_SIZE - playerSize) / 2f;
        playerY = startRow * TILE_SIZE + (TILE_SIZE - playerSize) / 2f;
        
        currentHp = maxHp;
        currentHunger = maxHunger;
        hungerTimer = 0f;
        regenTimer = 0f;
        kills = 0;
        enemySpawnTimer = 0f;
        enemies.clear();
        isGameOver = false;
        
        spawnFood();
    }

    private void generateMap() {
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                if (r == 0 || r == rows - 1 || c == 0 || c == cols - 1) {
                    map[r][c] = 1;
                } else {
                    map[r][c] = (random.nextFloat() < 0.18f) ? 1 : 0;
                }
            }
        }
    }

    private void spawnFood() {
        int c, r;
        do {
            c = 1 + random.nextInt(cols - 2);
            r = 1 + random.nextInt(rows - 2);
        } while (map[r][c] == 1);

        foodX = c * TILE_SIZE + (TILE_SIZE - foodSize) / 2f;
        foodY = r * TILE_SIZE + (TILE_SIZE - foodSize) / 2f;
    }

    private void spawnEnemy() {
        int c, r;
        float playerCenterX = playerX + playerSize / 2f;
        float playerCenterY = playerY + playerSize / 2f;
        
        do {
            c = 1 + random.nextInt(cols - 2);
            r = 1 + random.nextInt(rows - 2);
            float eX = c * TILE_SIZE + TILE_SIZE / 2f;
            float eY = r * TILE_SIZE + TILE_SIZE / 2f;
            if (map[r][c] == 0 && Math.hypot(eX - playerCenterX, eY - playerCenterY) >= 300f) {
                break;
            }
        } while (true);

        float eX = c * TILE_SIZE + (TILE_SIZE - 60f) / 2f;
        float eY = r * TILE_SIZE + (TILE_SIZE - 60f) / 2f;
        enemies.add(new Enemy(eX, eY, 60f, 50f, 150f));
    }

    private boolean isCollidingWithWall(float x, float y, float size) {
        int startCol = (int) (x / TILE_SIZE);
        int endCol = (int) ((x + size) / TILE_SIZE);
        int startRow = (int) (y / TILE_SIZE);
        int endRow = (int) ((y + size) / TILE_SIZE);

        if (startCol < 0 || endCol >= cols || startRow < 0 || endRow >= rows) return true;

        for (int r = startRow; r <= endRow; r++) {
            for (int c = startCol; c <= endCol; c++) {
                if (map[r][c] == 1) return true;
            }
        }
        return false;
    }

    // АЛГОРИТМ BFS ДЛЯ ПОИСКА ПУТИ
    private int[] getNextStep(int startR, int startC, int targetR, int targetC) {
        if (startR == targetR && startC == targetC) return null;
        if (startR < 0 || startR >= rows || startC < 0 || startC >= cols) return null;
        if (targetR < 0 || targetR >= rows || targetC < 0 || targetC >= cols) return null;
        if (map[startR][startC] == 1 || map[targetR][targetC] == 1) return null;

        boolean[][] visited = new boolean[rows][cols];
        int[][] parentR = new int[rows][cols];
        int[][] parentC = new int[rows][cols];
        
        Queue<int[]> queue = new LinkedList<>();
        queue.add(new int[]{startR, startC});
        visited[startR][startC] = true;
        
        int[] dr = {-1, 1, 0, 0};
        int[] dc = {0, 0, -1, 1};
        boolean found = false;
        
        while (!queue.isEmpty()) {
            int[] curr = queue.poll();
            int r = curr[0];
            int c = curr[1];
            
            if (r == targetR && c == targetC) {
                found = true;
                break;
            }
            
            for (int i = 0; i < 4; i++) {
                int nr = r + dr[i];
                int nc = c + dc[i];
                
                if (nr >= 0 && nr < rows && nc >= 0 && nc < cols && !visited[nr][nc] && map[nr][nc] == 0) {
                    visited[nr][nc] = true;
                    parentR[nr][nc] = r;
                    parentC[nr][nc] = c;
                    queue.add(new int[]{nr, nc});
                }
            }
        }
        
        if (!found) return null; // Путь не найден
        
        // Идем от цели обратно к старту, чтобы найти первый шаг
        int currR = targetR;
        int currC = targetC;
        while (true) {
            int pR = parentR[currR][currC];
            int pC = parentC[currR][currC];
            if (pR == startR && pC == startC) {
                return new int[]{currR, currC};
            }
            currR = pR;
            currC = pC;
        }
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
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                float btnX = screenWidth / 2f;
                float btnY = screenHeight / 2f + 150f;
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
        float dt = (float) deltaTime;

        // Движение игрока
        float dx = joystick.getDirX();
        float dy = joystick.getDirY();
        
        float nextX = playerX + dx * playerSpeed * dt;
        if (!isCollidingWithWall(nextX, playerY, playerSize)) playerX = nextX;
        
        float nextY = playerY + dy * playerSpeed * dt;
        if (!isCollidingWithWall(playerX, nextY, playerSize)) playerY = nextY;

        // Голод и Регенерация
        boolean isRegenerating = (regenTimer > 0 && currentHunger >= maxHunger);

        if (isRegenerating) {
            regenTimer -= dt;
            currentHp += regenRate * dt;
            if (currentHp > maxHp) currentHp = maxHp;
        } else {
            if (regenTimer > 0) regenTimer = 0; 
            hungerTimer += dt;
            if (hungerTimer >= hungerTickTime) {
                hungerTimer -= hungerTickTime;
                currentHunger -= 1f;
            }
        }

        if (currentHunger <= 0) {
            currentHunger = 0;
            currentHp -= 2f * dt;
        }

        // Спавн
        enemySpawnTimer += dt;
        if (enemySpawnTimer >= enemySpawnInterval && enemies.size() < 5) {
            enemySpawnTimer = 0f;
            spawnEnemy();
        }

        // Враги и бой
        long currentTime = System.currentTimeMillis();
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            
            // ОБНОВЛЕННЫЙ ИИ С PATHFINDING
            e.pathTimer += dt;
            if (e.pathTimer >= 0.3f) {
                e.pathTimer = 0f;
                int startC = (int)((e.x + e.size/2) / TILE_SIZE);
                int startR = (int)((e.y + e.size/2) / TILE_SIZE);
                int playerC = (int)((playerX + playerSize/2) / TILE_SIZE);
                int playerR = (int)((playerY + playerSize/2) / TILE_SIZE);
                
                int[] nextStep = getNextStep(startR, startC, playerR, playerC);
                if (nextStep != null) {
                    e.targetR = nextStep[0];
                    e.targetC = nextStep[1];
                } else {
                    e.targetR = -1; // Если пути нет (например, застряли)
                    e.targetC = -1;
                }
            }
            
            if (e.targetR != -1 && e.targetC != -1) {
                // Движение по найденному пути
                float targetX = e.targetC * TILE_SIZE + TILE_SIZE / 2f;
                float targetY = e.targetR * TILE_SIZE + TILE_SIZE / 2f;
                
                float eCenterX = e.x + e.size / 2f;
                float eCenterY = e.y + e.size / 2f;
                
                float dirX = targetX - eCenterX;
                float dirY = targetY - eCenterY;
                float dist = (float) Math.hypot(dirX, dirY);
                
                if (dist > 2f) {
                    float moveX = (dirX / dist) * e.speed * dt;
                    float moveY = (dirY / dist) * e.speed * dt;
                    
                    // Ограничитель, чтобы не проскочить центр клетки
                    if (Math.abs(moveX) > Math.abs(dirX)) moveX = dirX;
                    if (Math.abs(moveY) > Math.abs(dirY)) moveY = dirY;
                    
                    e.x += moveX;
                    e.y += moveY;
                }
            } else {
                // Запасной вариант (движение напрямую)
                float dirX = playerX - e.x;
                float dirY = playerY - e.y;
                float dist = (float) Math.hypot(dirX, dirY);
                
                if (dist > 0) {
                    float moveX = (dirX / dist) * e.speed * dt;
                    float moveY = (dirY / dist) * e.speed * dt;

                    if (!isCollidingWithWall(e.x + moveX, e.y, e.size)) e.x += moveX;
                    if (!isCollidingWithWall(e.x, e.y + moveY, e.size)) e.y += moveY;
                }
            }

            // Атака
            if (playerX < e.x + e.size && playerX + playerSize > e.x &&
                playerY < e.y + e.size && playerY + playerSize > e.y) {
                
                if (currentTime - playerLastAttackTime >= attackCooldown) {
                    playerLastAttackTime = currentTime;
                    e.hp -= 25f;
                    
                    if (e.hp <= 0) {
                        enemies.remove(i);
                        kills++;
                        continue;
                    }
                }
                
                if (currentTime - e.lastAttackTime >= 1000) {
                    e.lastAttackTime = currentTime;
                    currentHp -= 15f;
                }
            }
        }

        // Смерть
        if (currentHp <= 0) {
            currentHp = 0;
            isGameOver = true;
        }

        // Подбор еды
        if (playerX < foodX + foodSize && playerX + playerSize > foodX &&
            playerY < foodY + foodSize && playerY + playerSize > foodY) {
            
            currentHunger += 30f;
            if (currentHunger >= maxHunger) {
                currentHunger = maxHunger;
                regenTimer = regenDuration;
            }
            spawnFood();
        }
    }

    private void draw() {
        Canvas canvas = holder.lockCanvas();
        if (canvas != null) {
            canvas.drawColor(bgPaint.getColor());

            for (int x = 0; x < screenWidth; x += TILE_SIZE) canvas.drawLine(x, 0, x, screenHeight, gridPaint);
            for (int y = 0; y < screenHeight; y += TILE_SIZE) canvas.drawLine(0, y, screenWidth, y, gridPaint);

            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    if (map[r][c] == 1) {
                        canvas.drawRect(c * TILE_SIZE, r * TILE_SIZE, (c + 1) * TILE_SIZE, (r + 1) * TILE_SIZE, wallPaint);
                    }
                }
            }

            canvas.drawRect(foodX, foodY, foodX + foodSize, foodY + foodSize, foodPaint);

            for (Enemy e : enemies) {
                canvas.drawRect(e.x, e.y, e.x + e.size, e.y + e.size, enemyPaint);
            }

            canvas.drawRect(playerX, playerY, playerX + playerSize, playerY + playerSize, playerPaint);
            if (regenTimer > 0 && currentHunger >= maxHunger) {
                canvas.drawRect(playerX - 5, playerY - 5, playerX + playerSize + 5, playerY + playerSize + 5, playerRegenPaint);
            }

            joystick.draw(canvas);
            drawHud(canvas);
            if (isGameOver) drawGameOver(canvas);

            holder.unlockCanvasAndPost(canvas);
        }
    }

    private void drawHud(Canvas canvas) {
        canvas.drawRect(0, 0, screenWidth, 120, hudBgPaint);

        float barWidth = screenWidth * 0.35f;
        float barHeight = 30f;
        float margin = 20f;

        float hpPercent = currentHp / maxHp;
        canvas.drawRect(margin, 30, margin + barWidth, 30 + barHeight, hudBgPaint);
        
        Paint currentHpPaint = (regenTimer > 0 && currentHunger >= maxHunger) ? playerRegenPaint : hpPaint;
        if (regenTimer > 0 && currentHunger >= maxHunger) currentHpPaint.setStyle(Paint.Style.FILL);

        canvas.drawRect(margin, 30, margin + (barWidth * hpPercent), 30 + barHeight, currentHpPaint);
        
        textPaint.setTextSize(50f);
        canvas.drawText("HP", margin + barWidth / 2, 25, textPaint);

        float hungerPercent = currentHunger / maxHunger;
        float hungerX = screenWidth - margin - barWidth;
        canvas.drawRect(hungerX, 30, hungerX + barWidth, 30 + barHeight, hudBgPaint);
        canvas.drawRect(hungerX, 30, hungerX + (barWidth * hungerPercent), 30 + barHeight, hungerPaint);
        canvas.drawText("FOOD", hungerX + barWidth / 2, 25, textPaint);

        Paint killPaint = new Paint(textPaint);
        killPaint.setTextSize(60f);
        killPaint.setColor(Color.parseColor("#FF9800"));
        canvas.drawText("" + kills, screenWidth / 2f, 70, killPaint);
    }

    private void drawGameOver(Canvas canvas) {
        Paint overlay = new Paint();
        overlay.setColor(Color.parseColor("#CC000000"));
        canvas.drawRect(0, 0, screenWidth, screenHeight, overlay);

        Paint gameOverText = new Paint();
        gameOverText.setColor(Color.RED);
        gameOverText.setTextSize(100f);
        gameOverText.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("GAME OVER", screenWidth / 2f, screenHeight / 2f - 100, gameOverText);

        Paint scoreText = new Paint();
        scoreText.setColor(Color.WHITE);
        scoreText.setTextSize(60f);
        scoreText.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("Kills: " + kills, screenWidth / 2f, screenHeight / 2f, scoreText);

        Paint restartText = new Paint();
        restartText.setColor(Color.parseColor("#4CAF50"));
        restartText.setTextSize(70f);
        restartText.setTextAlign(Paint.Align.CENTER);
        
        float btnX = screenWidth / 2f;
        float btnY = screenHeight / 2f + 150f;
        canvas.drawText("[ RESTART ]", btnX, btnY, restartText);
    }

    private class Enemy {
        float x, y;
        float size;
        float hp;
        float speed;
        long lastAttackTime = 0;
        
        // Переменные для ИИ
        float pathTimer = 0f;
        int targetR = -1;
        int targetC = -1;

        Enemy(float x, float y, float size, float hp, float speed) {
            this.x = x;
            this.y = y;
            this.size = size;
            this.hp = hp;
            this.speed = speed;
        }
    }
                                                   }

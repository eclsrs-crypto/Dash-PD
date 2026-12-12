package com.dashpd.game;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.Random;

public class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

    private Thread gameThread;
    private boolean isRunning = false;
    private final SurfaceHolder holder;
    private final Random random = new Random();

    // Константы мира
    private final int TILE_SIZE = 120;
    private final int GRID_SIZE = 5; 
    private final int ROOM_TILES = 9; 
    private final int STEP = ROOM_TILES + 1; 
    
    private int screenWidth;
    private int screenHeight;
    
    // Мир и комнаты
    private int worldCols, worldRows;
    private int[][] worldMap; 
    private boolean[][] roomGrid; 
    private boolean[][] isDoorTile; // Где находятся двери
    private boolean[][] roomCleared; // Зачищена ли комната
    private boolean[][] roomLocked; // Заперта ли комната
    private int[][] roomEnemyCount; // Сколько врагов изначально в комнате
    
    private int currentRoomR = -1, currentRoomC = -1;
    private float cameraX, cameraY;

    // Кисти
    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint();
    private final Paint wallPaint = new Paint();
    private final Paint doorPaint = new Paint();
    private final Paint lockedDoorPaint = new Paint();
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
        doorPaint.setColor(Color.parseColor("#8B4513")); // Коричневая дверь
        lockedDoorPaint.setColor(Color.parseColor("#B71C1C")); // Красная запертая дверь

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
        
        resetGame();
        isRunning = true;
        gameThread = new Thread(this);
        gameThread.start();
    }

    private void resetGame() {
        generateDungeon();
        
        int startR = 2, startC = 2;
        playerX = (startC * STEP + 1 + ROOM_TILES / 2f) * TILE_SIZE;
        playerY = (startR * STEP + 1 + ROOM_TILES / 2f) * TILE_SIZE;
        
        currentRoomR = startR;
        currentRoomC = startC;
        
        currentHp = maxHp;
        currentHunger = maxHunger;
        hungerTimer = 0f;
        regenTimer = 0f;
        kills = 0;
        enemies.clear();
        isGameOver = false;
        
        spawnFood();
    }

    private void generateDungeon() {
        int targetRooms = 4 + random.nextInt(5); 
        roomGrid = new boolean[GRID_SIZE][GRID_SIZE];
        roomCleared = new boolean[GRID_SIZE][GRID_SIZE];
        roomLocked = new boolean[GRID_SIZE][GRID_SIZE];
        roomEnemyCount = new int[GRID_SIZE][GRID_SIZE];
        
        int startR = 2, startC = 2;
        roomGrid[startR][startC] = true;
        roomCleared[startR][startC] = true; // Стартовая комната всегда пуста
        
        Queue<int[]> q = new LinkedList<>();
        q.add(new int[]{startR, startC});
        int count = 1;
        
        int[][] dirs = {{0,1}, {0,-1}, {1,0}, {-1,0}};
        
        while (count < targetRooms && !q.isEmpty()) {
            int[] curr = q.poll();
            List<int[]> shuffledDirs = new ArrayList<>(Arrays.asList(dirs));
            Collections.shuffle(shuffledDirs, random);
            
            for (int[] d : shuffledDirs) {
                int nr = curr[0] + d[0];
                int nc = curr[1] + d[1];
                
                if (nr >= 0 && nr < GRID_SIZE && nc >= 0 && nc < GRID_SIZE && !roomGrid[nr][nc]) {
                    roomGrid[nr][nc] = true;
                    q.add(new int[]{nr, nc});
                    
                    // Задаем количество врагов (0-9) для новой комнаты
                    roomEnemyCount[nr][nc] = random.nextInt(10);
                    if (roomEnemyCount[nr][nc] == 0) roomCleared[nr][nc] = true; // Если 0 врагов, комната уже чиста
                    
                    count++;
                    if (count >= targetRooms) break;
                }
            }
        }
        
        worldCols = GRID_SIZE * STEP + 1;
        worldRows = GRID_SIZE * STEP + 1;
        worldMap = new int[worldRows][worldCols];
        isDoorTile = new boolean[worldRows][worldCols];
        
        for (int r = 0; r < worldRows; r++) {
            for (int c = 0; c < worldCols; c++) {
                worldMap[r][c] = 1;
            }
        }
        
        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                if (roomGrid[r][c]) {
                    int startTileR = r * STEP + 1;
                    int startTileC = c * STEP + 1;
                    
                    for (int tr = 0; tr < ROOM_TILES; tr++) {
                        for (int tc = 0; tc < ROOM_TILES; tc++) {
                            worldMap[startTileR + tr][startTileC + tc] = 0;
                        }
                    }
                    
                    int doorR = startTileR + ROOM_TILES / 2;
                    int doorC = startTileC + ROOM_TILES / 2;
                    
                    if (c + 1 < GRID_SIZE && roomGrid[r][c+1]) {
                        worldMap[doorR][startTileC + ROOM_TILES] = 0; 
                        isDoorTile[doorR][startTileC + ROOM_TILES] = true;
                    }
                    if (r + 1 < GRID_SIZE && roomGrid[r+1][c]) {
                        worldMap[startTileR + ROOM_TILES][doorC] = 0; 
                        isDoorTile[startTileR + ROOM_TILES][doorC] = true;
                    }
                    if (c - 1 >= 0 && roomGrid[r][c-1]) {
                        worldMap[doorR][startTileC - 1] = 0; 
                        isDoorTile[doorR][startTileC - 1] = true;
                    }
                    if (r - 1 >= 0 && roomGrid[r-1][c]) {
                        worldMap[startTileR - 1][doorC] = 0; 
                        isDoorTile[startTileR - 1][doorC] = true;
                    }
                }
            }
        }
    }

    private void spawnRoomEnemies(int roomR, int roomC, int count) {
        for (int i = 0; i < count; i++) {
            int tr, tc;
            while (true) {
                tr = roomR * STEP + 1 + random.nextInt(ROOM_TILES);
                tc = roomC * STEP + 1 + random.nextInt(ROOM_TILES);
                
                float eX = tc * TILE_SIZE + (TILE_SIZE - 60f) / 2f;
                float eY = tr * TILE_SIZE + (TILE_SIZE - 60f) / 2f;
                
                // Не спавним прямо на игроке (минимум 2 клетки)
                if (worldMap[tr][tc] == 0 && Math.hypot(eX - playerX, eY - playerY) > TILE_SIZE * 2) {
                    enemies.add(new Enemy(eX, eY, 60f, 50f, 150f));
                    break;
                }
            }
        }
    }

    private void spawnFood() {
        int c, r;
        while (true) {
            int roomC = random.nextInt(GRID_SIZE);
            int roomR = random.nextInt(GRID_SIZE);
            if (!roomGrid[roomR][roomC]) continue;
            
            c = roomC * STEP + 1 + random.nextInt(ROOM_TILES);
            r = roomR * STEP + 1 + random.nextInt(ROOM_TILES);
            
            if (worldMap[r][c] == 0 && !isDoorTile[r][c]) break;
        }
        foodX = c * TILE_SIZE + (TILE_SIZE - foodSize) / 2f;
        foodY = r * TILE_SIZE + (TILE_SIZE - foodSize) / 2f;
    }

    private boolean isCollidingWithWall(float x, float y, float size) {
        int startCol = (int) (x / TILE_SIZE);
        int endCol = (int) ((x + size) / TILE_SIZE);
        int startRow = (int) (y / TILE_SIZE);
        int endRow = (int) ((y + size) / TILE_SIZE);

        if (startCol < 0 || endCol >= worldCols || startRow < 0 || endRow >= worldRows) return true;

        for (int r = startRow; r <= endRow; r++) {
            for (int c = startCol; c <= endCol; c++) {
                if (worldMap[r][c] == 1) return true;
                
                // Если текущая комната заперта, двери становятся стенами
                if (isDoorTile[r][c] && currentRoomR != -1 && roomLocked[currentRoomR][currentRoomC]) {
                    return true;
                }
            }
        }
        return false;
    }

    private int[] getNextStep(int startR, int startC, int targetR, int targetC) {
        if (startR == targetR && startC == targetC) return null;
        if (startR < 0 || startR >= worldRows || startC < 0 || startC >= worldCols) return null;
        if (targetR < 0 || targetR >= worldRows || targetC < 0 || targetC >= worldCols) return null;
        if (worldMap[startR][startC] == 1 || worldMap[targetR][targetC] == 1) return null;

        boolean[][] visited = new boolean[worldRows][worldCols];
        int[][] parentR = new int[worldRows][worldCols];
        int[][] parentC = new int[worldRows][worldCols];
        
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
                
                // BFS тоже не должен ходить через закрытые двери
                boolean isLockedDoor = isDoorTile[nr][nc] && roomLocked[currentRoomR][currentRoomC];
                
                if (nr >= 0 && nr < worldRows && nc >= 0 && nc < worldCols 
                    && !visited[nr][nc] && worldMap[nr][nc] == 0 && !isLockedDoor) {
                    visited[nr][nc] = true;
                    parentR[nr][nc] = r;
                    parentC[nr][nc] = c;
                    queue.add(new int[]{nr, nc});
                }
            }
        }
        
        if (!found) return null; 
        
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

        // --- ЛОГИКА КОМНАТ ---
        int newRoomC = (int) ((playerX + playerSize / 2) / (TILE_SIZE * STEP));
        int newRoomR = (int) ((playerY + playerSize / 2) / (TILE_SIZE * STEP));

        // Игрок вошел в новую комнату
        if (newRoomR != currentRoomR || newRoomC != currentRoomC) {
            currentRoomR = newRoomR;
            currentRoomC = newRoomC;
            
            if (currentRoomR >= 0 && currentRoomR < GRID_SIZE && currentRoomC >= 0 && currentRoomC < GRID_SIZE) {
                if (roomGrid[currentRoomR][currentRoomC] && !roomCleared[currentRoomR][currentRoomC]) {
                    // Запираем комнату и спавним врагов
                    roomLocked[currentRoomR][currentRoomC] = true;
                    spawnRoomEnemies(currentRoomR, currentRoomC, roomEnemyCount[currentRoomR][currentRoomC]);
                }
            }
        }

        // Проверка на зачистку комнаты
        if (currentRoomR != -1 && roomLocked[currentRoomR][currentRoomC] && enemies.isEmpty()) {
            roomLocked[currentRoomR][currentRoomC] = false;
            roomCleared[currentRoomR][currentRoomC] = true;
        }
        // ---------------------

        // Камера
        cameraX = playerX + playerSize / 2f - screenWidth / 2f;
        cameraY = playerY + playerSize / 2f - screenHeight / 2f;
        
        if (cameraX < 0) cameraX = 0;
        if (cameraY < 0) cameraY = 0;
        float maxCamX = worldCols * TILE_SIZE - screenWidth;
        float maxCamY = worldRows * TILE_SIZE - screenHeight;
        if (cameraX > maxCamX) cameraX = maxCamX;
        if (cameraY > maxCamY) cameraY = maxCamY;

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

        // Враги
        long currentTime = System.currentTimeMillis();
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            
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
                    e.targetR = -1;
                    e.targetC = -1;
                }
            }
            
            if (e.targetR != -1 && e.targetC != -1) {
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
                    
                    if (Math.abs(moveX) > Math.abs(dirX)) moveX = dirX;
                    if (Math.abs(moveY) > Math.abs(dirY)) moveY = dirY;
                    
                    e.x += moveX;
                    e.y += moveY;
                }
            } else {
                // Запасной вариант (если пути нет, идем напрямую)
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
                
              

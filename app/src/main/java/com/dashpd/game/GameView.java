package com.dashpd.game;

// --- ИМПОРТЫ ---
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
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

    // --- СИСТЕМНЫЕ ПЕРЕМЕННЫЕ ---
    private Thread gameThread;
    private volatile boolean isRunning = false;
    private volatile boolean pendingReset = false;
    private final SurfaceHolder holder;
    private final Random random = new Random();

    // --- КОНСТАНТЫ МИРА ---
    private final int TILE_SIZE = 120; // Размер одного квадрата карты в пикселях
    private final int GRID_SIZE = 5;   // Сетка комнат 5x5
    private final int ROOM_TILES = 9;  // Размер комнаты 9x9 тайлов
    private final int STEP = ROOM_TILES + 1; // Шаг между комнатами (9 тайлов комнаты + 1 тайл стены/двери)

    private int screenWidth;
    private int screenHeight;

    // --- ПЕРЕМЕННЫЕ КАРТЫ И КОМНАТ ---
    private int worldCols, worldRows;
    private int[][] worldMap;            // 1 - стена, 0 - пол
    private boolean[][] roomGrid;        // true - здесь есть комната
    private boolean[][] isDoorTile;      // true - этот тайл является дверью
    private boolean[][] roomCleared;     // true - комната зачищена
    private boolean[][] roomLocked;      // true - двери комнаты заперты
    private int[][] roomEnemyCount;      // Сколько врагов заспавнить в комнате

    private int currentRoomR = -1, currentRoomC = -1; // В какой комнате сейчас игрок
    private float cameraX, cameraY;      // Позиция камеры

    // --- НАСТРОЙКИ ОТРИСОВКИ (КИСТИ) ---
    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint();
    private final Paint wallPaint = new Paint();
    private final Paint doorPaint = new Paint();
    private final Paint lockedDoorPaint = new Paint();
    private final Paint playerPaint = new Paint();
    private final Paint playerRegenOutlinePaint = new Paint();
    private final Paint hpRegenFillPaint = new Paint();
    private final Paint foodPaint = new Paint();
    private final Paint enemyPaint = new Paint();
    private final Paint hudBgPaint = new Paint();
    private final Paint hpPaint = new Paint();
    private final Paint hungerPaint = new Paint();
    private final Paint textPaint = new Paint();
    private final Paint killPaint = new Paint();
    private final Paint overlayPaint = new Paint();
    private final Paint gameOverTextPaint = new Paint();
    private final Paint scoreTextPaint = new Paint();
    private final Paint restartTextPaint = new Paint();

    // --- КИСТИ И ПРЯМОУГОЛЬНИКИ ДЛЯ ПАУЗЫ ---
    private final Paint pauseBtnPaint = new Paint();
    private final Paint pauseBtnBorderPaint = new Paint();
    private final Paint menuBoxPaint = new Paint();
    private final Paint menuItemPaint = new Paint();
    private final Paint menuTitlePaint = new Paint();
    private final Paint menuTextPaint = new Paint();

    private final RectF pauseBtnRect = new RectF();
    private final RectF menuPanelRect = new RectF();
    private final RectF resumeBtnRect = new RectF();
    private final RectF restartMenuBtnRect = new RectF();
    private final RectF exitBtnRect = new RectF();

    // --- ПЕРЕМЕННЫЕ ИГРОКА ---
    private float playerX = 0f;
    private float playerY = 0f;
    private final float playerSize = 80f;
    private final float playerSpeed = 300f;

    // --- ХАРАКТЕРИСТИКИ ВЫЖИВАНИЯ ---
    private final float maxHp = 100f;
    private float currentHp = 100f;
    private final float maxHunger = 100f;
    private float currentHunger = 100f;
    private float hungerTimer = 0f;
    private final float hungerTickTime = 1.5f; // Как часто падает голод

    // --- МЕХАНИКА ВОССТАНОВЛЕНИЯ ---
    private float regenTimer = 0f;
    private final float regenDuration = 5.0f;
    private final float regenRate = 8f;

    // --- БОЙ И ИГРОВОЙ ПРОЦЕСС ---
    private int kills = 0;
    private long playerLastAttackTime = 0;
    private final long attackCooldown = 500; // Задержка между ударами игрока

    // --- ЕДА ---
    private float foodX, foodY;
    private final float foodSize = 60f;

    // --- СПИСОК ВРАГОВ ---
    private final List<Enemy> enemies = new ArrayList<>();

    // --- СОСТОЯНИЕ ---
    private boolean isGameOver = false;
    private volatile boolean isPaused = false;
    private final Joystick joystick;

    // --- КОНСТРУКТОР ---
    public GameView(Context context) {
        super(context);
        holder = getHolder();
        holder.addCallback(this);
        setFocusable(true);

        // Настройка цветов
        bgPaint.setColor(Color.parseColor("#1A1A1A"));
        gridPaint.setColor(Color.parseColor("#2A2A2A"));
        gridPaint.setStrokeWidth(1f);

        wallPaint.setColor(Color.parseColor("#4A4A4A"));
        doorPaint.setColor(Color.parseColor("#8B4513"));       // Коричневая дверь
        lockedDoorPaint.setColor(Color.parseColor("#B71C1C")); // Красная запертая дверь

        playerPaint.setColor(Color.parseColor("#4CAF50"));

        playerRegenOutlinePaint.setColor(Color.parseColor("#B9F6CA"));
        playerRegenOutlinePaint.setStyle(Paint.Style.STROKE);
        playerRegenOutlinePaint.setStrokeWidth(8f);

        hpRegenFillPaint.setColor(Color.parseColor("#B9F6CA"));
        hpRegenFillPaint.setStyle(Paint.Style.FILL);

        foodPaint.setColor(Color.parseColor("#FF9800"));
        enemyPaint.setColor(Color.parseColor("#F44336"));

        hudBgPaint.setColor(Color.parseColor("#AA000000"));
        hpPaint.setColor(Color.parseColor("#F44336"));
        hungerPaint.setColor(Color.parseColor("#FFC107"));

        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(42f);
        textPaint.setTextAlign(Paint.Align.CENTER);

        killPaint.setColor(Color.parseColor("#FF9800"));
        killPaint.setTextSize(60f);
        killPaint.setTextAlign(Paint.Align.CENTER);

        overlayPaint.setColor(Color.parseColor("#CC000000"));

        gameOverTextPaint.setColor(Color.RED);
        gameOverTextPaint.setTextSize(100f);
        gameOverTextPaint.setTextAlign(Paint.Align.CENTER);

        scoreTextPaint.setColor(Color.WHITE);
        scoreTextPaint.setTextSize(60f);
        scoreTextPaint.setTextAlign(Paint.Align.CENTER);

        restartTextPaint.setColor(Color.parseColor("#4CAF50"));
        restartTextPaint.setTextSize(70f);
        restartTextPaint.setTextAlign(Paint.Align.CENTER);

        // Настройка цветов меню паузы
        pauseBtnPaint.setColor(Color.parseColor("#333333"));
        pauseBtnBorderPaint.setColor(Color.WHITE);
        pauseBtnBorderPaint.setStyle(Paint.Style.STROKE);
        pauseBtnBorderPaint.setStrokeWidth(3f);

        menuBoxPaint.setColor(Color.parseColor("#262626"));
        menuItemPaint.setColor(Color.parseColor("#3D3D3D"));

        menuTitlePaint.setColor(Color.WHITE);
        menuTitlePaint.setTextSize(70f);
        menuTitlePaint.setTextAlign(Paint.Align.CENTER);

        menuTextPaint.setColor(Color.WHITE);
        menuTextPaint.setTextSize(48f);
        menuTextPaint.setTextAlign(Paint.Align.CENTER);

        joystick = new Joystick();
    }

    // --- РАСЧЁТ КООРДИНАТ КНОПОК ИНТЕРФЕЙСА ---
    private void updateUiBounds() {
        // Кнопка паузы в верхнем левом углу
        pauseBtnRect.set(16f, 16f, 104f, 104f);

        // Центральное окно меню паузы
        float panelWidth = Math.min(screenWidth * 0.8f, 620f);
        float panelHeight = 520f;
        float left = (screenWidth - panelWidth) / 2f;
        float top = (screenHeight - panelHeight) / 2f;
        menuPanelRect.set(left, top, left + panelWidth, top + panelHeight);

        float btnMargin = 40f;
        float btnLeft = left + btnMargin;
        float btnRight = left + panelWidth - btnMargin;
        float btnHeight = 95f;
        float firstBtnTop = top + 135f;
        float gap = 25f;

        resumeBtnRect.set(btnLeft, firstBtnTop, btnRight, firstBtnTop + btnHeight);
        restartMenuBtnRect.set(btnLeft, firstBtnTop + btnHeight + gap, btnRight, firstBtnTop + 2 * btnHeight + gap);
        exitBtnRect.set(btnLeft, firstBtnTop + 2 * (btnHeight + gap), btnRight, firstBtnTop + 3 * btnHeight + 2 * gap);
    }

    // --- ВЫХОД ИЗ ИГРЫ ---
    private void exitGame() {
        isRunning = false;
        Context context = getContext();
        if (context instanceof Activity) {
            ((Activity) context).runOnUiThread(() -> ((Activity) context).finish());
        } else {
            System.exit(0);
        }
    }

    // --- ЖИЗНЕННЫЙ ЦИКЛ SURFACEVIEW ---
    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        screenWidth = getWidth();
        screenHeight = getHeight();
        joystick.setScreenHeight(screenHeight);
        updateUiBounds();

        resetGame();
        isRunning = true;
        gameThread = new Thread(this);
        gameThread.start();
    }

    // --- СБРОС ИГРЫ ---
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
        playerLastAttackTime = 0;
        enemies.clear();
        isGameOver = false;
        isPaused = false;
        pendingReset = false;

        spawnFood();
    }

    // --- ГЕНЕРАЦИЯ ПОДЗЕМЕЛЬЯ ---
    private void generateDungeon() {
        int targetRooms = 4 + random.nextInt(5); // От 4 до 8 комнат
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

        int[][] dirs = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};

        // Случайно разрастаем граф комнат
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

                    roomEnemyCount[nr][nc] = random.nextInt(10); // 0-9 врагов
                    if (roomEnemyCount[nr][nc] == 0) roomCleared[nr][nc] = true;

                    count++;
                    if (count >= targetRooms) break;
                }
            }
        }

        worldCols = GRID_SIZE * STEP + 1;
        worldRows = GRID_SIZE * STEP + 1;
        worldMap = new int[worldRows][worldCols];
        isDoorTile = new boolean[worldRows][worldCols];

        // Заполняем всё стенами
        for (int r = 0; r < worldRows; r++) {
            for (int c = 0; c < worldCols; c++) {
                worldMap[r][c] = 1;
            }
        }

        // Вырезаем комнаты и создаем двери
        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                if (roomGrid[r][c]) {
                    int startTileR = r * STEP + 1;
                    int startTileC = c * STEP + 1;

                    // Пол внутри комнаты
                    for (int tr = 0; tr < ROOM_TILES; tr++) {
                        for (int tc = 0; tc < ROOM_TILES; tc++) {
                            worldMap[startTileR + tr][startTileC + tc] = 0;
                        }
                    }

                    int doorR = startTileR + ROOM_TILES / 2;
                    int doorC = startTileC + ROOM_TILES / 2;

                    // Соединяем двери с соседними комнатами
                    if (c + 1 < GRID_SIZE && roomGrid[r][c + 1]) {
                        worldMap[doorR][startTileC + ROOM_TILES] = 0;
                        isDoorTile[doorR][startTileC + ROOM_TILES] = true;
                    }
                    if (r + 1 < GRID_SIZE && roomGrid[r + 1][c]) {
                        worldMap[startTileR + ROOM_TILES][doorC] = 0;
                        isDoorTile[startTileR + ROOM_TILES][doorC] = true;
                    }
                    if (c - 1 >= 0 && roomGrid[r][c - 1]) {
                        worldMap[doorR][startTileC - 1] = 0;
                        isDoorTile[doorR][startTileC - 1] = true;
                    }
                    if (r - 1 >= 0 && roomGrid[r - 1][c]) {
                        worldMap[startTileR - 1][doorC] = 0;
                        isDoorTile[startTileR - 1][doorC] = true;
                    }
                }
            }
        }
    }

    // --- СПАВН ВРАГОВ В КОМНАТЕ ---
    private void spawnRoomEnemies(int roomR, int roomC, int count) {
        for (int i = 0; i < count; i++) {
            int attempts = 0;
            while (attempts < 50) {
                attempts++;
                int tr = roomR * STEP + 1 + random.nextInt(ROOM_TILES);
                int tc = roomC * STEP + 1 + random.nextInt(ROOM_TILES);

                float eX = tc * TILE_SIZE + (TILE_SIZE - 60f) / 2f;
                float eY = tr * TILE_SIZE + (TILE_SIZE - 60f) / 2f;

                // Не спавним врага слишком близко к игроку
                if (worldMap[tr][tc] == 0 && Math.hypot(eX - playerX, eY - playerY) > TILE_SIZE * 2) {
                    enemies.add(new Enemy(eX, eY, 60f, 50f, 150f));
                    break;
                }
            }
        }
    }

    // --- СПАВН ЕДЫ ---
    private void spawnFood() {
        int c = 0, r = 0;
        int attempts = 0;
        while (attempts < 100) {
            attempts++;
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

    // --- КОЛЛИЗИИ СО СТЕНАМИ ---
    private boolean isCollidingWithWall(float x, float y, float size) {
        int startCol = (int) (x / TILE_SIZE);
        int endCol = (int) ((x + size) / TILE_SIZE);
        int startRow = (int) (y / TILE_SIZE);
        int endRow = (int) ((y + size) / TILE_SIZE);

        if (startCol < 0 || endCol >= worldCols || startRow < 0 || endRow >= worldRows) return true;

        boolean lockedInCurrentRoom = currentRoomR != -1 && currentRoomC != -1 && roomLocked[currentRoomR][currentRoomC];

        for (int r = startRow; r <= endRow; r++) {
            for (int c = startCol; c <= endCol; c++) {
                if (worldMap[r][c] == 1) return true;

                // Если дверь заперта, она работает как стена
                if (isDoorTile[r][c] && lockedInCurrentRoom) {
                    return true;
                }
            }
        }
        return false;
    }

    // --- АЛГОРИТМ BFS (ПОИСК ПУТИ ДЛЯ ВРАГОВ) ---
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
        boolean lockedInCurrentRoom = currentRoomR != -1 && currentRoomC != -1 && roomLocked[currentRoomR][currentRoomC];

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

                if (nr < 0 || nr >= worldRows || nc < 0 || nc >= worldCols) continue;

                // Враги не ищут путь через закрытые двери
                boolean isLockedDoor = isDoorTile[nr][nc] && lockedInCurrentRoom;

                if (!visited[nr][nc] && worldMap[nr][nc] == 0 && !isLockedDoor) {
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

    // --- ОБРАБОТКА ИЗМЕНЕНИЯ РАЗМЕРОВ ЭКРАНА ---
    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        screenWidth = width;
        screenHeight = height;
        joystick.setScreenHeight(screenHeight);
        updateUiBounds();
    }

    // --- УНИЧТОЖЕНИЕ ЭКРАНА (ПАУЗА) ---
    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        isRunning = false;
        try {
            if (gameThread != null) gameThread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // --- ВВОД (ТАЧИ) ---
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float touchX = event.getX();
        float touchY = event.getY();

        if (isGameOver) {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                float btnX = screenWidth / 2f;
                float btnY = screenHeight / 2f + 150f;
                if (Math.hypot(touchX - btnX, touchY - btnY) < 200) {
                    pendingReset = true;
                }
            }
            return true;
        }

        if (isPaused) {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                if (resumeBtnRect.contains(touchX, touchY)) {
                    isPaused = false;
                } else if (restartMenuBtnRect.contains(touchX, touchY)) {
                    pendingReset = true;
                } else if (exitBtnRect.contains(touchX, touchY)) {
                    exitGame();
                }
            }
            return true;
        }

        if (event.getAction() == MotionEvent.ACTION_DOWN && pauseBtnRect.contains(touchX, touchY)) {
            isPaused = true;
            // Сбрасываем джойстик, чтобы персонаж не продолжал идти после выхода из паузы
            MotionEvent cancelEvent = MotionEvent.obtain(event);
            cancelEvent.setAction(MotionEvent.ACTION_UP);
            joystick.onTouchEvent(cancelEvent);
            cancelEvent.recycle();
            return true;
        }

        joystick.onTouchEvent(event);
        return true;
    }

    // --- ИГРОВОЙ ЦИКЛ (ПОТОК) ---
    @Override
    public void run() {
        long lastTime = System.nanoTime();
        final double NS_PER_SECOND = 1_000_000_000.0;

        while (isRunning) {
            if (pendingReset) {
                resetGame();
                lastTime = System.nanoTime();
            }

            long now = System.nanoTime();
            double deltaTime = (now - lastTime) / NS_PER_SECOND;
            lastTime = now;
            if (deltaTime > 0.1) deltaTime = 0.1;

            if (!isGameOver && !isPaused) {
                update(deltaTime);
            }
            draw();
        }
    }

    // --- ГЛАВНАЯ ЛОГИКА ОБНОВЛЕНИЯ ---
    private void update(double deltaTime) {
        float dt = (float) deltaTime;

        // 1. Движение игрока
        float dx = joystick.getDirX();
        float dy = joystick.getDirY();

        float nextX = playerX + dx * playerSpeed * dt;
        if (!isCollidingWithWall(nextX, playerY, playerSize)) playerX = nextX;

        float nextY = playerY + dy * playerSpeed * dt;
        if (!isCollidingWithWall(playerX, nextY, playerSize)) playerY = nextY;

        // --- ФИКС ДВЕРЕЙ (ЛОГИКА КОМНАТ) ---
        int pCol = (int) ((playerX + playerSize / 2) / TILE_SIZE);
        int pRow = (int) ((playerY + playerSize / 2) / TILE_SIZE);

        int checkRoomC = -1;
        int checkRoomR = -1;

        // Ищем комнату, в которой находится центр игрока
        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                if (!roomGrid[r][c]) continue;
                int startTileR = r * STEP + 1;
                int startTileC = c * STEP + 1;
                if (pRow >= startTileR && pRow < startTileR + ROOM_TILES &&
                    pCol >= startTileC && pCol < startTileC + ROOM_TILES) {
                    checkRoomR = r;
                    checkRoomC = c;
                    break;
                }
            }
            if (checkRoomR != -1) break;
        }

        if (checkRoomR != -1 && checkRoomC != -1) {
            currentRoomR = checkRoomR;
            currentRoomC = checkRoomC;

            if (!roomCleared[currentRoomR][currentRoomC] && !roomLocked[currentRoomR][currentRoomC]) {
                // Проверяем, задевает ли наш квадрат (хитбокс) тайлы дверей
                boolean isOverlappingDoor = false;
                int startCol = (int) (playerX / TILE_SIZE);
                int endCol = (int) ((playerX + playerSize) / TILE_SIZE);
                int startRow = (int) (playerY / TILE_SIZE);
                int endRow = (int) ((playerY + playerSize) / TILE_SIZE);

                for (int r = startRow; r <= endRow; r++) {
                    for (int c = startCol; c <= endCol; c++) {
                        if (r >= 0 && r < worldRows && c >= 0 && c < worldCols && isDoorTile[r][c]) {
                            isOverlappingDoor = true;
                            break;
                        }
                    }
                    if (isOverlappingDoor) break;
                }

                // Запираем ТОЛЬКО когда игрок полностью зашел (не задевает двери)
                if (!isOverlappingDoor) {
                    roomLocked[currentRoomR][currentRoomC] = true;
                    spawnRoomEnemies(currentRoomR, currentRoomC, roomEnemyCount[currentRoomR][currentRoomC]);
                }
            }
        }

        // Проверка на зачистку комнаты
        if (currentRoomR >= 0 && currentRoomR < GRID_SIZE && currentRoomC >= 0 && currentRoomC < GRID_SIZE) {
            if (roomLocked[currentRoomR][currentRoomC] && enemies.isEmpty()) {
                roomLocked[currentRoomR][currentRoomC] = false;
                roomCleared[currentRoomR][currentRoomC] = true;
            }
        }

        // 2. Камера
        cameraX = playerX + playerSize / 2f - screenWidth / 2f;
        cameraY = playerY + playerSize / 2f - screenHeight / 2f;

        if (cameraX < 0) cameraX = 0;
        if (cameraY < 0) cameraY = 0;
        float maxCamX = Math.max(0f, worldCols * TILE_SIZE - screenWidth);
        float maxCamY = Math.max(0f, worldRows * TILE_SIZE - screenHeight);
        if (cameraX > maxCamX) cameraX = maxCamX;
        if (cameraY > maxCamY) cameraY = maxCamY;

        // 3. Голод и Регенерация
        boolean isRegenerating = (regenTimer > 0 && currentHunger >= maxHunger);

        if (isRegenerating) {
            regenTimer -= dt;
            currentHp = Math.min(maxHp, currentHp + regenRate * dt);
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

        // 4. ИИ Врагов и Бой
        long currentTime = System.currentTimeMillis();
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);

            e.pathTimer += dt;
            if (e.pathTimer >= 0.3f) {
                e.pathTimer = 0f;
                int startC = (int) ((e.x + e.size / 2) / TILE_SIZE);
                int startR = (int) ((e.y + e.size / 2) / TILE_SIZE);
                int playerC = (int) ((playerX + playerSize / 2) / TILE_SIZE);
                int playerR = (int) ((playerY + playerSize / 2) / TILE_SIZE);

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
                float targetX = e.targetC * TILE_SIZE + (TILE_SIZE - e.size) / 2f;
                float targetY = e.targetR * TILE_SIZE + (TILE_SIZE - e.size) / 2f;

                float dirX = targetX - e.x;
                float dirY = targetY - e.y;
                float dist = (float) Math.hypot(dirX, dirY);

                if (dist > 2f) {
                    float moveX = (dirX / dist) * e.speed * dt;
                    float moveY = (dirY / dist) * e.speed * dt;

                    if (Math.abs(moveX) > Math.abs(dirX)) moveX = dirX;
                    if (Math.abs(moveY) > Math.abs(dirY)) moveY = dirY;

                    if (!isCollidingWithWall(e.x + moveX, e.y, e.size)) e.x += moveX;
                    if (!isCollidingWithWall(e.x, e.y + moveY, e.size)) e.y += moveY;
                }
            } else {
                // Запасной вариант (напрямую)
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

            // Бой (AABB)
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

        // 5. Проверка смерти
        if (currentHp <= 0) {
            currentHp = 0;
            isGameOver = true;
        }

        // 6. Подбор еды
        if (playerX < foodX + foodSize && playerX + playerSize > foodX &&
            playerY < foodY + foodSize && playerY + playerSize > foodY) {

            currentHunger = Math.min(maxHunger, currentHunger + 30f);
            if (currentHunger >= maxHunger) {
                regenTimer = regenDuration;
            }
            spawnFood();
        }
    }

    // --- ОТРИСОВКА ---
    private void draw() {
        Canvas canvas = holder.lockCanvas();
        if (canvas != null) {
            try {
                canvas.drawColor(bgPaint.getColor());

                // Сетка
                float startX = -(cameraX % TILE_SIZE);
                for (float x = startX; x < screenWidth; x += TILE_SIZE) {
                    canvas.drawLine(x, 0, x, screenHeight, gridPaint);
                }
                float startY = -(cameraY % TILE_SIZE);
                for (float y = startY; y < screenHeight; y += TILE_SIZE) {
                    canvas.drawLine(0, y, screenWidth, y, gridPaint);
                }

                // Ограничение отрисовки (только то, что видно)
                int startCol = Math.max(0, (int) (cameraX / TILE_SIZE));
                int endCol = Math.min(worldCols - 1, (int) ((cameraX + screenWidth) / TILE_SIZE));
                int startRow = Math.max(0, (int) (cameraY / TILE_SIZE));
                int endRow = Math.min(worldRows - 1, (int) ((cameraY + screenHeight) / TILE_SIZE));

                boolean lockedInCurrentRoom = currentRoomR >= 0 && currentRoomR < GRID_SIZE
                        && currentRoomC >= 0 && currentRoomC < GRID_SIZE
                        && roomLocked[currentRoomR][currentRoomC];

                // Стены и Двери
                for (int r = startRow; r <= endRow; r++) {
                    for (int c = startCol; c <= endCol; c++) {
                        float drawX = c * TILE_SIZE - cameraX;
                        float drawY = r * TILE_SIZE - cameraY;

                        if (worldMap[r][c] == 1) {
                            canvas.drawRect(drawX, drawY, drawX + TILE_SIZE, drawY + TILE_SIZE, wallPaint);
                        } else if (isDoorTile[r][c]) {
                            canvas.drawRect(drawX, drawY, drawX + TILE_SIZE, drawY + TILE_SIZE,
                                    lockedInCurrentRoom ? lockedDoorPaint : doorPaint);
                        }
                    }
                }

                // Еда
                canvas.drawRect(foodX - cameraX, foodY - cameraY,
                        foodX + foodSize - cameraX, foodY + foodSize - cameraY, foodPaint);

                // Враги
                for (Enemy e : enemies) {
                    canvas.drawRect(e.x - cameraX, e.y - cameraY,
                            e.x + e.size - cameraX, e.y + e.size - cameraY, enemyPaint);
                }

                // Игрок
                canvas.drawRect(playerX - cameraX, playerY - cameraY,
                        playerX + playerSize - cameraX, playerY + playerSize - cameraY, playerPaint);

                // Аура лечения
                if (regenTimer > 0 && currentHunger >= maxHunger) {
                    canvas.drawRect(playerX - 5 - cameraX, playerY - 5 - cameraY,
                            playerX + playerSize + 5 - cameraX, playerY + playerSize + 5 - cameraY,
                            playerRegenOutlinePaint);
                }

                joystick.draw(canvas);
                drawHud(canvas);

                if (isPaused) {
                    drawPauseMenu(canvas);
                } else if (isGameOver) {
                    drawGameOver(canvas);
                }
            } finally {
                holder.unlockCanvasAndPost(canvas);
            }
        }
    }

    // --- ИНТЕРФЕЙС (HUD) ---
    private void drawHud(Canvas canvas) {
        canvas.drawRect(0, 0, screenWidth, 120, hudBgPaint);

        // Кнопка паузы в верхнем левом углу
        canvas.drawRoundRect(pauseBtnRect, 14f, 14f, pauseBtnPaint);
        canvas.drawRoundRect(pauseBtnRect, 14f, 14f, pauseBtnBorderPaint);

        // Иконка паузы (две вертикальные полоски "||")
        float cx = pauseBtnRect.centerX();
        float cy = pauseBtnRect.centerY();
        canvas.drawRect(cx - 16f, cy - 20f, cx - 5f, cy + 20f, textPaint);
        canvas.drawRect(cx + 5f, cy - 20f, cx + 16f, cy + 20f, textPaint);

        float barWidth = screenWidth * 0.30f;
        float barHeight = 28f;
        float margin = 20f;
        float hpStartX = pauseBtnRect.right + margin;

        // HP Bar (сдвинут правее кнопки паузы)
        float hpPercent = currentHp / maxHp;
        canvas.drawRect(hpStartX, 55, hpStartX + barWidth, 55 + barHeight, hudBgPaint);

        Paint currentHpPaint = (regenTimer > 0 && currentHunger >= maxHunger) ? hpRegenFillPaint : hpPaint;
        canvas.drawRect(hpStartX, 55, hpStartX + (barWidth * hpPercent), 55 + barHeight, currentHpPaint);
        canvas.drawText("HP", hpStartX + barWidth / 2f, 44, textPaint);

        // Food Bar
        float hungerPercent = currentHunger / maxHunger;
        float hungerX = screenWidth - margin - barWidth;
        canvas.drawRect(hungerX, 55, hungerX + barWidth, 55 + barHeight, hudBgPaint);
        canvas.drawRect(hungerX, 55, hungerX + (barWidth * hungerPercent), 55 + barHeight, hungerPaint);
        canvas.drawText("FOOD", hungerX + barWidth / 2f, 44, textPaint);

        // Kills
        canvas.drawText("" + kills, screenWidth / 2f, 75, killPaint);
    }

    // --- МЕНЮ ПАУЗЫ ---
    private void drawPauseMenu(Canvas canvas) {
        canvas.drawRect(0, 0, screenWidth, screenHeight, overlayPaint);

        // Окно меню
        canvas.drawRoundRect(menuPanelRect, 24f, 24f, menuBoxPaint);
        canvas.drawRoundRect(menuPanelRect, 24f, 24f, pauseBtnBorderPaint);

        canvas.drawText("ПАУЗА", menuPanelRect.centerX(), menuPanelRect.top + 85f, menuTitlePaint);

        drawMenuButton(canvas, resumeBtnRect, "Продолжить");
        drawMenuButton(canvas, restartMenuBtnRect, "Начать заново");
        drawMenuButton(canvas, exitBtnRect, "Выйти из игры");
    }

    private void drawMenuButton(Canvas canvas, RectF rect, String label) {
        canvas.drawRoundRect(rect, 16f, 16f, menuItemPaint);
        canvas.drawRoundRect(rect, 16f, 16f, pauseBtnBorderPaint);
        float textY = rect.centerY() - (menuTextPaint.descent() + menuTextPaint.ascent()) / 2f;
        canvas.drawText(label, rect.centerX(), textY, menuTextPaint);
    }

    // --- ЭКРАН СМЕРТИ ---
    private void drawGameOver(Canvas canvas) {
        canvas.drawRect(0, 0, screenWidth, screenHeight, overlayPaint);
        canvas.drawText("GAME OVER", screenWidth / 2f, screenHeight / 2f - 100, gameOverTextPaint);
        canvas.drawText("Kills: " + kills, screenWidth / 2f, screenHeight / 2f, scoreTextPaint);

        float btnX = screenWidth / 2f;
        float btnY = screenHeight / 2f + 150f;
        canvas.drawText("[ RESTART ]", btnX, btnY, restartTextPaint);
    }

    // --- КЛАСС ВРАГА ---
    private static class Enemy {
        float x, y;
        float size;
        float hp;
        float speed;
        long lastAttackTime = 0;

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

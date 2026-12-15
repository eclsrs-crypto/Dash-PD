package com.dashpd.game;

// --- ИМПОРТЫ ---
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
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

    // --- КОНСТАНТЫ МИРА (ФОРМАТ SHATTERED PIXEL DUNGEON) ---
    private static final int TILE_SIZE = 120;   // Размер одного тайла в пикселях
    private final int WORLD_COLS = 56;   // Общая ширина этажа в тайлах
    private final int WORLD_ROWS = 56;   // Общая высота этажа в тайлах

    private int screenWidth;
    private int screenHeight;

    // --- ПЕРЕМЕННЫЕ КАРТЫ, КОМНАТ И КОРИДОРОВ ---
    private int worldCols = WORLD_COLS;
    private int worldRows = WORLD_ROWS;
    private int[][] worldMap;            // 1 - стена, 0 - пол комнаты, 2 - пол коридора
    private int[][] roomIdMap;           // -1 - стена/коридор, >= 0 - индекс комнаты в списке rooms
    private boolean[][] isDoorTile;      // true - этот тайл является дверью
    private final List<Room> rooms = new ArrayList<>();
    private int currentFloor = 1;
    private int[] stairsUpTile = null;
    private int[] stairsDownTile = null;
    private float floorTransitionCooldown = 0f;
    private float stairLockedBannerCooldown = 0f;

    private static class FloorState {
        final int floorNumber;
        final int[][] worldMap;
        final int[][] roomIdMap;
        final boolean[][] isDoorTile;
        final List<Room> rooms;
        final int[] stairsUpTile;
        final int[] stairsDownTile;
        final List<Enemy> enemies;
        final List<float[]> foodItems;
        final List<LootDrop> lootDrops;
        final List<Projectile> projectiles;

        FloorState(int floorNumber, int[][] worldMap, int[][] roomIdMap, boolean[][] isDoorTile,
                   List<Room> rooms, int[] stairsUpTile, int[] stairsDownTile,
                   List<Enemy> enemies, List<float[]> foodItems, List<LootDrop> lootDrops,
                   List<Projectile> projectiles) {
            this.floorNumber = floorNumber;
            this.worldMap = worldMap;
            this.roomIdMap = roomIdMap;
            this.isDoorTile = isDoorTile;
            this.rooms = rooms;
            this.stairsUpTile = stairsUpTile;
            this.stairsDownTile = stairsDownTile;
            this.enemies = enemies;
            this.foodItems = foodItems;
            this.lootDrops = lootDrops;
            this.projectiles = projectiles;
        }
    }

    private final java.util.Map<Integer, FloorState> floorStates = new java.util.HashMap<>();

    private int currentRoomIndex = -1;   // Индекс комнаты, в которой сейчас находится игрок (-1 если в коридоре)
    private float cameraX, cameraY;      // Позиция камеры
    private float cameraZoom = 1.0f;     // Текущий масштаб камеры (1.0f = 100%)
    private float minCameraZoom = 0.40f; // Лимит отдаления
    private float maxCameraZoom = 1.20f; // Лимит приближения
    private ScaleGestureDetector scaleGestureDetector;
    private boolean isPinchZooming = false;

    // --- КЛАСС КОМНАТЫ (РАЗНЫЕ РАЗМЕРЫ И ФОРМЫ) ---
    private enum RoomShape {
        RECTANGLE,      // Обычная прямоугольная комната
        PILLARS,        // Зал с колоннами внутри
        CROSS,          // Крестообразная комната (со срезанными углами)
        L_SHAPE         // Г-образная комната
    }

    private static class Room {
        final int id;
        final int left, top, right, bottom; // Координаты пола (включительно)
        final RoomShape shape;
        boolean cleared = false;
        boolean locked = false;
        boolean visited = false;
        int enemyCount = 0;

        Room(int id, int left, int top, int right, int bottom, RoomShape shape) {
            this.id = id;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.shape = shape;
        }

        int width() {
            return right - left + 1;
        }

        int height() {
            return bottom - top + 1;
        }

        int centerC() {
            return (left + right) / 2;
        }

        int centerR() {
            return (top + bottom) / 2;
        }

        boolean intersectsWithMargin(Room other, int margin) {
            return !(this.right + margin < other.left
                    || this.left - margin > other.right
                    || this.bottom + margin < other.top
                    || this.top - margin > other.bottom);
        }
    }

    // --- НАСТРОЙКИ ОТРИСОВКИ (КИСТИ) ---
    private final Paint bgPaint = new Paint();
    private final Paint corridorFloorPaint = new Paint();
    private final Paint roomFloorPaint = new Paint();
    private final Paint gridPaint = new Paint();
    private final Paint wallPaint = new Paint();
    private final Paint doorPaint = new Paint();
    private final Paint lockedDoorPaint = new Paint();
    private final Paint playerPaint = new Paint();
    private final Paint playerDashPaint = new Paint();
    private final Paint playerRegenOutlinePaint = new Paint();
    private final Paint hpRegenFillPaint = new Paint();
    private final Paint foodPaint = new Paint();
    private final Paint lootDropPaint = new Paint();
    private final Paint projectilePaint = new Paint();
    private final Paint enemyPaint = new Paint();
    private final Paint enemyHpBgPaint = new Paint();
    private final Paint enemyHpFillPaint = new Paint();
    private final Paint enemyProjectilePaint = new Paint();
    private final Paint hudBgPaint = new Paint();
    private final Paint hpPaint = new Paint();
    private final Paint hungerPaint = new Paint();
    private final Paint textPaint = new Paint();
    private final Paint leftTextPaint = new Paint();
    private final Paint smallTextPaint = new Paint();
    private final Paint killPaint = new Paint();
    private final Paint overlayPaint = new Paint();
    private final Paint gameOverTextPaint = new Paint();
    private final Paint scoreTextPaint = new Paint();
    private final Paint restartTextPaint = new Paint();

    // --- КИСТИ ДЛЯ ГРАФИЧЕСКИХ ИКОНОК ПРЕДМЕТОВ ---
    private final Paint iconFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconDetailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path iconPath = new Path();
    private final RectF iconRect = new RectF();

    // --- КИСТИ И ПРЯМОУГОЛЬНИКИ ДЛЯ ПАУЗЫ ---
    private final Paint pauseBtnPaint = new Paint();
    private final Paint pauseBtnBorderPaint = new Paint();
    private final Paint menuBoxPaint = new Paint();
    private final Paint menuItemPaint = new Paint();
    private final Paint activeTabPaint = new Paint();
    private final Paint slotBgPaint = new Paint();
    private final Paint selectedSlotBorderPaint = new Paint();
    private final Paint dashReadyPaint = new Paint();
    private final Paint dashCooldownPaint = new Paint();
    private final Paint menuTitlePaint = new Paint();
    private final Paint menuTextPaint = new Paint();

    private final RectF pauseBtnRect = new RectF();
    private final RectF menuPanelRect = new RectF();
    private final RectF resumeBtnRect = new RectF();
    private final RectF restartMenuBtnRect = new RectF();
    private final RectF exitBtnRect = new RectF();

    // --- ХОТ-БАР, РЫВОК И ОКНО ПЕРСОНАЖА ---
    private static final int HOTBAR_SLOTS = 4;
    private static final int BACKPACK_SLOTS = 12;

    private final RectF[] hotbarRects = new RectF[HOTBAR_SLOTS];
    private final RectF bagBtnRect = new RectF();
    private final RectF dashBtnRect = new RectF();

    private final RectF charModalRect = new RectF();
    private final RectF tabInvRect = new RectF();
    private final RectF tabHeroRect = new RectF();
    private final RectF closeModalBtnRect = new RectF();
    private final RectF[] backpackSlotRects = new RectF[BACKPACK_SLOTS];
    private final RectF meleeEquipRect = new RectF();
    private final RectF rangedEquipRect = new RectF();
    private final RectF actionPrimaryBtnRect = new RectF();
    private final RectF actionHotbarBtnRect = new RectF();
    private final RectF actionDropBtnRect = new RectF();

    private volatile boolean isCharWindowOpen = false;
    private int activeCharTab = 0; // 0 = Инвентарь, 1 = Герой и перки
    private int selectedBackpackIndex = 0;

    // --- МУЛЬТИТАЧ ДЛЯ ОДНОВРЕМЕННОГО ДВИЖЕНИЯ И НАЖАТИЯ КНОПОК ---
    private int joystickPointerId = MotionEvent.INVALID_POINTER_ID;

    // --- ПРЕДМЕТЫ, ЭКИПИРОВКА И ПЕРКИ ---
    private enum ItemType {
        MELEE_WEAPON,
        RANGED_WEAPON,
        CONSUMABLE,
        PERK_SCROLL
    }

    private enum PerkType {
        MIGHT("Сила +3", "+3 к базовому урону атак"),
        AGILITY("Ловкость +25", "+25 к скорости передвижения"),
        VITALITY("Живучесть +25 HP", "+25 к макс. HP и лечение на 25"),
        SWIFT_DASH("Быстрый рывок", "-25% перезарядки рывка"),
        SHOCK_DASH("Ударный рывок", "Рывок наносит 20 урона врагам на пути");

        final String title;
        final String desc;

        PerkType(String title, String desc) {
            this.title = title;
            this.desc = desc;
        }
    }

    private static class GameItem {
        final String name;
        final String shortLabel;
        final ItemType type;
        final int color;
        final float power;         // Урон для оружия или восстановление для расходника
        final long cooldownMs;     // Кулдаун атаки в мс для оружия
        final float range;         // Дальность для дальнего боя
        final PerkType perk;       // Перк для свитка

        GameItem(String name, String shortLabel, ItemType type, int color,
                 float power, long cooldownMs, float range, PerkType perk) {
            this.name = name;
            this.shortLabel = shortLabel;
            this.type = type;
            this.color = color;
            this.power = power;
            this.cooldownMs = cooldownMs;
            this.range = range;
            this.perk = perk;
        }
    }

    private static class LootDrop {
        final float x, y, size;
        final GameItem item;

        LootDrop(float x, float y, float size, GameItem item) {
            this.x = x;
            this.y = y;
            this.size = size;
            this.item = item;
        }
    }

    private static class Projectile {
        float x, y, vx, vy, radius, damage, life;
        final boolean fromEnemy;

        Projectile(float x, float y, float vx, float vy, float radius, float damage, float life) {
            this(x, y, vx, vy, radius, damage, life, false);
        }

        Projectile(float x, float y, float vx, float vy, float radius, float damage, float life, boolean fromEnemy) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.radius = radius;
            this.damage = damage;
            this.life = life;
            this.fromEnemy = fromEnemy;
        }
    }

    private final List<GameItem> backpack = new ArrayList<>();
    private final GameItem[] hotbar = new GameItem[HOTBAR_SLOTS];
    private final List<PerkType> unlockedPerks = new ArrayList<>();
    private final List<LootDrop> lootDrops = new ArrayList<>();
    private final List<Projectile> projectiles = new ArrayList<>();

    private GameItem equippedMelee;
    private GameItem equippedRanged;

    // Базовые характеристики героя
    private int baseStrength = 0;      // Сила (бонус к урону)
    private int baseAgility = 0;       // Ловкость (бонус к скорости)
    private int baseVitality = 0;      // Живучесть (бонус к maxHp)
    private int baseSwiftness = 0;     // Сноровка (снижение перезарядки в %)

    private String statusBannerText = "";
    private float statusBannerTimer = 0f;

    // --- ПЕРЕМЕННЫЕ ИГРОКА ---
    private float playerX = 0f;
    private float playerY = 0f;
    private final float playerSize = 80f;
    private final float basePlayerSpeed = 300f;
    private float facingX = 1f;
    private float facingY = 0f;

    // --- РЫВОК (DASH) ---
    private float dashCooldownTimer = 0f;
    private final float baseDashCooldown = 2.0f;
    private float dashActiveTimer = 0f;
    private final float dashDuration = 0.16f;
    private float dashDirX = 1f;
    private float dashDirY = 0f;
    private final float dashSpeed = 1250f;
    private final List<Enemy> dashedHitEnemies = new ArrayList<>();

    // --- ХАРАКТЕРИСТИКИ ВЫЖИВАНИЯ ---
    private final float baseMaxHp = 100f;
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
    private long playerLastMeleeTime = 0;
    private long playerLastRangedTime = 0;

    // --- ЕДА ---
    private final List<float[]> foodItems = new ArrayList<>();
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

        for (int i = 0; i < HOTBAR_SLOTS; i++) {
            hotbarRects[i] = new RectF();
        }
        for (int i = 0; i < BACKPACK_SLOTS; i++) {
            backpackSlotRects[i] = new RectF();
        }

        // Настройка цветов
        bgPaint.setColor(Color.parseColor("#141414"));
        corridorFloorPaint.setColor(Color.parseColor("#232323"));
        roomFloorPaint.setColor(Color.parseColor("#282828"));
        gridPaint.setColor(Color.parseColor("#323232"));
        gridPaint.setStrokeWidth(1.5f);

        wallPaint.setColor(Color.parseColor("#4A4A4A"));
        doorPaint.setColor(Color.parseColor("#8B4513"));       // Коричневая дверь
        lockedDoorPaint.setColor(Color.parseColor("#B71C1C")); // Красная запертая дверь

        playerPaint.setColor(Color.parseColor("#4CAF50"));
        playerDashPaint.setColor(Color.parseColor("#80D8FF"));

        playerRegenOutlinePaint.setColor(Color.parseColor("#B9F6CA"));
        playerRegenOutlinePaint.setStyle(Paint.Style.STROKE);
        playerRegenOutlinePaint.setStrokeWidth(8f);

        hpRegenFillPaint.setColor(Color.parseColor("#B9F6CA"));
        hpRegenFillPaint.setStyle(Paint.Style.FILL);

        foodPaint.setColor(Color.parseColor("#FF9800"));
        lootDropPaint.setColor(Color.parseColor("#FFD54F"));
        projectilePaint.setColor(Color.parseColor("#64B5F6"));
        enemyPaint.setColor(Color.parseColor("#F44336"));
        enemyHpBgPaint.setColor(Color.parseColor("#AA1A1A1A"));
        enemyHpFillPaint.setColor(Color.parseColor("#FF5252"));
        enemyProjectilePaint.setColor(Color.parseColor("#FF7043"));

        hudBgPaint.setColor(Color.parseColor("#AA000000"));
        hpPaint.setColor(Color.parseColor("#F44336"));
        hungerPaint.setColor(Color.parseColor("#FFC107"));

        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(42f);
        textPaint.setTextAlign(Paint.Align.CENTER);

        leftTextPaint.setColor(Color.WHITE);
        leftTextPaint.setTextSize(34f);
        leftTextPaint.setTextAlign(Paint.Align.LEFT);

        smallTextPaint.setColor(Color.LTGRAY);
        smallTextPaint.setTextSize(28f);
        smallTextPaint.setTextAlign(Paint.Align.LEFT);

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

        // Кисти графических иконок
        iconFillPaint.setStyle(Paint.Style.FILL);
        iconStrokePaint.setStyle(Paint.Style.STROKE);
        iconStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        iconStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        iconDetailPaint.setStyle(Paint.Style.FILL);

        // Настройка цветов меню, хот-бара и окна персонажа
        pauseBtnPaint.setColor(Color.parseColor("#333333"));
        pauseBtnBorderPaint.setColor(Color.WHITE);
        pauseBtnBorderPaint.setStyle(Paint.Style.STROKE);
        pauseBtnBorderPaint.setStrokeWidth(3f);

        menuBoxPaint.setColor(Color.parseColor("#262626"));
        menuItemPaint.setColor(Color.parseColor("#3D3D3D"));
        activeTabPaint.setColor(Color.parseColor("#2E7D32"));
        slotBgPaint.setColor(Color.parseColor("#1F1F1F"));

        selectedSlotBorderPaint.setColor(Color.parseColor("#FFD54F"));
        selectedSlotBorderPaint.setStyle(Paint.Style.STROKE);
        selectedSlotBorderPaint.setStrokeWidth(4f);

        dashReadyPaint.setColor(Color.parseColor("#0288D1"));
        dashCooldownPaint.setColor(Color.parseColor("#37474F"));

        menuTitlePaint.setColor(Color.WHITE);
        menuTitlePaint.setTextSize(64f);
        menuTitlePaint.setTextAlign(Paint.Align.CENTER);

        menuTextPaint.setColor(Color.WHITE);
        menuTextPaint.setTextSize(42f);
        menuTextPaint.setTextAlign(Paint.Align.CENTER);

        joystick = new Joystick();
        scaleGestureDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector detector) {
                isPinchZooming = true;
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                factor = Math.max(0.40f, Math.min(1.20f, factor));
                float nextZoom = cameraZoom * factor;
                cameraZoom = Math.max(minCameraZoom, Math.min(maxCameraZoom, nextZoom));
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector detector) {
                isPinchZooming = false;
            }
        });
        scaleGestureDetector.setQuickScaleEnabled(false);
    }

    // --- РАСЧЁТ КООРДИНАТ КНОПОК ИНТЕРФЕЙСА ---
    private void updateUiBounds() {
        // Кнопка паузы в верхнем левом углу
        pauseBtnRect.set(16f, 16f, 104f, 104f);

        // Хот-бар в нижней части экрана (сдвинут правее зоны джойстика)
        float slotSize = Math.min(104f, screenWidth * 0.095f);
        float gap = 12f;
        float totalHotbarWidth = HOTBAR_SLOTS * slotSize + (HOTBAR_SLOTS - 1) * gap;
        float hotbarLeft = Math.max(260f, (screenWidth - totalHotbarWidth) / 2f);
        if (hotbarLeft + totalHotbarWidth + slotSize + gap > screenWidth - 16f) {
            hotbarLeft = Math.max(16f, screenWidth - totalHotbarWidth - slotSize - gap - 16f);
        }
        float bottomMargin = 20f;
        float hotbarTop = screenHeight - bottomMargin - slotSize;

        for (int i = 0; i < HOTBAR_SLOTS; i++) {
            float l = hotbarLeft + i * (slotSize + gap);
            hotbarRects[i].set(l, hotbarTop, l + slotSize, hotbarTop + slotSize);
        }

        // Кнопка «Сумка» справа от хот-бара
        float bagLeft = hotbarLeft + totalHotbarWidth + gap;
        bagBtnRect.set(bagLeft, hotbarTop, bagLeft + slotSize, hotbarTop + slotSize);

        // Кнопка «Рывок» в правом нижнем углу над кнопкой сумки
        float dashSize = Math.min(124f, screenWidth * 0.11f);
        float dashLeft = screenWidth - dashSize - 24f;
        float dashTop = hotbarTop - dashSize - 20f;
        dashBtnRect.set(dashLeft, dashTop, dashLeft + dashSize, dashTop + dashSize);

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
        float menuGap = 25f;

        resumeBtnRect.set(btnLeft, firstBtnTop, btnRight, firstBtnTop + btnHeight);
        restartMenuBtnRect.set(btnLeft, firstBtnTop + btnHeight + menuGap, btnRight, firstBtnTop + 2 * btnHeight + menuGap);
        exitBtnRect.set(btnLeft, firstBtnTop + 2 * (btnHeight + menuGap), btnRight, firstBtnTop + 3 * btnHeight + 2 * menuGap);

        // Окно персонажа (Инвентарь / Герой)
        float modalW = Math.min(screenWidth * 0.92f, 960f);
        float modalH = Math.min(screenHeight * 0.84f, 760f);
        float mLeft = (screenWidth - modalW) / 2f;
        float mTop = (screenHeight - modalH) / 2f;
        charModalRect.set(mLeft, mTop, mLeft + modalW, mTop + modalH);

        float tabW = (modalW - 140f) / 2f;
        tabInvRect.set(mLeft + 24f, mTop + 18f, mLeft + 24f + tabW, mTop + 86f);
        tabHeroRect.set(mLeft + 36f + tabW, mTop + 18f, mLeft + 36f + 2 * tabW, mTop + 86f);
        closeModalBtnRect.set(mLeft + modalW - 96f, mTop + 18f, mLeft + modalW - 24f, mTop + 86f);

        // Левая колонка: слоты экипировки + сетка рюкзака 4x3
        float eqW = Math.min(260f, modalW * 0.30f);
        float eqLeft = mLeft + 24f;
        float eqTop = mTop + 112f;
        meleeEquipRect.set(eqLeft, eqTop + 36f, eqLeft + eqW, eqTop + 116f);
        rangedEquipRect.set(eqLeft, eqTop + 162f, eqLeft + eqW, eqTop + 242f);

        float gridLeft = eqLeft + eqW + 24f;
        float gridTop = mTop + 112f;
        float gridAreaW = Math.max(240f, modalW - (gridLeft - mLeft) - 300f);
        float cellGap = 10f;
        float cellSize = Math.min(92f, (gridAreaW - 3 * cellGap) / 4f);

        for (int i = 0; i < BACKPACK_SLOTS; i++) {
            int col = i % 4;
            int row = i / 4;
            float sl = gridLeft + col * (cellSize + cellGap);
            float st = gridTop + row * (cellSize + cellGap);
            backpackSlotRects[i].set(sl, st, sl + cellSize, st + cellSize);
        }

        // Правая панель действий над выбранным предметом
        float infoLeft = gridLeft + 4 * cellSize + 3 * cellGap + 20f;
        float infoRight = mLeft + modalW - 24f;
        if (infoRight - infoLeft < 180f) {
            infoLeft = gridLeft;
            float actTop = gridTop + 3 * (cellSize + cellGap) + 16f;
            float actW = (infoRight - infoLeft - 20f) / 3f;
            actionPrimaryBtnRect.set(infoLeft, actTop, infoLeft + actW, actTop + 72f);
            actionHotbarBtnRect.set(infoLeft + actW + 10f, actTop, infoLeft + 2 * actW + 10f, actTop + 72f);
            actionDropBtnRect.set(infoLeft + 2 * (actW + 10f), actTop, infoLeft + 3 * actW + 20f, actTop + 72f);
        } else {
            float actTop = mTop + modalH - 270f;
            actionPrimaryBtnRect.set(infoLeft, actTop, infoRight, actTop + 70f);
            actionHotbarBtnRect.set(infoLeft, actTop + 84f, infoRight, actTop + 154f);
            actionDropBtnRect.set(infoLeft, actTop + 168f, infoRight, actTop + 238f);
        }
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

    // --- РАСЧЁТ ИТОГОВЫХ ХАРАКТЕРИСТИК ---
    private float getMaxHp() {
        return baseMaxHp + baseVitality * 10f;
    }

    private float getPlayerSpeed() {
        return Math.max(120f, basePlayerSpeed + baseAgility * 8f);
    }

    private float getCooldownMultiplier() {
        float reduction = Math.min(0.60f, baseSwiftness * 0.03f);
        return 1f - reduction;
    }

    private float getDashCooldown() {
        float cd = baseDashCooldown * getCooldownMultiplier();
        if (unlockedPerks.contains(PerkType.SWIFT_DASH)) {
            cd *= 0.75f;
        }
        return Math.max(0.4f, cd);
    }

    private float getMeleeDamage() {
        float weaponDmg = (equippedMelee != null) ? equippedMelee.power : 25f;
        return weaponDmg + baseStrength * 3f;
    }

    private long getMeleeCooldownMs() {
        long baseCd = (equippedMelee != null) ? equippedMelee.cooldownMs : 500L;
        return Math.max(150L, (long) (baseCd * getCooldownMultiplier()));
    }

    private float getRangedDamage() {
        if (equippedRanged == null) return 0f;
        return equippedRanged.power + baseStrength * 2f;
    }

    private long getRangedCooldownMs() {
        if (equippedRanged == null) return 800L;
        return Math.max(200L, (long) (equippedRanged.cooldownMs * getCooldownMultiplier()));
    }

    private void showBanner(String message) {
        statusBannerText = message;
        statusBannerTimer = 2.2f;
    }

    // --- СТАРТОВЫЙ ИНВЕНТАРЬ И ЛУТ ---
    private void initStartingGear() {
        backpack.clear();
        unlockedPerks.clear();
        lootDrops.clear();
        projectiles.clear();
        for (int i = 0; i < HOTBAR_SLOTS; i++) {
            hotbar[i] = null;
        }

        equippedMelee = new GameItem("Ржавый кинжал", "Кинж", ItemType.MELEE_WEAPON,
                Color.parseColor("#90A4AE"), 22f, 420L, 0f, null);
        equippedRanged = null;

        GameItem starterPotion = new GameItem("Зелье здоровья", "HP+40", ItemType.CONSUMABLE,
                Color.parseColor("#E53935"), 40f, 0L, 0f, null);
        GameItem starterRation = new GameItem("Сухарь", "Еда+35", ItemType.CONSUMABLE,
                Color.parseColor("#FFB300"), 35f, 0L, 0f, null);

        backpack.add(starterPotion);
        backpack.add(starterRation);
        hotbar[0] = starterPotion;
        hotbar[1] = starterRation;
        selectedBackpackIndex = 0;
    }

    private GameItem generateRandomLoot() {
        int roll = random.nextInt(100);
        if (roll < 30) {
            int w = random.nextInt(3);
            if (w == 0) {
                return new GameItem("Быстрый клинок", "Клин", ItemType.MELEE_WEAPON,
                        Color.parseColor("#4FC3F7"), 24f, 340L, 0f, null);
            } else if (w == 1) {
                return new GameItem("Стальной меч", "Меч", ItemType.MELEE_WEAPON,
                        Color.parseColor("#E0E0E0"), 34f, 520L, 0f, null);
            } else {
                return new GameItem("Тяжёлый молот", "Молот", ItemType.MELEE_WEAPON,
                        Color.parseColor("#FF8A65"), 50f, 780L, 0f, null);
            }
        } else if (roll < 55) {
            if (random.nextBoolean()) {
                return new GameItem("Короткий лук", "Лук", ItemType.RANGED_WEAPON,
                        Color.parseColor("#A5D6A7"), 22f, 650L, TILE_SIZE * 5.5f, null);
            } else {
                return new GameItem("Арбалет", "Арб", ItemType.RANGED_WEAPON,
                        Color.parseColor("#CE93D8"), 36f, 950L, TILE_SIZE * 6.5f, null);
            }
        } else if (roll < 80) {
            PerkType[] perks = PerkType.values();
            PerkType picked = perks[random.nextInt(perks.length)];
            return new GameItem("Свиток: " + picked.title, "Перк", ItemType.PERK_SCROLL,
                    Color.parseColor("#FFD54F"), 0f, 0L, 0f, picked);
        } else {
            if (random.nextBoolean()) {
                return new GameItem("Зелье лечения", "HP+45", ItemType.CONSUMABLE,
                        Color.parseColor("#EF5350"), 45f, 0L, 0f, null);
            } else {
                return new GameItem("Сытный паёк", "Еда+40", ItemType.CONSUMABLE,
                        Color.parseColor("#FFA726"), 40f, 0L, 0f, null);
            }
        }
    }

    private void spawnRoomLoot(Room room) {
        int[] tile = findRandomFloorTileInRoom(room);
        float dropX = tile[1] * TILE_SIZE + (TILE_SIZE - 60f) / 2f;
        float dropY = tile[0] * TILE_SIZE + (TILE_SIZE - 60f) / 2f;
        lootDrops.add(new LootDrop(dropX, dropY, 60f, generateRandomLoot()));
        showBanner("Комната зачищена! Появился лут");
    }

    private void populateCorridorsAndDeadEnds() {
        int[][] dirs = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        List<int[]> deadEnds = new ArrayList<>();
        List<int[]> corridorTiles = new ArrayList<>();

        for (int r = 1; r < worldRows - 1; r++) {
            for (int c = 1; c < worldCols - 1; c++) {
                if (worldMap[r][c] != 2 || isDoorTile[r][c]) continue;
                int openNeighbors = 0;
                if (worldMap[r - 1][c] != 1) openNeighbors++;
                if (worldMap[r + 1][c] != 1) openNeighbors++;
                if (worldMap[r][c - 1] != 1) openNeighbors++;
                if (worldMap[r][c + 1] != 1) openNeighbors++;

                corridorTiles.add(new int[]{r, c});
                if (openNeighbors == 1) {
                    deadEnds.add(new int[]{r, c});
                }
            }
        }

        // Лут в коридорах и тупиках появляется редко (35% шанс за забег) и строго не более 1 штуки за раз
        if (random.nextInt(100) < 35) {
            List<int[]> lootCandidates = new ArrayList<>();
            for (int[] de : deadEnds) {
                if (Math.hypot(de[1] * TILE_SIZE - playerX, de[0] * TILE_SIZE - playerY) >= TILE_SIZE * 4f) {
                    lootCandidates.add(de);
                }
            }
            if (lootCandidates.isEmpty()) {
                for (int[] ct : corridorTiles) {
                    if (Math.hypot(ct[1] * TILE_SIZE - playerX, ct[0] * TILE_SIZE - playerY) >= TILE_SIZE * 4f) {
                        lootCandidates.add(ct);
                    }
                }
            }
            if (!lootCandidates.isEmpty()) {
                int[] chosen = lootCandidates.get(random.nextInt(lootCandidates.size()));
                float lx = chosen[1] * TILE_SIZE + (TILE_SIZE - 56f) / 2f;
                float ly = chosen[0] * TILE_SIZE + (TILE_SIZE - 56f) / 2f;
                lootDrops.add(new LootDrop(lx, ly, 56f, generateRandomLoot()));
            }
        }

        // Редкая еда в коридорах вдали от старта
        Collections.shuffle(corridorTiles, random);
        int placedCorridorFood = 0;
        for (int[] ct : corridorTiles) {
            if (placedCorridorFood >= 2) break;
            if (Math.hypot(ct[1] * TILE_SIZE - playerX, ct[0] * TILE_SIZE - playerY) < TILE_SIZE * 4f) continue;

            if (random.nextInt(100) < 5) {
                float fx = ct[1] * TILE_SIZE + (TILE_SIZE - foodSize) / 2f;
                float fy = ct[0] * TILE_SIZE + (TILE_SIZE - foodSize) / 2f;
                foodItems.add(new float[]{fx, fy});
                placedCorridorFood++;
            }
        }

        // Небольшие патрули в коридорах вдали от стартовой комнаты
        int patrolSpawned = 0;
        for (int[] ct : corridorTiles) {
            if (patrolSpawned >= 4) break;
            int r = ct[0];
            int c = ct[1];
            int openAdj = 0;
            for (int[] d : dirs) {
                if (worldMap[r + d[0]][c + d[1]] != 1) openAdj++;
            }
            if (openAdj >= 2 && Math.hypot(c * TILE_SIZE - playerX, r * TILE_SIZE - playerY) > TILE_SIZE * 7f
                    && random.nextInt(100) < 12) {
                float centerX = c * TILE_SIZE + TILE_SIZE / 2f;
                float centerY = r * TILE_SIZE + TILE_SIZE / 2f;
                float hpScale = 1f + (currentFloor - 1) * 0.15f;
                enemies.add(createEnemy(pickEnemyTypeForDungeon(true), centerX, centerY, -1, hpScale));
                patrolSpawned++;
            }
        }
    }

    private boolean addItemToBackpack(GameItem item) {
        if (backpack.size() >= BACKPACK_SLOTS) {
            showBanner("Рюкзак полон!");
            return false;
        }
        backpack.add(item);
        if (item.type == ItemType.CONSUMABLE) {
            for (int i = 0; i < HOTBAR_SLOTS; i++) {
                if (hotbar[i] == null) {
                    hotbar[i] = item;
                    break;
                }
            }
        }
        return true;
    }

    private void applyPerk(PerkType perk) {
        if (!unlockedPerks.contains(perk)) {
            unlockedPerks.add(perk);
        }
        switch (perk) {
            case MIGHT:
                baseStrength += 1;
                break;
            case AGILITY:
                baseAgility += 1;
                break;
            case VITALITY:
                baseVitality += 1;
                currentHp = Math.min(getMaxHp(), currentHp + 25f);
                break;
            case SWIFT_DASH:
                baseSwiftness += 1;
                break;
            case SHOCK_DASH:
                break;
        }
        showBanner("Перк получен: " + perk.title);
    }

    private boolean isFoodConsumable(GameItem item) {
        return item != null && item.type == ItemType.CONSUMABLE
                && (item.name.contains("Еда") || item.name.contains("паёк") || item.name.contains("Сухарь"));
    }

    private void useItem(GameItem item, boolean fromBackpack) {
        if (item == null) return;

        if (item.type == ItemType.MELEE_WEAPON) {
            GameItem prev = equippedMelee;
            equippedMelee = item;
            if (fromBackpack) {
                backpack.remove(item);
                if (prev != null && backpack.size() < BACKPACK_SLOTS) {
                    backpack.add(prev);
                }
            }
            showBanner("Надето: " + item.name);
        } else if (item.type == ItemType.RANGED_WEAPON) {
            GameItem prev = equippedRanged;
            equippedRanged = item;
            if (fromBackpack) {
                backpack.remove(item);
                if (prev != null && backpack.size() < BACKPACK_SLOTS) {
                    backpack.add(prev);
                }
            }
            showBanner("Надето: " + item.name);
        } else if (item.type == ItemType.CONSUMABLE) {
            if (isFoodConsumable(item)) {
                currentHunger = Math.min(maxHunger, currentHunger + item.power);
                if (currentHunger >= maxHunger) {
                    regenTimer = regenDuration;
                }
                showBanner("Сытость +" + (int) item.power);
            } else {
                currentHp = Math.min(getMaxHp(), currentHp + item.power);
                showBanner("Здоровье +" + (int) item.power);
            }
            removeItemEverywhere(item);
        } else if (item.type == ItemType.PERK_SCROLL && item.perk != null) {
            applyPerk(item.perk);
            removeItemEverywhere(item);
        }
    }

    private void removeItemEverywhere(GameItem item) {
        backpack.remove(item);
        for (int i = 0; i < HOTBAR_SLOTS; i++) {
            if (hotbar[i] == item) {
                hotbar[i] = null;
            }
        }
        if (selectedBackpackIndex >= backpack.size()) {
            selectedBackpackIndex = Math.max(0, backpack.size() - 1);
        }
    }

    private void triggerDash() {
        if (dashCooldownTimer > 0f || dashActiveTimer > 0f) return;

        float dx = joystick.getDirX();
        float dy = joystick.getDirY();
        if (Math.hypot(dx, dy) > 0.1f) {
            float len = (float) Math.hypot(dx, dy);
            dashDirX = dx / len;
            dashDirY = dy / len;
        } else {
            dashDirX = facingX;
            dashDirY = facingY;
        }

        dashActiveTimer = dashDuration;
        dashCooldownTimer = getDashCooldown();
        dashedHitEnemies.clear();
    }

    private void tryRangedAttack(long currentTime) {
        if (equippedRanged == null || enemies.isEmpty()) return;
        if (currentTime - playerLastRangedTime < getRangedCooldownMs()) return;

        Enemy nearest = null;
        float bestDist = equippedRanged.range;
        float px = playerX + playerSize / 2f;
        float py = playerY + playerSize / 2f;

        for (Enemy e : enemies) {
            float ex = e.x + e.size / 2f;
            float ey = e.y + e.size / 2f;
            float d = (float) Math.hypot(ex - px, ey - py);
            if (d <= bestDist) {
                bestDist = d;
                nearest = e;
            }
        }

        if (nearest != null) {
            playerLastRangedTime = currentTime;
            float ex = nearest.x + nearest.size / 2f;
            float ey = nearest.y + nearest.size / 2f;
            float dx = ex - px;
            float dy = ey - py;
            float len = Math.max(1f, (float) Math.hypot(dx, dy));
            float projSpeed = 760f;
            projectiles.add(new Projectile(px, py, (dx / len) * projSpeed, (dy / len) * projSpeed,
                    12f, getRangedDamage(), 1.2f));
        }
    }

    // --- СБРОС ИГРЫ ---
    private void resetGame() {
        generateDungeon();

        Room startRoom = rooms.get(0);
        int[] startTile = findRandomFloorTileInRoom(startRoom);
        playerX = startTile[1] * TILE_SIZE + (TILE_SIZE - playerSize) / 2f;
        playerY = startTile[0] * TILE_SIZE + (TILE_SIZE - playerSize) / 2f;
        facingX = 1f;
        facingY = 0f;

        currentRoomIndex = startRoom.id;
        startRoom.visited = true;

        enemies.clear();
        foodItems.clear();
        initStartingGear();
        populateCorridorsAndDeadEnds();

        currentHp = getMaxHp();
        currentHunger = maxHunger;
        hungerTimer = 0f;
        regenTimer = 0f;
        dashCooldownTimer = 0f;
        dashActiveTimer = 0f;
        statusBannerTimer = 0f;
        kills = 0;
        playerLastMeleeTime = 0;
        playerLastRangedTime = 0;
        isGameOver = false;
        isPaused = false;
        isCharWindowOpen = false;
        isPinchZooming = false;
        cameraZoom = 1.0f;
        minCameraZoom = 0.40f;
        maxCameraZoom = 1.20f;
        joystickPointerId = MotionEvent.INVALID_POINTER_ID;
        pendingReset = false;

        floorStates.clear();
        currentFloor = 1;
        floorTransitionCooldown = 0f;
        stairLockedBannerCooldown = 0f;
        placeFloorStairs();
        saveCurrentFloorState();
        spawnInitialFood();
    }

    private void saveCurrentFloorState() {
        if (worldMap == null) return;
        FloorState state = new FloorState(
                currentFloor,
                worldMap,
                roomIdMap,
                isDoorTile,
                new ArrayList<>(rooms),
                stairsUpTile != null ? new int[]{stairsUpTile[0], stairsUpTile[1]} : null,
                stairsDownTile != null ? new int[]{stairsDownTile[0], stairsDownTile[1]} : null,
                new ArrayList<>(enemies),
                new ArrayList<>(foodItems),
                new ArrayList<>(lootDrops),
                new ArrayList<>(projectiles)
        );
        floorStates.put(currentFloor, state);
    }

    private void restoreFloorState(FloorState state) {
        this.currentFloor = state.floorNumber;
        this.worldCols = state.worldMap[0].length;
        this.worldRows = state.worldMap.length;
        this.worldMap = state.worldMap;
        this.roomIdMap = state.roomIdMap;
        this.isDoorTile = state.isDoorTile;
        this.rooms.clear();
        this.rooms.addAll(state.rooms);
        this.stairsUpTile = state.stairsUpTile != null ? new int[]{state.stairsUpTile[0], state.stairsUpTile[1]} : null;
        this.stairsDownTile = state.stairsDownTile != null ? new int[]{state.stairsDownTile[0], state.stairsDownTile[1]} : null;
        this.enemies.clear();
        this.enemies.addAll(state.enemies);
        this.foodItems.clear();
        this.foodItems.addAll(state.foodItems);
        this.lootDrops.clear();
        this.lootDrops.addAll(state.lootDrops);
        this.projectiles.clear();
        this.projectiles.addAll(state.projectiles);
    }

    private int[] findRoomFloorTile(Room room, int[] forbiddenTile) {
        List<int[]> candidates = new ArrayList<>();
        for (int r = room.top; r <= room.bottom; r++) {
            for (int c = room.left; c <= room.right; c++) {
                if (worldMap[r][c] == 0 && roomIdMap[r][c] == room.id && !isDoorTile[r][c]) {
                    if (forbiddenTile != null && forbiddenTile[0] == r && forbiddenTile[1] == c) continue;
                    candidates.add(new int[]{r, c});
                }
            }
        }
        if (!candidates.isEmpty()) {
            return candidates.get(random.nextInt(candidates.size()));
        }
        return new int[]{room.centerR(), room.centerC()};
    }

    private void placeFloorStairs() {
        stairsUpTile = null;
        stairsDownTile = null;
        if (rooms.isEmpty()) return;

        Room upRoom = rooms.get(0);
        upRoom.cleared = true;
        upRoom.locked = false;
        upRoom.enemyCount = 0;

        Room downRoom = null;
        if (rooms.size() >= 2) {
            // Выбираем комнату для спуска, отличную от комнаты подъёма (и по возможности не стартовую)
            List<Room> candidates = new ArrayList<>();
            for (int i = 1; i < rooms.size(); i++) {
                if (rooms.get(i).id != upRoom.id) {
                    candidates.add(rooms.get(i));
                }
            }
            if (!candidates.isEmpty()) {
                // Предпочитаем более дальнюю комнату
                candidates.sort((a, b) -> {
                    int da = Math.abs(a.centerC() - upRoom.centerC()) + Math.abs(a.centerR() - upRoom.centerR());
                    int db = Math.abs(b.centerC() - upRoom.centerC()) + Math.abs(b.centerR() - upRoom.centerR());
                    return Integer.compare(db, da);
                });
                int topPool = Math.min(3, candidates.size());
                downRoom = candidates.get(random.nextInt(topPool));
            }
        }

        if (downRoom == null && rooms.size() >= 2) {
            for (Room rm : rooms) {
                if (rm.id != upRoom.id) {
                    downRoom = rm;
                    break;
                }
            }
        }

        stairsUpTile = findRoomFloorTile(upRoom, null);
        if (downRoom != null && downRoom.id != upRoom.id) {
            stairsDownTile = findRoomFloorTile(downRoom, stairsUpTile);
        } else {
            // Если по какой-то причине комната всего одна, ищем любой свободный тайл в другой комнате (невозможный случай при size>=2)
            stairsDownTile = null;
        }
    }

    private boolean isStairTileLocked(int[] stairTile) {
        if (stairTile == null) return false;
        int sr = stairTile[0];
        int sc = stairTile[1];
        if (sr < 0 || sr >= worldRows || sc < 0 || sc >= worldCols) return false;
        int rId = roomIdMap[sr][sc];
        if (rId < 0 || rId >= rooms.size()) return true; // Лестницы только в комнатах
        Room rm = rooms.get(rId);
        return rm.locked || (!rm.cleared && hasLivingEnemiesInRoom(rm.id));
    }

    private void placePlayerNearTile(int[] tile) {
        if (tile == null) return;
        int tr = tile[0];
        int tc = tile[1];
        int[][] offsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}, {0, 0}};
        for (int[] off : offsets) {
            int nr = tr + off[0];
            int nc = tc + off[1];
            if (nr >= 0 && nr < worldRows && nc >= 0 && nc < worldCols
                    && worldMap[nr][nc] != 1 && !isDoorTile[nr][nc]) {
                float candX = nc * TILE_SIZE + (TILE_SIZE - playerSize) / 2f;
                float candY = nr * TILE_SIZE + (TILE_SIZE - playerSize) / 2f;
                if (!isCollidingWithWall(candX, candY, playerSize)) {
                    playerX = candX;
                    playerY = candY;
                    return;
                }
            }
        }
        playerX = tc * TILE_SIZE + (TILE_SIZE - playerSize) / 2f;
        playerY = tr * TILE_SIZE + (TILE_SIZE - playerSize) / 2f;
    }

    private void enterFloor(int targetFloor, boolean fromDownStairs) {
        saveCurrentFloorState();
        projectiles.clear();
        dashActiveTimer = 0f;
        currentFloor = targetFloor;

        FloorState existing = floorStates.get(currentFloor);
        if (existing != null) {
            restoreFloorState(existing);
            for (Room rm : rooms) {
                if (rm.locked && !hasLivingEnemiesInRoom(rm.id)) {
                    rm.locked = false;
                    rm.cleared = true;
                }
            }
        } else {
            generateDungeon();
            int floorBonusEnemies = Math.min(3, (currentFloor - 1) / 2);
            for (Room rm : rooms) {
                if (rm.id != 0) {
                    rm.enemyCount += floorBonusEnemies;
                }
            }
            placeFloorStairs();

            Room startRoom = rooms.get(0);
            int[] startTile = findRandomFloorTileInRoom(startRoom);
            playerX = startTile[1] * TILE_SIZE + (TILE_SIZE - playerSize) / 2f;
            playerY = startTile[0] * TILE_SIZE + (TILE_SIZE - playerSize) / 2f;

            enemies.clear();
            foodItems.clear();
            populateCorridorsAndDeadEnds();
            spawnInitialFood();
        }

        if (fromDownStairs && stairsUpTile != null) {
            placePlayerNearTile(stairsUpTile);
            int rId = roomIdMap[stairsUpTile[0]][stairsUpTile[1]];
            currentRoomIndex = rId;
            if (rId >= 0 && rId < rooms.size()) rooms.get(rId).visited = true;
            showBanner("Этаж " + currentFloor);
        } else if (!fromDownStairs && stairsDownTile != null) {
            placePlayerNearTile(stairsDownTile);
            int rId = roomIdMap[stairsDownTile[0]][stairsDownTile[1]];
            currentRoomIndex = rId;
            if (rId >= 0 && rId < rooms.size()) rooms.get(rId).visited = true;
            showBanner("Этаж " + currentFloor);
        }

        floorTransitionCooldown = 0.8f;
        saveCurrentFloorState();
    }

    private void checkStairTransitions(float dt) {
        if (floorTransitionCooldown > 0f) {
            floorTransitionCooldown = Math.max(0f, floorTransitionCooldown - dt);
        }
        if (stairLockedBannerCooldown > 0f) {
            stairLockedBannerCooldown = Math.max(0f, stairLockedBannerCooldown - dt);
        }
        if (floorTransitionCooldown > 0f) return;

        float pCenterX = playerX + playerSize / 2f;
        float pCenterY = playerY + playerSize / 2f;
        int pCol = (int) (pCenterX / TILE_SIZE);
        int pRow = (int) (pCenterY / TILE_SIZE);

        if (stairsDownTile != null && pRow == stairsDownTile[0] && pCol == stairsDownTile[1]) {
            if (isStairTileLocked(stairsDownTile)) {
                if (stairLockedBannerCooldown <= 0f) {
                    showBanner("Спуск заперт! Зачистите комнату от врагов");
                    stairLockedBannerCooldown = 1.4f;
                }
                return;
            }
            enterFloor(currentFloor + 1, true);
            return;
        }

        if (stairsUpTile != null && pRow == stairsUpTile[0] && pCol == stairsUpTile[1]) {
            if (isStairTileLocked(stairsUpTile)) {
                if (stairLockedBannerCooldown <= 0f) {
                    showBanner("Подъём заперт! Зачистите комнату от врагов");
                    stairLockedBannerCooldown = 1.4f;
                }
                return;
            }
            if (currentFloor > 1) {
                enterFloor(currentFloor - 1, false);
            } else if (stairLockedBannerCooldown <= 0f) {
                showBanner("Выход на поверхность (Этаж 1)");
                stairLockedBannerCooldown = 1.4f;
            }
        }
    }

    // --- ГЕНЕРАЦИЯ ПОДЗЕМЕЛЬЯ В СТИЛЕ SHATTERED PIXEL DUNGEON ---
    private void generateDungeon() {
        worldCols = WORLD_COLS;
        worldRows = WORLD_ROWS;
        worldMap = new int[worldRows][worldCols];
        roomIdMap = new int[worldRows][worldCols];
        isDoorTile = new boolean[worldRows][worldCols];
        rooms.clear();

        for (int r = 0; r < worldRows; r++) {
            Arrays.fill(worldMap[r], 1);
            Arrays.fill(roomIdMap[r], -1);
        }

        // 1. Размещаем от 10 до 14 комнат разных размеров и форм на большом этаже
        int targetRooms = 10 + random.nextInt(5);
        int attempts = 0;

        while (rooms.size() < targetRooms && attempts < 550) {
            attempts++;
            int rw = 5 + random.nextInt(6); // Ширина комнаты: от 5 до 10 тайлов
            int rh = 5 + random.nextInt(6); // Высота комнаты: от 5 до 10 тайлов

            // Не допускаем слишком узких длинных комнат-сосисок
            if (Math.abs(rw - rh) > 4) continue;

            int left = 2 + random.nextInt(worldCols - rw - 4);
            int top = 2 + random.nextInt(worldRows - rh - 4);
            int right = left + rw - 1;
            int bottom = top + rh - 1;

            RoomShape shape = pickRoomShape(rw, rh);
            Room candidate = new Room(rooms.size(), left, top, right, bottom, shape);

            // Оставляем минимум 4 тайла между комнатами для длинных и извилистых коридоров
            boolean overlaps = false;
            for (Room existing : rooms) {
                if (candidate.intersectsWithMargin(existing, 4)) {
                    overlaps = true;
                    break;
                }
            }

            if (!overlaps) {
                carveRoom(candidate);
                if (candidate.id == 0) {
                    candidate.cleared = true; // Стартовая комната безопасна
                    candidate.enemyCount = 0;
                } else {
                    int area = rw * rh;
                    int maxEnemies = Math.max(2, Math.min(7, area / 11));
                    candidate.enemyCount = 1 + random.nextInt(maxEnemies);
                }
                rooms.add(candidate);
            }
        }

        // Страховка на случай плотной генерации
        if (rooms.size() < 2) {
            Room fallback = new Room(rooms.size(), 34, 34, 40, 40, RoomShape.RECTANGLE);
            if (!rooms.isEmpty() && fallback.intersectsWithMargin(rooms.get(0), 3)) {
                fallback = new Room(rooms.size(), 4, 4, 10, 10, RoomShape.RECTANGLE);
            }
            carveRoom(fallback);
            fallback.enemyCount = 3;
            rooms.add(fallback);
        }

        // 2. Соединяем комнаты коридорами (остовное дерево + дополнительные петли)
        int n = rooms.size();
        boolean[] connected = new boolean[n];
        connected[0] = true;
        int connectedCount = 1;

        while (connectedCount < n) {
            int bestFrom = -1;
            int bestTo = -1;
            int bestDist = Integer.MAX_VALUE;

            for (int i = 0; i < n; i++) {
                if (!connected[i]) continue;
                for (int j = 0; j < n; j++) {
                    if (connected[j]) continue;
                    int d = Math.abs(rooms.get(i).centerC() - rooms.get(j).centerC())
                          + Math.abs(rooms.get(i).centerR() - rooms.get(j).centerR());
                    if (d < bestDist) {
                        bestDist = d;
                        bestFrom = i;
                        bestTo = j;
                    }
                }
            }

            if (bestFrom != -1 && bestTo != -1) {
                carveCorridorBetweenRooms(rooms.get(bestFrom), rooms.get(bestTo));
                connected[bestTo] = true;
                connectedCount++;
            } else {
                break;
            }
        }

        // Добавляем 4-6 дополнительных проходов и обходных галерей для разветвлённой сети коридоров
        int extraLoops = 4 + random.nextInt(3);
        for (int l = 0; l < extraLoops && n >= 3; l++) {
            int a = random.nextInt(n);
            int b = random.nextInt(n);
            if (a != b) {
                int dist = Math.abs(rooms.get(a).centerC() - rooms.get(b).centerC())
                         + Math.abs(rooms.get(a).centerR() - rooms.get(b).centerR());
                if (dist <= 34) {
                    carveCorridorBetweenRooms(rooms.get(a), rooms.get(b));
                }
            }
        }

        // 3. Добавляем развилки и тупиковые ответвления коридоров (от 9 до 14 тупиков)
        int deadEndsTarget = 9 + random.nextInt(6);
        carveDeadEndCorridors(deadEndsTarget);

        // 4. Расставляем двери на стыках комнат и коридоров
        placeDoorsAtRoomEntrances();
    }

    private RoomShape pickRoomShape(int rw, int rh) {
        int roll = random.nextInt(100);
        if (rw >= 7 && rh >= 7 && roll < 28) {
            return RoomShape.PILLARS;
        } else if (rw >= 6 && rh >= 6 && roll < 54) {
            return RoomShape.CROSS;
        } else if (rw >= 6 && rh >= 6 && roll < 76) {
            return RoomShape.L_SHAPE;
        }
        return RoomShape.RECTANGLE;
    }

    private void carveRoom(Room room) {
        int rw = room.width();
        int rh = room.height();

        // Базово вырезаем прямоугольник пола комнаты
        for (int r = room.top; r <= room.bottom; r++) {
            for (int c = room.left; c <= room.right; c++) {
                worldMap[r][c] = 0;
                roomIdMap[r][c] = room.id;
            }
        }

        if (room.shape == RoomShape.PILLARS) {
            // Симметричные колонны внутри просторного зала
            int r1 = room.top + 2;
            int r2 = room.bottom - 2;
            int c1 = room.left + 2;
            int c2 = room.right - 2;
            setRoomWall(r1, c1);
            setRoomWall(r1, c2);
            setRoomWall(r2, c1);
            setRoomWall(r2, c2);
        } else if (room.shape == RoomShape.CROSS) {
            // Срезаем углы 2x2 — получается крестообразная / восьмиугольная комната
            int cutW = Math.min(2, (rw - 3) / 2);
            int cutH = Math.min(2, (rh - 3) / 2);
            for (int dr = 0; dr < cutH; dr++) {
                for (int dc = 0; dc < cutW; dc++) {
                    setRoomWall(room.top + dr, room.left + dc);
                    setRoomWall(room.top + dr, room.right - dc);
                    setRoomWall(room.bottom - dr, room.left + dc);
                    setRoomWall(room.bottom - dr, room.right - dc);
                }
            }
        } else if (room.shape == RoomShape.L_SHAPE) {
            // Вырезаем один из углов, формируя Г-образную комнату
            int cutW = Math.max(2, rw / 2 - 1);
            int cutH = Math.max(2, rh / 2 - 1);
            int corner = random.nextInt(4);
            for (int dr = 0; dr < cutH; dr++) {
                for (int dc = 0; dc < cutW; dc++) {
                    int rr = (corner == 0 || corner == 1) ? (room.top + dr) : (room.bottom - dr);
                    int cc = (corner == 0 || corner == 2) ? (room.left + dc) : (room.right - dc);
                    setRoomWall(rr, cc);
                }
            }
        }
    }

    private void setRoomWall(int r, int c) {
        if (r >= 0 && r < worldRows && c >= 0 && c < worldCols) {
            worldMap[r][c] = 1;
            roomIdMap[r][c] = -1;
        }
    }

    private int[] findRoomEntranceCandidate(Room room, int targetR, int targetC) {
        // Ищем точку прямо снаружи периметра комнаты (на расстоянии 1 тайл от пола комнаты),
        // чтобы вход в комнату всегда проходил через аккуратный дверной проём шириной 1 тайл.
        List<int[]> candidates = new ArrayList<>();
        int bestDist = Integer.MAX_VALUE;

        for (int r = room.top - 1; r <= room.bottom + 1; r++) {
            for (int c = room.left - 1; c <= room.right + 1; c++) {
                if (r < 1 || r >= worldRows - 1 || c < 1 || c >= worldCols - 1) continue;
                if (roomIdMap[r][c] != -1) continue;

                // Проверяем, что ровно с одной стороны примыкает пол именно этой комнаты (не угол)
                int adjThisRoom = 0;
                if (roomIdMap[r - 1][c] == room.id) adjThisRoom++;
                if (roomIdMap[r + 1][c] == room.id) adjThisRoom++;
                if (roomIdMap[r][c - 1] == room.id) adjThisRoom++;
                if (roomIdMap[r][c + 1] == room.id) adjThisRoom++;

                if (adjThisRoom == 1) {
                    int d = Math.abs(r - targetR) + Math.abs(c - targetC);
                    if (d < bestDist) {
                        bestDist = d;
                        candidates.clear();
                        candidates.add(new int[]{r, c});
                    } else if (d == bestDist) {
                        candidates.add(new int[]{r, c});
                    }
                }
            }
        }

        if (!candidates.isEmpty()) {
            return candidates.get(random.nextInt(candidates.size()));
        }
        return new int[]{room.centerR(), room.centerC()};
    }

    private boolean inBounds(int r, int c) {
        return r >= 0 && r < worldRows && c >= 0 && c < worldCols;
    }

    private boolean isAdjacentToAnyRoom(int r, int c) {
        for (int dr = -1; dr <= 1; dr++) {
            for (int dc = -1; dc <= 1; dc++) {
                if (dr == 0 && dc == 0) continue;
                int nr = r + dr;
                int nc = c + dc;
                if (inBounds(nr, nc) && roomIdMap[nr][nc] != -1) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean wouldWidenCorridor(int r, int c, int prevR, int prevC) {
        int[][] dirs = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        int corrNeighbors = 0;
        for (int[] d : dirs) {
            int nr = r + d[0];
            int nc = c + d[1];
            if (inBounds(nr, nc) && worldMap[nr][nc] == 2 && !(nr == prevR && nc == prevC)) {
                corrNeighbors++;
            }
        }
        if (corrNeighbors >= 1) {
            return true;
        }

        int[][] diagPairs = {
                {-1, 0, 0, -1, -1, -1},
                {-1, 0, 0, 1, -1, 1},
                {1, 0, 0, -1, 1, -1},
                {1, 0, 0, 1, 1, 1}
        };
        for (int[] p : diagPairs) {
            int r1 = r + p[0], c1 = c + p[1];
            int r2 = r + p[2], c2 = c + p[3];
            int r3 = r + p[4], c3 = c + p[5];
            if (inBounds(r1, c1) && inBounds(r2, c2) && inBounds(r3, c3)
                    && worldMap[r1][c1] == 2 && worldMap[r2][c2] == 2 && worldMap[r3][c3] == 2) {
                return true;
            }
        }
        return false;
    }

    private void carveCorridorBetweenRooms(Room a, Room b) {
        int[] start = findRoomEntranceCandidate(a, b.centerR(), b.centerC());
        int[] end = findRoomEntranceCandidate(b, start[0], start[1]);

        int r = start[0];
        int c = start[1];
        if (!inBounds(r, c) || roomIdMap[r][c] != -1) return;
        worldMap[r][c] = 2;

        int safety = 0;
        boolean horizontalFirst = random.nextBoolean();

        while ((r != end[0] || c != end[1]) && safety < 420) {
            safety++;

            List<int[]> stepCandidates = new ArrayList<>();
            int dc = Integer.compare(end[1], c);
            int dr = Integer.compare(end[0], r);

            if (horizontalFirst) {
                if (dc != 0) stepCandidates.add(new int[]{r, c + dc});
                if (dr != 0) stepCandidates.add(new int[]{r + dr, c});
            } else {
                if (dr != 0) stepCandidates.add(new int[]{r + dr, c});
                if (dc != 0) stepCandidates.add(new int[]{r, c + dc});
            }

            if (dr == 0) {
                stepCandidates.add(new int[]{r - 1, c});
                stepCandidates.add(new int[]{r + 1, c});
            }
            if (dc == 0) {
                stepCandidates.add(new int[]{r, c - 1});
                stepCandidates.add(new int[]{r, c + 1});
            }

            if (safety % 4 == 0 && random.nextInt(100) < 40) {
                horizontalFirst = !horizontalFirst;
            }

            boolean moved = false;
            for (int[] cand : stepCandidates) {
                int nextR = cand[0];
                int nextC = cand[1];

                if (nextR < 1 || nextR >= worldRows - 1 || nextC < 1 || nextC >= worldCols - 1) {
                    continue;
                }

                if (roomIdMap[nextR][nextC] != -1) {
                    return;
                }

                if (worldMap[nextR][nextC] == 2) {
                    r = nextR;
                    c = nextC;
                    moved = true;
                    break;
                }

                boolean isTargetEntrance = (nextR == end[0] && nextC == end[1]);
                if (!isTargetEntrance && isAdjacentToAnyRoom(nextR, nextC)) {
                    continue;
                }

                if (wouldWidenCorridor(nextR, nextC, r, c)) {
                    continue;
                }

                carveCorridorTile(nextR, nextC);
                r = nextR;
                c = nextC;
                moved = true;
                break;
            }

            if (!moved) {
                break;
            }
        }
    }

    private void carveCorridorTile(int r, int c) {
        if (r >= 1 && r < worldRows - 1 && c >= 1 && c < worldCols - 1 && roomIdMap[r][c] == -1) {
            worldMap[r][c] = 2; // 2 - тайл коридора
        }
    }

    private void carveDeadEndCorridors(int targetDeadEnds) {
        int created = 0;
        int attempts = 0;
        int[][] dirs = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

        while (created < targetDeadEnds && attempts < 900) {
            attempts++;
            int startR = 2 + random.nextInt(worldRows - 4);
            int startC = 2 + random.nextInt(worldCols - 4);

            if (worldMap[startR][startC] != 2) continue;
            if (isAdjacentToAnyRoom(startR, startC)) continue;

            int[] dir = dirs[random.nextInt(4)];
            int branchLen = 4 + random.nextInt(5);

            boolean canBuild = true;
            int curR = startR;
            int curC = startC;

            for (int step = 1; step <= branchLen; step++) {
                int nextR = curR + dir[0];
                int nextC = curC + dir[1];
                if (nextR < 2 || nextR >= worldRows - 2 || nextC < 2 || nextC >= worldCols - 2) {
                    canBuild = false;
                    break;
                }
                if (worldMap[nextR][nextC] != 1 || isAdjacentToAnyRoom(nextR, nextC)) {
                    canBuild = false;
                    break;
                }
                if (wouldWidenCorridor(nextR, nextC, curR, curC)) {
                    canBuild = false;
                    break;
                }
                curR = nextR;
                curC = nextC;
            }

            if (canBuild) {
                curR = startR;
                curC = startC;
                for (int step = 1; step <= branchLen; step++) {
                    int nextR = curR + dir[0];
                    int nextC = curC + dir[1];
                    if (isAdjacentToAnyRoom(nextR, nextC) || wouldWidenCorridor(nextR, nextC, curR, curC)) {
                        break;
                    }
                    carveCorridorTile(nextR, nextC);
                    curR = nextR;
                    curC = nextC;
                }
                created++;
            }
        }
    }

    private void placeDoorsAtRoomEntrances() {
        for (int r = 1; r < worldRows - 1; r++) {
            for (int c = 1; c < worldCols - 1; c++) {
                isDoorTile[r][c] = false;
                if (worldMap[r][c] != 2) continue;

                boolean adjRoomN = roomIdMap[r - 1][c] != -1;
                boolean adjRoomS = roomIdMap[r + 1][c] != -1;
                boolean adjRoomW = roomIdMap[r][c - 1] != -1;
                boolean adjRoomE = roomIdMap[r][c + 1] != -1;

                boolean verticalDoor = (adjRoomN ^ adjRoomS)
                        && worldMap[r][c - 1] == 1 && worldMap[r][c + 1] == 1;
                boolean horizontalDoor = (adjRoomW ^ adjRoomE)
                        && worldMap[r - 1][c] == 1 && worldMap[r + 1][c] == 1;

                if (verticalDoor || horizontalDoor) {
                    isDoorTile[r][c] = true;
                }
            }
        }
    }

    private int[] findRandomFloorTileInRoom(Room room) {
        for (int attempt = 0; attempt < 80; attempt++) {
            int r = room.top + random.nextInt(room.height());
            int c = room.left + random.nextInt(room.width());
            if (worldMap[r][c] == 0 && roomIdMap[r][c] == room.id && !isDoorTile[r][c]) {
                return new int[]{r, c};
            }
        }
        return new int[]{room.centerR(), room.centerC()};
    }

    // --- СПАВН ВРАГОВ В КОМНАТЕ ---
    private void spawnRoomEnemies(Room room) {
        int count = room.enemyCount;
        float hpScale = 1f + (currentFloor - 1) * 0.15f;
        for (int i = 0; i < count; i++) {
            int attempts = 0;
            while (attempts < 60) {
                attempts++;
                int tr = room.top + random.nextInt(room.height());
                int tc = room.left + random.nextInt(room.width());

                if (worldMap[tr][tc] != 0 || roomIdMap[tr][tc] != room.id || isDoorTile[tr][tc]) {
                    continue;
                }

                float centerX = tc * TILE_SIZE + TILE_SIZE / 2f;
                float centerY = tr * TILE_SIZE + TILE_SIZE / 2f;

                // Не спавним врага прямо на голове у игрока
                if (Math.hypot(centerX - (playerX + playerSize / 2f), centerY - (playerY + playerSize / 2f)) > TILE_SIZE * 1.6f) {
                    EnemyType pickedType = pickEnemyTypeForDungeon(false);
                    enemies.add(createEnemy(pickedType, centerX, centerY, room.id, hpScale));
                    break;
                }
            }
        }
    }

    // --- СПАВН ЕДЫ ---
    private void spawnInitialFood() {
        int targetFood = 4;
        for (int f = 0; f < targetFood; f++) {
            addRandomFoodItem();
        }
    }

    private void addRandomFoodItem() {
        int c = 0, r = 0;
        int attempts = 0;
        while (attempts < 200) {
            attempts++;
            int randR = 1 + random.nextInt(worldRows - 2);
            int randC = 1 + random.nextInt(worldCols - 2);
            if (worldMap[randR][randC] != 1 && !isDoorTile[randR][randC]) {
                r = randR;
                c = randC;
                break;
            }
        }
        float fx = c * TILE_SIZE + (TILE_SIZE - foodSize) / 2f;
        float fy = r * TILE_SIZE + (TILE_SIZE - foodSize) / 2f;
        foodItems.add(new float[]{fx, fy});
    }

    private boolean hasLivingEnemiesInRoom(int roomId) {
        if (roomId < 0) return false;
        for (Enemy e : enemies) {
            if (e.homeRoomId == roomId && e.hp > 0f) {
                return true;
            }
            int eCol = (int) ((e.x + e.size / 2f) / TILE_SIZE);
            int eRow = (int) ((e.y + e.size / 2f) / TILE_SIZE);
            if (eRow >= 0 && eRow < worldRows && eCol >= 0 && eCol < worldCols
                    && roomIdMap[eRow][eCol] == roomId && e.hp > 0f) {
                return true;
            }
        }
        return false;
    }

    private boolean isAnyRoomLocked() {
        for (Room room : rooms) {
            if (room.locked) return true;
        }
        return false;
    }

    // --- КОЛЛИЗИИ СО СТЕНАМИ И ЗАПЕРТЫМИ ДВЕРЯМИ ---
    private boolean isCollidingWithWall(float x, float y, float size) {
        int startCol = (int) (x / TILE_SIZE);
        int endCol = (int) ((x + size) / TILE_SIZE);
        int startRow = (int) (y / TILE_SIZE);
        int endRow = (int) ((y + size) / TILE_SIZE);

        if (startCol < 0 || endCol >= worldCols || startRow < 0 || endRow >= worldRows) return true;

        boolean lockedInCurrentRoom = currentRoomIndex >= 0 && currentRoomIndex < rooms.size()
                && rooms.get(currentRoomIndex).locked;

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
        boolean lockedInCurrentRoom = currentRoomIndex >= 0 && currentRoomIndex < rooms.size()
                && rooms.get(currentRoomIndex).locked;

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

                boolean isLockedDoor = isDoorTile[nr][nc] && lockedInCurrentRoom;

                if (!visited[nr][nc] && worldMap[nr][nc] != 1 && !isLockedDoor) {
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

    private void forwardJoystickSingleTouch(MotionEvent sourceEvent, int action, float x, float y) {
        MotionEvent ev = MotionEvent.obtain(
                sourceEvent.getDownTime(),
                sourceEvent.getEventTime(),
                action,
                x,
                y,
                sourceEvent.getMetaState()
        );
        joystick.onTouchEvent(ev);
        ev.recycle();
    }

    private void cancelJoystickTouch(MotionEvent sourceEvent) {
        joystickPointerId = MotionEvent.INVALID_POINTER_ID;
        forwardJoystickSingleTouch(sourceEvent, MotionEvent.ACTION_UP, 0f, 0f);
    }

    // --- ВВОД (ТАЧИ + МУЛЬТИТАЧ) ---
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int actionMasked = event.getActionMasked();
        int actionIndex = event.getActionIndex();
        float touchX = event.getX(actionIndex);
        float touchY = event.getY(actionIndex);
        boolean isPressAction = (actionMasked == MotionEvent.ACTION_DOWN
                || actionMasked == MotionEvent.ACTION_POINTER_DOWN);

        if (isGameOver) {
            joystickPointerId = MotionEvent.INVALID_POINTER_ID;
            if (isPressAction) {
                float btnX = screenWidth / 2f;
                float btnY = screenHeight / 2f + 150f;
                if (Math.hypot(touchX - btnX, touchY - btnY) < 200) {
                    pendingReset = true;
                }
            }
            return true;
        }

        if (isPaused) {
            joystickPointerId = MotionEvent.INVALID_POINTER_ID;
            if (isPressAction) {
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

        if (isCharWindowOpen) {
            joystickPointerId = MotionEvent.INVALID_POINTER_ID;
            if (isPressAction) {
                if (closeModalBtnRect.contains(touchX, touchY)) {
                    isCharWindowOpen = false;
                } else if (tabInvRect.contains(touchX, touchY)) {
                    activeCharTab = 0;
                } else if (tabHeroRect.contains(touchX, touchY)) {
                    activeCharTab = 1;
                } else if (activeCharTab == 0) {
                    for (int i = 0; i < BACKPACK_SLOTS; i++) {
                        if (backpackSlotRects[i].contains(touchX, touchY)) {
                            if (i < backpack.size()) {
                                selectedBackpackIndex = i;
                            }
                            return true;
                        }
                    }

                    if (selectedBackpackIndex >= 0 && selectedBackpackIndex < backpack.size()) {
                        GameItem sel = backpack.get(selectedBackpackIndex);
                        if (actionPrimaryBtnRect.contains(touchX, touchY)) {
                            useItem(sel, true);
                        } else if (actionHotbarBtnRect.contains(touchX, touchY)) {
                            for (int h = 0; h < HOTBAR_SLOTS; h++) {
                                if (hotbar[h] == null) {
                                    hotbar[h] = sel;
                                    showBanner("Добавлено в слот " + (h + 1));
                                    break;
                                }
                                if (h == HOTBAR_SLOTS - 1) {
                                    hotbar[0] = sel;
                                    showBanner("Заменён слот 1");
                                }
                            }
                        } else if (actionDropBtnRect.contains(touchX, touchY)) {
                            removeItemEverywhere(sel);
                            showBanner("Удалено: " + sel.name);
                        }
                    }
                }
            }
            return true;
        }

        if (isPressAction) {
            if (pauseBtnRect.contains(touchX, touchY)) {
                isPaused = true;
                isPinchZooming = false;
                cancelJoystickTouch(event);
                return true;
            }

            if (bagBtnRect.contains(touchX, touchY)) {
                isCharWindowOpen = true;
                activeCharTab = 0;
                isPinchZooming = false;
                cancelJoystickTouch(event);
                return true;
            }

            if (dashBtnRect.contains(touchX, touchY)) {
                triggerDash();
                return true;
            }

            for (int i = 0; i < HOTBAR_SLOTS; i++) {
                if (hotbarRects[i].contains(touchX, touchY)) {
                    if (hotbar[i] != null) {
                        useItem(hotbar[i], false);
                    }
                    return true;
                }
            }

            if (joystickPointerId == MotionEvent.INVALID_POINTER_ID) {
                joystickPointerId = event.getPointerId(actionIndex);
                forwardJoystickSingleTouch(event, MotionEvent.ACTION_DOWN, touchX, touchY);
            } else if (event.getPointerCount() >= 2 && Math.hypot(joystick.getDirX(), joystick.getDirY()) <= 0.05f) {
                joystickPointerId = MotionEvent.INVALID_POINTER_ID;
                forwardJoystickSingleTouch(event, MotionEvent.ACTION_UP, 0f, 0f);
                scaleGestureDetector.onTouchEvent(event);
            }
            return true;
        }

        boolean joystickMoving = Math.hypot(joystick.getDirX(), joystick.getDirY()) > 0.05f;
        if (joystickPointerId == MotionEvent.INVALID_POINTER_ID && !joystickMoving) {
            scaleGestureDetector.onTouchEvent(event);
        } else {
            isPinchZooming = false;
        }

        if (actionMasked == MotionEvent.ACTION_MOVE) {
            if (!isPinchZooming && event.getPointerCount() < 2 && joystickPointerId != MotionEvent.INVALID_POINTER_ID) {
                int ptrIdx = event.findPointerIndex(joystickPointerId);
                if (ptrIdx != -1) {
                    forwardJoystickSingleTouch(event, MotionEvent.ACTION_MOVE,
                            event.getX(ptrIdx), event.getY(ptrIdx));
                }
            }
            return true;
        }

        if (actionMasked == MotionEvent.ACTION_UP || actionMasked == MotionEvent.ACTION_POINTER_UP) {
            int pointerId = event.getPointerId(actionIndex);
            if (pointerId == joystickPointerId) {
                joystickPointerId = MotionEvent.INVALID_POINTER_ID;
                forwardJoystickSingleTouch(event, MotionEvent.ACTION_UP, touchX, touchY);
            }
            if (event.getPointerCount() <= 1) {
                isPinchZooming = false;
            }
            return true;
        }

        if (actionMasked == MotionEvent.ACTION_CANCEL) {
            isPinchZooming = false;
            joystickPointerId = MotionEvent.INVALID_POINTER_ID;
            forwardJoystickSingleTouch(event, MotionEvent.ACTION_CANCEL, touchX, touchY);
            return true;
        }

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

            if (!isGameOver && !isPaused && !isCharWindowOpen) {
                update(deltaTime);
            }
            draw();
        }
    }

    // --- ГЛАВНАЯ ЛОГИКА ОБНОВЛЕНИЯ ---
    private void update(double deltaTime) {
        float dt = (float) deltaTime;
        long currentTime = System.currentTimeMillis();

        if (statusBannerTimer > 0f) {
            statusBannerTimer = Math.max(0f, statusBannerTimer - dt);
        }
        if (dashCooldownTimer > 0f) {
            dashCooldownTimer = Math.max(0f, dashCooldownTimer - dt);
        }

        // 1. Движение игрока и рывок
        float dx = joystick.getDirX();
        float dy = joystick.getDirY();
        if (Math.hypot(dx, dy) > 0.1f) {
            float len = (float) Math.hypot(dx, dy);
            facingX = dx / len;
            facingY = dy / len;
        }

        if (dashActiveTimer > 0f) {
            dashActiveTimer = Math.max(0f, dashActiveTimer - dt);
            float moveX = dashDirX * dashSpeed * dt;
            float moveY = dashDirY * dashSpeed * dt;

            if (!isCollidingWithWall(playerX + moveX, playerY, playerSize)) playerX += moveX;
            if (!isCollidingWithWall(playerX, playerY + moveY, playerSize)) playerY += moveY;

            if (unlockedPerks.contains(PerkType.SHOCK_DASH)) {
                for (int i = enemies.size() - 1; i >= 0; i--) {
                    Enemy e = enemies.get(i);
                    if (!dashedHitEnemies.contains(e)
                            && playerX < e.x + e.size && playerX + playerSize > e.x
                            && playerY < e.y + e.size && playerY + playerSize > e.y) {
                        dashedHitEnemies.add(e);
                        e.hp -= 20f;
                        if (e.hp <= 0) {
                            enemies.remove(i);
                            kills++;
                        }
                    }
                }
            }
        } else {
            float speed = getPlayerSpeed();
            float nextX = playerX + dx * speed * dt;
            if (!isCollidingWithWall(nextX, playerY, playerSize)) playerX = nextX;

            float nextY = playerY + dy * speed * dt;
            if (!isCollidingWithWall(playerX, nextY, playerSize)) playerY = nextY;
        }

        // Дальний бой (автовыстрел в ближайшего врага при наличии оружия дальнего боя)
        tryRangedAttack(currentTime);

        // Обновление снарядов (игрока и врагов-стрелков)
        for (int i = projectiles.size() - 1; i >= 0; i--) {
            Projectile p = projectiles.get(i);
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.life -= dt;

            if (p.life <= 0f || isCollidingWithWall(p.x - p.radius, p.y - p.radius, p.radius * 2f)) {
                projectiles.remove(i);
                continue;
            }

            boolean hit = false;
            if (p.fromEnemy) {
                if (dashActiveTimer <= 0f
                        && p.x + p.radius > playerX && p.x - p.radius < playerX + playerSize
                        && p.y + p.radius > playerY && p.y - p.radius < playerY + playerSize) {
                    currentHp -= p.damage;
                    hit = true;
                }
            } else {
                for (int j = enemies.size() - 1; j >= 0; j--) {
                    Enemy e = enemies.get(j);
                    if (p.x + p.radius > e.x && p.x - p.radius < e.x + e.size
                            && p.y + p.radius > e.y && p.y - p.radius < e.y + e.size) {
                        e.hp -= p.damage;
                        hit = true;
                        if (e.hp <= 0) {
                            enemies.remove(j);
                            kills++;
                        }
                        break;
                    }
                }
            }
            if (hit) {
                projectiles.remove(i);
            }
        }

        // --- ЛОГИКА ВХОДА В КОМНАТЫ, ЗАПИРАНИЯ ДВЕРЕЙ И ЗАЧИСТКИ ---
        int pCol = (int) ((playerX + playerSize / 2f) / TILE_SIZE);
        int pRow = (int) ((playerY + playerSize / 2f) / TILE_SIZE);

        int detectedRoomId = -1;
        if (pRow >= 0 && pRow < worldRows && pCol >= 0 && pCol < worldCols) {
            detectedRoomId = roomIdMap[pRow][pCol];
        }

        currentRoomIndex = detectedRoomId;

        if (currentRoomIndex >= 0 && currentRoomIndex < rooms.size()) {
            Room room = rooms.get(currentRoomIndex);
            room.visited = true;

            if (!room.cleared && !room.locked) {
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

                if (!isOverlappingDoor) {
                    room.locked = true;
                    spawnRoomEnemies(room);
                }
            }

            if (room.locked && !hasLivingEnemiesInRoom(room.id)) {
                room.locked = false;
                room.cleared = true;
                spawnRoomLoot(room);
            }
        }

        checkStairTransitions(dt);

        // 2. Камера (в мировых координатах с учётом текущего масштаба)
        float viewWorldW = screenWidth / cameraZoom;
        float viewWorldH = screenHeight / cameraZoom;
        cameraX = playerX + playerSize / 2f - viewWorldW / 2f;
        cameraY = playerY + playerSize / 2f - viewWorldH / 2f;

        float worldPixelW = worldCols * TILE_SIZE;
        float worldPixelH = worldRows * TILE_SIZE;

        if (worldPixelW <= viewWorldW) {
            cameraX = (worldPixelW - viewWorldW) / 2f;
        } else {
            if (cameraX < 0f) cameraX = 0f;
            float maxCamX = worldPixelW - viewWorldW;
            if (cameraX > maxCamX) cameraX = maxCamX;
        }

        if (worldPixelH <= viewWorldH) {
            cameraY = (worldPixelH - viewWorldH) / 2f;
        } else {
            if (cameraY < 0f) cameraY = 0f;
            float maxCamY = worldPixelH - viewWorldH;
            if (cameraY > maxCamY) cameraY = maxCamY;
        }

        // 3. Голод и Регенерация
        float maxHpNow = getMaxHp();
        boolean isRegenerating = (regenTimer > 0 && currentHunger >= maxHunger);

        if (isRegenerating) {
            regenTimer -= dt;
            currentHp = Math.min(maxHpNow, currentHp + regenRate * dt);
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

            // Дальняя атака для ARCHER
            if (e.type == EnemyType.ARCHER && currentTime - e.lastRangedTime >= e.type.rangedCooldownMs) {
                float eCenterX = e.x + e.size / 2f;
                float eCenterY = e.y + e.size / 2f;
                float pCenterX = playerX + playerSize / 2f;
                float pCenterY = playerY + playerSize / 2f;
                float toPlayerDist = (float) Math.hypot(pCenterX - eCenterX, pCenterY - eCenterY);
                if (toPlayerDist <= e.type.rangedRange && toPlayerDist > 10f) {
                    e.lastRangedTime = currentTime;
                    float ndx = (pCenterX - eCenterX) / toPlayerDist;
                    float ndy = (pCenterY - eCenterY) / toPlayerDist;
                    float boltSpeed = 460f;
                    projectiles.add(new Projectile(
                            eCenterX, eCenterY,
                            ndx * boltSpeed, ndy * boltSpeed,
                            10f, e.contactDamage * 0.85f, 1.35f, true
                    ));
                }
            }

            // Бой (AABB)
            if (playerX < e.x + e.size && playerX + playerSize > e.x &&
                playerY < e.y + e.size && playerY + playerSize > e.y) {

                if (currentTime - playerLastMeleeTime >= getMeleeCooldownMs()) {
                    playerLastMeleeTime = currentTime;
                    e.hp -= getMeleeDamage();

                    if (e.hp <= 0) {
                        enemies.remove(i);
                        kills++;
                        continue;
                    }
                }

                if (dashActiveTimer <= 0f && currentTime - e.lastAttackTime >= e.attackCooldownMs) {
                    e.lastAttackTime = currentTime;
                    currentHp -= e.contactDamage;
                }
            }
        }

        // Подбор лута из комнат, коридоров и тайников
        for (int i = lootDrops.size() - 1; i >= 0; i--) {
            LootDrop drop = lootDrops.get(i);
            if (playerX < drop.x + drop.size && playerX + playerSize > drop.x &&
                playerY < drop.y + drop.size && playerY + playerSize > drop.y) {
                if (addItemToBackpack(drop.item)) {
                    showBanner("Подобрано: " + drop.item.name);
                    lootDrops.remove(i);
                }
            }
        }

        // 5. Проверка смерти
        if (currentHp <= 0) {
            currentHp = 0;
            isGameOver = true;
        }

        // 6. Подбор еды
        for (int i = foodItems.size() - 1; i >= 0; i--) {
            float[] fPos = foodItems.get(i);
            float fx = fPos[0];
            float fy = fPos[1];
            if (playerX < fx + foodSize && playerX + playerSize > fx &&
                playerY < fy + foodSize && playerY + playerSize > fy) {

                currentHunger = Math.min(maxHunger, currentHunger + 30f);
                if (currentHunger >= maxHunger) {
                    regenTimer = regenDuration;
                }
                foodItems.remove(i);
                addRandomFoodItem();
            }
        }
    }

    // --- ГРАФИЧЕСКАЯ ОТРИСОВКА ИКОНКИ ПРЕДМЕТА В СЛОТЕ ---
    private void drawItemGraphic(Canvas canvas, GameItem item, RectF bounds) {
        if (item == null) return;

        float cx = bounds.centerX();
        float cy = bounds.centerY();
        float size = Math.min(bounds.width(), bounds.height()) * 0.62f;
        float half = size / 2f;

        iconFillPaint.setColor(item.color);
        iconStrokePaint.setColor(item.color);
        iconStrokePaint.setStrokeWidth(Math.max(3.5f, size * 0.11f));

        if (item.type == ItemType.MELEE_WEAPON) {
            if (item.name.contains("молот")) {
                iconStrokePaint.setColor(Color.parseColor("#A1887F"));
                canvas.drawLine(cx - half * 0.75f, cy + half * 0.75f, cx + half * 0.35f, cy - half * 0.35f, iconStrokePaint);

                canvas.save();
                canvas.rotate(-45f, cx + half * 0.35f, cy - half * 0.35f);
                iconRect.set(cx + half * 0.05f, cy - half * 0.75f, cx + half * 0.65f, cy + half * 0.05f);
                canvas.drawRoundRect(iconRect, 5f, 5f, iconFillPaint);
                canvas.restore();
            } else {
                float bladeScale = item.name.contains("кинжал") ? 0.68f : 0.90f;
                canvas.drawLine(cx - half * 0.45f, cy + half * 0.45f,
                        cx + half * bladeScale, cy - half * bladeScale, iconStrokePaint);
                iconStrokePaint.setColor(Color.parseColor("#FFD54F"));
                canvas.drawLine(cx - half * 0.62f, cy + half * 0.08f,
                        cx - half * 0.08f, cy + half * 0.62f, iconStrokePaint);
                iconStrokePaint.setColor(Color.parseColor("#8D6E63"));
                canvas.drawLine(cx - half * 0.45f, cy + half * 0.45f,
                        cx - half * 0.78f, cy + half * 0.78f, iconStrokePaint);
            }
        } else if (item.type == ItemType.RANGED_WEAPON) {
            if (item.name.contains("Арбалет")) {
                iconStrokePaint.setColor(Color.parseColor("#8D6E63"));
                canvas.drawLine(cx - half * 0.70f, cy + half * 0.70f, cx + half * 0.60f, cy - half * 0.60f, iconStrokePaint);
                iconStrokePaint.setColor(item.color);
                iconRect.set(cx - half * 0.40f, cy - half * 0.85f, cx + half * 0.85f, cy + half * 0.40f);
                canvas.drawArc(iconRect, -135f, 180f, false, iconStrokePaint);
                iconStrokePaint.setColor(Color.LTGRAY);
                iconStrokePaint.setStrokeWidth(Math.max(2f, size * 0.05f));
                canvas.drawLine(cx - half * 0.22f, cy - half * 0.68f, cx + half * 0.68f, cy + half * 0.22f, iconStrokePaint);
            } else {
                iconRect.set(cx - half * 0.75f, cy - half * 0.80f, cx + half * 0.55f, cy + half * 0.80f);
                canvas.drawArc(iconRect, -90f, 180f, false, iconStrokePaint);
                iconStrokePaint.setColor(Color.LTGRAY);
                iconStrokePaint.setStrokeWidth(Math.max(2f, size * 0.05f));
                canvas.drawLine(cx - half * 0.10f, cy - half * 0.80f, cx - half * 0.10f, cy + half * 0.80f, iconStrokePaint);
                canvas.drawLine(cx - half * 0.55f, cy, cx + half * 0.80f, cy, iconStrokePaint);
            }
        } else if (item.type == ItemType.CONSUMABLE) {
            if (isFoodConsumable(item)) {
                iconRect.set(cx - half * 0.78f, cy - half * 0.55f, cx + half * 0.78f, cy + half * 0.55f);
                canvas.drawRoundRect(iconRect, size * 0.22f, size * 0.22f, iconFillPaint);
                iconDetailPaint.setColor(Color.parseColor("#6D4C41"));
                canvas.drawCircle(cx - half * 0.30f, cy - half * 0.12f, size * 0.06f, iconDetailPaint);
                canvas.drawCircle(cx + half * 0.25f, cy + half * 0.15f, size * 0.06f, iconDetailPaint);
                canvas.drawCircle(cx + half * 0.05f, cy - half * 0.20f, size * 0.05f, iconDetailPaint);
            } else {
                canvas.drawCircle(cx, cy + half * 0.18f, half * 0.62f, iconFillPaint);
                iconRect.set(cx - half * 0.22f, cy - half * 0.65f, cx + half * 0.22f, cy - half * 0.25f);
                canvas.drawRect(iconRect, iconFillPaint);
                iconDetailPaint.setColor(Color.parseColor("#D7CCC8"));
                iconRect.set(cx - half * 0.26f, cy - half * 0.82f, cx + half * 0.26f, cy - half * 0.62f);
                canvas.drawRoundRect(iconRect, 3f, 3f, iconDetailPaint);
                iconDetailPaint.setColor(Color.WHITE);
                canvas.drawRect(cx - half * 0.09f, cy - half * 0.05f, cx + half * 0.09f, cy + half * 0.41f, iconDetailPaint);
                canvas.drawRect(cx - half * 0.23f, cy + half * 0.09f, cx + half * 0.23f, cy + half * 0.27f, iconDetailPaint);
            }
        } else if (item.type == ItemType.PERK_SCROLL) {
            iconRect.set(cx - half * 0.55f, cy - half * 0.65f, cx + half * 0.55f, cy + half * 0.65f);
            canvas.drawRoundRect(iconRect, 6f, 6f, iconFillPaint);
            iconDetailPaint.setColor(Color.parseColor("#FFF8E1"));
            iconRect.set(cx - half * 0.66f, cy - half * 0.78f, cx + half * 0.66f, cy - half * 0.54f);
            canvas.drawRoundRect(iconRect, 6f, 6f, iconDetailPaint);
            iconRect.set(cx - half * 0.66f, cy + half * 0.54f, cx + half * 0.66f, cy + half * 0.78f);
            canvas.drawRoundRect(iconRect, 6f, 6f, iconDetailPaint);
            iconDetailPaint.setColor(Color.parseColor("#D32F2F"));
            canvas.drawCircle(cx, cy, half * 0.24f, iconDetailPaint);
        }
    }

    // --- ОТРИСОВКА ---
    private void draw() {
        Canvas canvas = holder.lockCanvas();
        if (canvas != null) {
            try {
                canvas.drawColor(bgPaint.getColor());

                canvas.save();
                canvas.scale(cameraZoom, cameraZoom);

                float viewWorldW = screenWidth / cameraZoom;
                float viewWorldH = screenHeight / cameraZoom;

                int startCol = Math.max(0, (int) (cameraX / TILE_SIZE));
                int endCol = Math.min(worldCols - 1, (int) ((cameraX + viewWorldW) / TILE_SIZE));
                int startRow = Math.max(0, (int) (cameraY / TILE_SIZE));
                int endRow = Math.min(worldRows - 1, (int) ((cameraY + viewWorldH) / TILE_SIZE));

                boolean lockedAnyRoom = isAnyRoomLocked();

                // Пол, сетка тайлов, стены и двери
                for (int r = startRow; r <= endRow; r++) {
                    for (int c = startCol; c <= endCol; c++) {
                        float drawX = c * TILE_SIZE - cameraX;
                        float drawY = r * TILE_SIZE - cameraY;

                        if (worldMap[r][c] == 1) {
                            canvas.drawRect(drawX, drawY, drawX + TILE_SIZE, drawY + TILE_SIZE, wallPaint);
                        } else if (isDoorTile[r][c]) {
                            boolean doorLockedHere = false;
                            if (currentRoomIndex >= 0 && currentRoomIndex < rooms.size()) {
                                Room curRm = rooms.get(currentRoomIndex);
                                doorLockedHere = curRm.locked && (roomIdMap[r][c] == curRm.id || lockedAnyRoom);
                            } else {
                                doorLockedHere = lockedAnyRoom;
                            }
                            canvas.drawRect(drawX, drawY, drawX + TILE_SIZE, drawY + TILE_SIZE,
                                    doorLockedHere ? lockedDoorPaint : doorPaint);
                        } else {
                            Paint floorPaint = (worldMap[r][c] == 2) ? corridorFloorPaint : roomFloorPaint;
                            canvas.drawRect(drawX, drawY, drawX + TILE_SIZE, drawY + TILE_SIZE, floorPaint);
                            canvas.drawLine(drawX, drawY, drawX + TILE_SIZE, drawY, gridPaint);
                            canvas.drawLine(drawX, drawY, drawX, drawY + TILE_SIZE, gridPaint);

                            if (stairsDownTile != null && stairsDownTile[0] == r && stairsDownTile[1] == c) {
                                drawStaircaseTile(canvas, drawX, drawY, TILE_SIZE, false, isStairTileLocked(stairsDownTile));
                            } else if (stairsUpTile != null && stairsUpTile[0] == r && stairsUpTile[1] == c) {
                                drawStaircaseTile(canvas, drawX, drawY, TILE_SIZE, true, isStairTileLocked(stairsUpTile));
                            }
                        }
                    }
                }

                // Еда
                for (float[] fPos : foodItems) {
                    canvas.drawRect(fPos[0] - cameraX, fPos[1] - cameraY,
                            fPos[0] + foodSize - cameraX, fPos[1] + foodSize - cameraY, foodPaint);
                }

                // Лут в комнатах и тупиках
                for (LootDrop drop : lootDrops) {
                    float lx = drop.x - cameraX;
                    float ly = drop.y - cameraY;
                    iconRect.set(lx, ly, lx + drop.size, ly + drop.size);
                    canvas.drawRoundRect(iconRect, 12f, 12f, slotBgPaint);
                    canvas.drawRoundRect(iconRect, 12f, 12f, selectedSlotBorderPaint);
                    drawItemGraphic(canvas, drop.item, iconRect);
                }

                // Враги (разные цвета, формы и полоска HP при ранении)
                for (Enemy e : enemies) {
                    float ex = e.x - cameraX;
                    float ey = e.y - cameraY;
                    iconFillPaint.setColor(e.color);

                    if (e.type == EnemyType.RAT) {
                        iconRect.set(ex, ey, ex + e.size, ey + e.size);
                        canvas.drawOval(iconRect, iconFillPaint);
                    } else if (e.type == EnemyType.PHANTOM) {
                        iconPath.reset();
                        iconPath.moveTo(ex + e.size / 2f, ey);
                        iconPath.lineTo(ex + e.size, ey + e.size / 2f);
                        iconPath.lineTo(ex + e.size / 2f, ey + e.size);
                        iconPath.lineTo(ex, ey + e.size / 2f);
                        iconPath.close();
                        canvas.drawPath(iconPath, iconFillPaint);
                    } else if (e.type == EnemyType.ARCHER) {
                        canvas.drawCircle(ex + e.size / 2f, ey + e.size / 2f, e.size / 2f, iconFillPaint);
                    } else {
                        canvas.drawRect(ex, ey, ex + e.size, ey + e.size, iconFillPaint);
                    }

                    if (e.hp < e.maxHp) {
                        float barW = e.size;
                        float barH = 8f;
                        float barY = ey - 14f;
                        canvas.drawRect(ex, barY, ex + barW, barY + barH, enemyHpBgPaint);
                        float ratio = Math.max(0f, Math.min(1f, e.hp / e.maxHp));
                        canvas.drawRect(ex, barY, ex + barW * ratio, barY + barH, enemyHpFillPaint);
                    }
                }

                // Снаряды (игрока и врагов)
                for (Projectile p : projectiles) {
                    canvas.drawCircle(p.x - cameraX, p.y - cameraY, p.radius,
                            p.fromEnemy ? enemyProjectilePaint : projectilePaint);
                }

                // Игрок
                Paint bodyPaint = (dashActiveTimer > 0f) ? playerDashPaint : playerPaint;
                canvas.drawRect(playerX - cameraX, playerY - cameraY,
                        playerX + playerSize - cameraX, playerY + playerSize - cameraY, bodyPaint);

                // Аура лечения
                if (regenTimer > 0 && currentHunger >= maxHunger) {
                    canvas.drawRect(playerX - 5 - cameraX, playerY - 5 - cameraY,
                            playerX + playerSize + 5 - cameraX, playerY + playerSize + 5 - cameraY,
                            playerRegenOutlinePaint);
                }

                canvas.restore();

                joystick.draw(canvas);
                drawHud(canvas);
                drawHotbarAndDash(canvas);

                if (isCharWindowOpen) {
                    drawCharacterWindow(canvas);
                } else if (isPaused) {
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
        canvas.drawRoundRect(pauseBtnRect, 14f, 14f, pauseBtnPaint);
        canvas.drawRoundRect(pauseBtnRect, 14f, 14f, pauseBtnBorderPaint);

        float pcx = pauseBtnRect.centerX();
        float pcy = pauseBtnRect.centerY();
        canvas.drawRect(pcx - 16f, pcy - 20f, pcx - 5f, pcy + 20f, textPaint);
        canvas.drawRect(pcx + 5f, pcy - 20f, pcx + 16f, pcy + 20f, textPaint);

        // Тайловая мини-карта всего этажа (показывает комнаты, коридоры, тупики и двери)
        drawMinimap(canvas, pauseBtnRect.right + 14f, 16f, 164f);

        float ringRadius = 38f;
        float strokeW = 9f;
        float rightMargin = 24f;
        float topCenterY = 20f + ringRadius;

        float foodCenterX = screenWidth - rightMargin - ringRadius;
        float hpCenterX = foodCenterX - (ringRadius * 2f + 18f);

        float hpPercent = Math.max(0f, Math.min(1f, currentHp / getMaxHp()));
        Paint currentHpRingPaint = (regenTimer > 0 && currentHunger >= maxHunger) ? hpRegenFillPaint : hpPaint;
        drawCircularStat(canvas, hpCenterX, topCenterY, ringRadius, strokeW, hpPercent, currentHpRingPaint, true);

        float hungerPercent = Math.max(0f, Math.min(1f, currentHunger / maxHunger));
        drawCircularStat(canvas, foodCenterX, topCenterY, ringRadius, strokeW, hungerPercent, hungerPaint, false);

        canvas.drawText("" + kills, screenWidth / 2f, 75f, killPaint);
        canvas.drawText("Этаж " + currentFloor, pauseBtnRect.right + 98f, 206f, textPaint);

        if (statusBannerTimer > 0f && !statusBannerText.isEmpty()) {
            canvas.drawText(statusBannerText, screenWidth / 2f, 162f, textPaint);
        }
    }

    private void drawCircularStat(Canvas canvas, float cx, float cy, float radius, float strokeW,
                                  float percent, Paint progressPaint, boolean isHeart) {
        iconFillPaint.setColor(Color.parseColor("#CC141414"));
        canvas.drawCircle(cx, cy, radius, iconFillPaint);

        iconStrokePaint.setColor(Color.parseColor("#383838"));
        iconStrokePaint.setStrokeWidth(strokeW);
        iconRect.set(cx - radius + strokeW / 2f, cy - radius + strokeW / 2f,
                cx + radius - strokeW / 2f, cy + radius - strokeW / 2f);
        canvas.drawArc(iconRect, 0f, 360f, false, iconStrokePaint);

        float clamped = Math.max(0f, Math.min(1f, percent));
        if (clamped > 0f) {
            iconStrokePaint.setColor(progressPaint.getColor());
            canvas.drawArc(iconRect, -90f, 360f * clamped, false, iconStrokePaint);
        }

        if (isHeart) {
            drawHeartIcon(canvas, cx, cy, radius * 0.92f);
        } else {
            drawDrumstickIcon(canvas, cx, cy, radius * 0.92f);
        }
    }

    private void drawHeartIcon(Canvas canvas, float cx, float cy, float iconSize) {
        float half = iconSize / 2f;
        iconFillPaint.setColor(Color.parseColor("#FF5252"));

        iconPath.reset();
        iconPath.moveTo(cx, cy + half * 0.78f);
        iconPath.cubicTo(
                cx - half * 1.15f, cy + half * 0.10f,
                cx - half * 0.95f, cy - half * 0.85f,
                cx, cy - half * 0.25f
        );
        iconPath.cubicTo(
                cx + half * 0.95f, cy - half * 0.85f,
                cx + half * 1.15f, cy + half * 0.10f,
                cx, cy + half * 0.78f
        );
        iconPath.close();
        canvas.drawPath(iconPath, iconFillPaint);
    }

    private void drawDrumstickIcon(Canvas canvas, float cx, float cy, float iconSize) {
        float half = iconSize / 2f;
        canvas.save();
        canvas.rotate(-35f, cx, cy);

        iconStrokePaint.setColor(Color.parseColor("#EFEBE9"));
        iconStrokePaint.setStrokeWidth(Math.max(3f, iconSize * 0.13f));
        canvas.drawLine(cx, cy + half * 0.12f, cx, cy + half * 0.82f, iconStrokePaint);

        iconDetailPaint.setColor(Color.parseColor("#EFEBE9"));
        canvas.drawCircle(cx - half * 0.12f, cy + half * 0.85f, half * 0.13f, iconDetailPaint);
        canvas.drawCircle(cx + half * 0.12f, cy + half * 0.85f, half * 0.13f, iconDetailPaint);

        iconFillPaint.setColor(Color.parseColor("#FF9800"));
        iconRect.set(cx - half * 0.42f, cy - half * 0.78f, cx + half * 0.42f, cy + half * 0.22f);
        canvas.drawRoundRect(iconRect, half * 0.40f, half * 0.40f, iconFillPaint);

        iconDetailPaint.setColor(Color.parseColor("#FFE082"));
        canvas.drawCircle(cx - half * 0.14f, cy - half * 0.45f, half * 0.11f, iconDetailPaint);

        canvas.restore();
    }

    // --- МИНИ-КАРТА ВСЕГО ЭТАЖА (ПО ТАЙЛАМ КАРТЫ) ---
    private void drawMinimap(Canvas canvas, float left, float top, float mapSize) {
        if (worldMap == null || worldCols <= 0 || worldRows <= 0) return;

        iconRect.set(left, top, left + mapSize, top + mapSize);
        canvas.drawRoundRect(iconRect, 12f, 12f, hudBgPaint);

        canvas.save();
        canvas.clipRect(left, top, left + mapSize, top + mapSize);

        float pad = 8f;
        float innerSize = mapSize - pad * 2f;
        float tileW = innerSize / worldCols;
        float tileH = innerSize / worldRows;

        for (int r = 0; r < worldRows; r++) {
            for (int c = 0; c < worldCols; c++) {
                int cell = worldMap[r][c];
                if (cell == 1) continue;

                float rx = left + pad + c * tileW;
                float ry = top + pad + r * tileH;

                if (isDoorTile[r][c]) {
                    iconFillPaint.setColor(Color.parseColor("#D87D4A"));
                } else if (cell == 2) {
                    // Коридоры и тупики
                    iconFillPaint.setColor(Color.parseColor("#616161"));
                } else {
                    int rId = roomIdMap[r][c];
                    if (rId >= 0 && rId < rooms.size()) {
                        Room rm = rooms.get(rId);
                        if (rId == currentRoomIndex) {
                            iconFillPaint.setColor(Color.parseColor("#4CAF50"));
                        } else if (rm.locked) {
                            iconFillPaint.setColor(Color.parseColor("#E53935"));
                        } else if (rm.cleared) {
                            iconFillPaint.setColor(Color.parseColor("#9E9E9E"));
                        } else {
                            iconFillPaint.setColor(Color.parseColor("#FFB74D"));
                        }
                    } else {
                        iconFillPaint.setColor(Color.parseColor("#9E9E9E"));
                    }
                }
                canvas.drawRect(rx, ry, rx + tileW + 0.4f, ry + tileH + 0.4f, iconFillPaint);
            }
        }

        // Маркеры несобранного лута на мини-карте
        iconDetailPaint.setColor(Color.parseColor("#FFD54F"));
        for (LootDrop drop : lootDrops) {
            float lx = left + pad + ((drop.x + drop.size / 2f) / (worldCols * TILE_SIZE)) * innerSize;
            float ly = top + pad + ((drop.y + drop.size / 2f) / (worldRows * TILE_SIZE)) * innerSize;
            canvas.drawCircle(lx, ly, 2.5f, iconDetailPaint);
        }

        // Точка позиции игрока на мини-карте
        float worldPixelW = worldCols * TILE_SIZE;
        float worldPixelH = worldRows * TILE_SIZE;
        float normX = Math.max(0f, Math.min(1f, (playerX + playerSize / 2f) / worldPixelW));
        float normY = Math.max(0f, Math.min(1f, (playerY + playerSize / 2f) / worldPixelH));
        float px = left + pad + normX * innerSize;
        float py = top + pad + normY * innerSize;

        if (stairsDownTile != null) {
            float sx = left + pad + ((stairsDownTile[1] + 0.5f) / worldCols) * innerSize;
            float sy = top + pad + ((stairsDownTile[0] + 0.5f) / worldRows) * innerSize;
            iconDetailPaint.setColor(isStairTileLocked(stairsDownTile)
                    ? Color.parseColor("#FF5252") : Color.parseColor("#FF9800"));
            canvas.drawRect(sx - 3f, sy - 3f, sx + 3f, sy + 3f, iconDetailPaint);
        }
        if (stairsUpTile != null) {
            float sx = left + pad + ((stairsUpTile[1] + 0.5f) / worldCols) * innerSize;
            float sy = top + pad + ((stairsUpTile[0] + 0.5f) / worldRows) * innerSize;
            iconDetailPaint.setColor(isStairTileLocked(stairsUpTile)
                    ? Color.parseColor("#FF5252") : Color.parseColor("#64B5F6"));
            canvas.drawCircle(sx, sy, 3.2f, iconDetailPaint);
        }

        iconDetailPaint.setColor(Color.WHITE);
        canvas.drawCircle(px, py, 4.2f, iconDetailPaint);

        canvas.restore();

        iconRect.set(left, top, left + mapSize, top + mapSize);
        canvas.drawRoundRect(iconRect, 12f, 12f, pauseBtnBorderPaint);
    }

    // --- ХОТ-БАР И КНОПКА РЫВКА ---
    private void drawHotbarAndDash(Canvas canvas) {
        for (int i = 0; i < HOTBAR_SLOTS; i++) {
            RectF r = hotbarRects[i];
            canvas.drawRoundRect(r, 12f, 12f, slotBgPaint);
            canvas.drawRoundRect(r, 12f, 12f, pauseBtnBorderPaint);

            GameItem item = hotbar[i];
            if (item != null) {
                drawItemGraphic(canvas, item, r);
            } else {
                float textY = r.centerY() - (smallTextPaint.descent() + smallTextPaint.ascent()) / 2f;
                canvas.drawText(String.valueOf(i + 1), r.centerX(), textY, smallTextPaint);
            }
        }

        canvas.drawRoundRect(bagBtnRect, 12f, 12f, menuItemPaint);
        canvas.drawRoundRect(bagBtnRect, 12f, 12f, selectedSlotBorderPaint);
        drawBagIcon(canvas, bagBtnRect);

        boolean ready = dashCooldownTimer <= 0f;
        canvas.drawRoundRect(dashBtnRect, 18f, 18f, ready ? dashReadyPaint : dashCooldownPaint);
        canvas.drawRoundRect(dashBtnRect, 18f, 18f, pauseBtnBorderPaint);

        String dashLabel = ready ? "РЫВОК" : String.format("%.1f", dashCooldownTimer);
        float dashTextY = dashBtnRect.centerY() - (menuTextPaint.descent() + menuTextPaint.ascent()) / 2f;
        canvas.drawText(dashLabel, dashBtnRect.centerX(), dashTextY, menuTextPaint);
    }


    private void drawStaircaseTile(Canvas canvas, float x, float y, float size, boolean isUp, boolean locked) {
        float pad = size * 0.14f;
        iconRect.set(x + pad, y + pad, x + size - pad, y + size - pad);

        // Фон клетки лестницы (уходящий вглубь тёмный проём для спуска или светлый просвет для подъёма)
        iconFillPaint.setColor(isUp ? Color.parseColor("#3E3223") : Color.parseColor("#120D08"));
        canvas.drawRect(iconRect, iconFillPaint);

        int steps = 5;
        float stepH = iconRect.height() / steps;

        for (int i = 0; i < steps; i++) {
            float sy = isUp
                    ? (iconRect.top + i * stepH)
                    : (iconRect.top + i * stepH);
            float inset = isUp
                    ? ((steps - 1 - i) * (iconRect.width() * 0.06f))
                    : (i * (iconRect.width() * 0.06f));

            int shade = isUp
                    ? Color.rgb(195 - i * 18, 152 - i * 15, 92 - i * 10)
                    : Color.rgb(150 - i * 24, 102 - i * 18, 52 - i * 10);
            iconFillPaint.setColor(shade);
            canvas.drawRect(iconRect.left + inset, sy, iconRect.right - inset, sy + stepH - 2f, iconFillPaint);
        }

        // Рамка состояния лестницы (красная при запертой комнате, иначе акцентная)
        iconStrokePaint.setColor(locked
                ? Color.parseColor("#FF5252")
                : (isUp ? Color.parseColor("#90CAF9") : Color.parseColor("#FFB74D")));
        iconStrokePaint.setStrokeWidth(locked ? 5f : 3f);
        canvas.drawRect(iconRect, iconStrokePaint);
    }

    private void drawBagIcon(Canvas canvas, RectF bounds) {
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        float size = Math.min(bounds.width(), bounds.height()) * 0.62f;
        float half = size / 2f;

        iconStrokePaint.setColor(Color.parseColor("#FFD54F"));
        iconStrokePaint.setStrokeWidth(Math.max(3.5f, size * 0.10f));
        iconRect.set(cx - half * 0.34f, cy - half * 0.88f, cx + half * 0.34f, cy - half * 0.36f);
        canvas.drawArc(iconRect, 180f, 180f, false, iconStrokePaint);

        iconFillPaint.setColor(Color.parseColor("#8D6E63"));
        iconRect.set(cx - half * 0.68f, cy - half * 0.45f, cx + half * 0.68f, cy + half * 0.78f);
        canvas.drawRoundRect(iconRect, size * 0.16f, size * 0.16f, iconFillPaint);

        iconFillPaint.setColor(Color.parseColor("#A1887F"));
        iconRect.set(cx - half * 0.68f, cy - half * 0.45f, cx + half * 0.68f, cy + half * 0.05f);
        canvas.drawRoundRect(iconRect, size * 0.14f, size * 0.14f, iconFillPaint);

        iconDetailPaint.setColor(Color.parseColor("#FFD54F"));
        iconRect.set(cx - half * 0.14f, cy - half * 0.08f, cx + half * 0.14f, cy + half * 0.22f);
        canvas.drawRoundRect(iconRect, 3f, 3f, iconDetailPaint);
    }

    // --- ОКНО ПЕРСОНАЖА (ИНВЕНТАРЬ И ХАРАКТЕРИСТИКИ) ---
    private void drawCharacterWindow(Canvas canvas) {
        canvas.drawRect(0, 0, screenWidth, screenHeight, overlayPaint);
        canvas.drawRoundRect(charModalRect, 24f, 24f, menuBoxPaint);
        canvas.drawRoundRect(charModalRect, 24f, 24f, pauseBtnBorderPaint);

        canvas.drawRoundRect(tabInvRect, 12f, 12f, activeCharTab == 0 ? activeTabPaint : menuItemPaint);
        canvas.drawRoundRect(tabInvRect, 12f, 12f, pauseBtnBorderPaint);
        canvas.drawText("Инвентарь", tabInvRect.centerX(), tabInvRect.centerY() + 14f, menuTextPaint);

        canvas.drawRoundRect(tabHeroRect, 12f, 12f, activeCharTab == 1 ? activeTabPaint : menuItemPaint);
        canvas.drawRoundRect(tabHeroRect, 12f, 12f, pauseBtnBorderPaint);
        canvas.drawText("Герой", tabHeroRect.centerX(), tabHeroRect.centerY() + 14f, menuTextPaint);

        canvas.drawRoundRect(closeModalBtnRect, 12f, 12f, lockedDoorPaint);
        canvas.drawRoundRect(closeModalBtnRect, 12f, 12f, pauseBtnBorderPaint);
        canvas.drawText("X", closeModalBtnRect.centerX(), closeModalBtnRect.centerY() + 16f, menuTextPaint);

        if (activeCharTab == 0) {
            canvas.drawText("Ближний бой:", meleeEquipRect.left, meleeEquipRect.top - 8f, smallTextPaint);
            canvas.drawRoundRect(meleeEquipRect, 12f, 12f, slotBgPaint);
            canvas.drawRoundRect(meleeEquipRect, 12f, 12f, pauseBtnBorderPaint);
            if (equippedMelee != null) {
                iconRect.set(meleeEquipRect.left + 8f, meleeEquipRect.top + 8f,
                        meleeEquipRect.left + 72f, meleeEquipRect.bottom - 8f);
                drawItemGraphic(canvas, equippedMelee, iconRect);
                canvas.drawText(equippedMelee.name, meleeEquipRect.left + 82f, meleeEquipRect.centerY() + 10f, smallTextPaint);
            } else {
                canvas.drawText("Пусто", meleeEquipRect.left + 16f, meleeEquipRect.centerY() + 10f, smallTextPaint);
            }

            canvas.drawText("Дальний бой:", rangedEquipRect.left, rangedEquipRect.top - 8f, smallTextPaint);
            canvas.drawRoundRect(rangedEquipRect, 12f, 12f, slotBgPaint);
            canvas.drawRoundRect(rangedEquipRect, 12f, 12f, pauseBtnBorderPaint);
            if (equippedRanged != null) {
                iconRect.set(rangedEquipRect.left + 8f, rangedEquipRect.top + 8f,
                        rangedEquipRect.left + 72f, rangedEquipRect.bottom - 8f);
                drawItemGraphic(canvas, equippedRanged, iconRect);
                canvas.drawText(equippedRanged.name, rangedEquipRect.left + 82f, rangedEquipRect.centerY() + 10f, smallTextPaint);
            } else {
                canvas.drawText("Нет", rangedEquipRect.left + 16f, rangedEquipRect.centerY() + 10f, smallTextPaint);
            }

            for (int i = 0; i < BACKPACK_SLOTS; i++) {
                RectF r = backpackSlotRects[i];
                canvas.drawRoundRect(r, 10f, 10f, slotBgPaint);
                canvas.drawRoundRect(r, 10f, 10f,
                        i == selectedBackpackIndex ? selectedSlotBorderPaint : pauseBtnBorderPaint);

                if (i < backpack.size()) {
                    drawItemGraphic(canvas, backpack.get(i), r);
                }
            }

            if (selectedBackpackIndex >= 0 && selectedBackpackIndex < backpack.size()) {
                GameItem sel = backpack.get(selectedBackpackIndex);
                float infoX = actionPrimaryBtnRect.left;
                float infoY = charModalRect.top + 136f;
                canvas.drawText(sel.name, infoX, infoY, leftTextPaint);
                String stats = (sel.type == ItemType.PERK_SCROLL && sel.perk != null)
                        ? sel.perk.desc
                        : "Сила/Эффект: " + (int) sel.power;
                canvas.drawText(stats, infoX, infoY + 42f, smallTextPaint);

                String primaryLabel = (sel.type == ItemType.MELEE_WEAPON || sel.type == ItemType.RANGED_WEAPON)
                        ? "Надеть" : "Применить";
                drawMenuButton(canvas, actionPrimaryBtnRect, primaryLabel);
                drawMenuButton(canvas, actionHotbarBtnRect, "В хот-бар");
                drawMenuButton(canvas, actionDropBtnRect, "Удалить");
            }
        } else {
            float leftX = charModalRect.left + 36f;
            float y = charModalRect.top + 145f;

            canvas.drawText("БАЗОВЫЕ ХАРАКТЕРИСТИКИ", leftX, y, leftTextPaint);
            y += 52f;
            canvas.drawText("Сила: " + baseStrength + "  (Урон ближнего боя: " + (int) getMeleeDamage() + ")", leftX, y, smallTextPaint);
            y += 42f;
            canvas.drawText("Ловкость: " + baseAgility + "  (Скорость: " + (int) getPlayerSpeed() + ")", leftX, y, smallTextPaint);
            y += 42f;
            canvas.drawText("Живучесть: " + baseVitality + "  (Макс. HP: " + (int) getMaxHp() + ")", leftX, y, smallTextPaint);
            y += 42f;
            canvas.drawText("Сноровка: " + baseSwiftness + "  (Откат рывка: " + String.format("%.1fс", getDashCooldown()) + ")", leftX, y, smallTextPaint);

            y += 68f;
            canvas.drawText("ПОЛУЧЕННЫЕ ПЕРКИ (" + unlockedPerks.size() + ")", leftX, y, leftTextPaint);
            y += 46f;
            if (unlockedPerks.isEmpty()) {
                canvas.drawText("Пока нет перков. Найди свитки в луте зачищенных комнат.", leftX, y, smallTextPaint);
            } else {
                for (PerkType p : unlockedPerks) {
                    if (y > charModalRect.bottom - 30f) break;
                    canvas.drawText("• " + p.title + " — " + p.desc, leftX, y, smallTextPaint);
                    y += 38f;
                }
            }
        }
    }

    // --- МЕНЮ ПАУЗЫ ---
    private void drawPauseMenu(Canvas canvas) {
        canvas.drawRect(0, 0, screenWidth, screenHeight, overlayPaint);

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

    // --- ТИПЫ И КЛАСС ВРАГА ---
    private enum EnemyType {
        RAT("Крыса", 52f, 34f, 195f, 10f, 1000L, Color.parseColor("#A1887F"), 0f, 0L),
        BRUTE("Громила", 74f, 95f, 115f, 22f, 1350L, Color.parseColor("#E53935"), 0f, 0L),
        ARCHER("Стрелок", 58f, 42f, 130f, 12f, 1100L, Color.parseColor("#AB47BC"), TILE_SIZE * 5.2f, 1500L),
        PHANTOM("Призрак", 60f, 48f, 220f, 16f, 950L, Color.parseColor("#29B6F6"), 0f, 0L);

        final String label;
        final float defaultSize;
        final float maxHp;
        final float speed;
        final float contactDamage;
        final long attackCooldownMs;
        final int color;
        final float rangedRange;
        final long rangedCooldownMs;

        EnemyType(String label, float defaultSize, float maxHp, float speed,
                  float contactDamage, long attackCooldownMs, int color,
                  float rangedRange, long rangedCooldownMs) {
            this.label = label;
            this.defaultSize = defaultSize;
            this.maxHp = maxHp;
            this.speed = speed;
            this.contactDamage = contactDamage;
            this.attackCooldownMs = attackCooldownMs;
            this.color = color;
            this.rangedRange = rangedRange;
            this.rangedCooldownMs = rangedCooldownMs;
        }
    }

    private static class Enemy {
        final EnemyType type;
        float x, y;
        float size;
        float hp;
        final float maxHp;
        float speed;
        final float contactDamage;
        final long attackCooldownMs;
        final int color;
        long lastAttackTime = 0;
        long lastRangedTime = 0;

        final int homeRoomId;
        float pathTimer = 0f;
        int targetR = -1;
        int targetC = -1;

        Enemy(float x, float y, float size, float hp, float speed, int homeRoomId) {
            this(EnemyType.BRUTE, x, y, size, hp, speed, 15f, 1000L, Color.parseColor("#F44336"), homeRoomId);
        }

        Enemy(EnemyType type, float x, float y, float size, float hp, float speed,
              float contactDamage, long attackCooldownMs, int color, int homeRoomId) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.size = size;
            this.hp = hp;
            this.maxHp = hp;
            this.speed = speed;
            this.contactDamage = contactDamage;
            this.attackCooldownMs = attackCooldownMs;
            this.color = color;
            this.homeRoomId = homeRoomId;
        }
    }

    private EnemyType pickEnemyTypeForDungeon(boolean inCorridor) {
        int roll = random.nextInt(100);
        if (inCorridor) {
            if (roll < 40) return EnemyType.RAT;
            if (roll < 70) return EnemyType.PHANTOM;
            if (roll < 88) return EnemyType.ARCHER;
            return EnemyType.BRUTE;
        }
        if (currentFloor == 1) {
            if (roll < 35) return EnemyType.RAT;
            if (roll < 65) return EnemyType.BRUTE;
            if (roll < 85) return EnemyType.ARCHER;
            return EnemyType.PHANTOM;
        }
        if (roll < 22) return EnemyType.RAT;
        if (roll < 50) return EnemyType.BRUTE;
        if (roll < 76) return EnemyType.ARCHER;
        return EnemyType.PHANTOM;
    }

    private Enemy createEnemy(EnemyType type, float tileCenterX, float tileCenterY, int homeRoomId, float hpScale) {
        float sz = type.defaultSize;
        float scaledHp = type.maxHp * hpScale;
        float scaledSpeed = type.speed * (1f + Math.min(0.25f, (currentFloor - 1) * 0.03f));
        float scaledDmg = type.contactDamage * (1f + Math.min(0.50f, (currentFloor - 1) * 0.08f));
        float ex = tileCenterX - sz / 2f;
        float ey = tileCenterY - sz / 2f;
        return new Enemy(type, ex, ey, sz, scaledHp, scaledSpeed, scaledDmg, type.attackCooldownMs, type.color, homeRoomId);
    }

}

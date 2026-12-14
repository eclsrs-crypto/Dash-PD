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

    // --- КОНСТАНТЫ МИРА ---
    private final int TILE_SIZE = 120; // Размер одного квадрата карты в пикселях
    private final int GRID_SIZE = 6;   // Каркас секторов 6x6 (как этажи в Shattered Pixel Dungeon)
    private final int MAX_ROOMS = 11;  // Количество комнат на этаже (от 8 до 11)

    private int screenWidth;
    private int screenHeight;

    // --- ПЕРЕМЕНЕННЫЕ КАРТЫ И КОМНАТ ---
    private int worldCols, worldRows;
    private int[][] worldMap;            // 1 - стена, 0 - пол (комнаты и коридоры)
    private boolean[][] roomGrid;        // true - в этом секторе есть комната
    private boolean[][] isDoorTile;      // true - этот тайл является дверью
    private boolean[][] roomCleared;     // true - комната зачищена
    private boolean[][] roomLocked;      // true - двери комнаты заперты
    private int[][] roomEnemyCount;      // Сколько врагов заспавнить в комнате
    private int[][] roomMinR, roomMaxR;  // Реальные границы комнаты по строкам (включительно)
    private int[][] roomMinC, roomMaxC;  // Реальные границы комнаты по столбцам (включительно)

    private int currentRoomR = -1, currentRoomC = -1; // В какой комнате сейчас игрок
    private float cameraX, cameraY;      // Позиция камеры
    private float cameraZoom = 1.0f;     // Текущий масштаб камеры (1.0f = 100%)
    private float minCameraZoom = 0.40f; // Лимит отдаления (до 60% меньше базового масштаба)
    private float maxCameraZoom = 1.20f; // Лимит приближения (до 20% больше базового масштаба)
    private ScaleGestureDetector scaleGestureDetector;
    private boolean isPinchZooming = false;

    // --- НАСТРОЙКИ ОТРИСОВКИ (КИСТИ) ---
    private final Paint bgPaint = new Paint();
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

        Projectile(float x, float y, float vx, float vy, float radius, float damage, float life) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.radius = radius;
            this.damage = damage;
            this.life = life;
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

        for (int i = 0; i < HOTBAR_SLOTS; i++) {
            hotbarRects[i] = new RectF();
        }
        for (int i = 0; i < BACKPACK_SLOTS; i++) {
            backpackSlotRects[i] = new RectF();
        }

        // Настройка цветов
        bgPaint.setColor(Color.parseColor("#1A1A1A"));
        gridPaint.setColor(Color.parseColor("#2A2A2A"));
        gridPaint.setStrokeWidth(1f);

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
                // Ограничение за один жест: не более +20% (1.20f) приближения и не более -60% (0.40f) отдаления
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
            // Оружие ближнего боя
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
            // Оружие дальнего боя
            if (random.nextBoolean()) {
                return new GameItem("Короткий лук", "Лук", ItemType.RANGED_WEAPON,
                        Color.parseColor("#A5D6A7"), 22f, 650L, TILE_SIZE * 5.5f, null);
            } else {
                return new GameItem("Арбалет", "Арб", ItemType.RANGED_WEAPON,
                        Color.parseColor("#CE93D8"), 36f, 950L, TILE_SIZE * 6.5f, null);
            }
        } else if (roll < 80) {
            // Свиток перка
            PerkType[] perks = PerkType.values();
            PerkType picked = perks[random.nextInt(perks.length)];
            return new GameItem("Свиток: " + picked.title, "Перк", ItemType.PERK_SCROLL,
                    Color.parseColor("#FFD54F"), 0f, 0L, 0f, picked);
        } else {
            // Расходник
            if (random.nextBoolean()) {
                return new GameItem("Зелье лечения", "HP+45", ItemType.CONSUMABLE,
                        Color.parseColor("#EF5350"), 45f, 0L, 0f, null);
            } else {
                return new GameItem("Сытный паёк", "Еда+40", ItemType.CONSUMABLE,
                        Color.parseColor("#FFA726"), 40f, 0L, 0f, null);
            }
        }
    }

    private void spawnRoomLoot(int roomR, int roomC) {
        float centerR = (roomMinR[roomR][roomC] + roomMaxR[roomR][roomC] + 1) / 2f;
        float centerC = (roomMinC[roomR][roomC] + roomMaxC[roomR][roomC] + 1) / 2f;
        float centerX = centerC * TILE_SIZE - 30f;
        float centerY = centerR * TILE_SIZE - 30f;
        lootDrops.add(new LootDrop(centerX, centerY, 60f, generateRandomLoot()));
        showBanner("Комната зачищена! Появился лут");
    }

    private boolean addItemToBackpack(GameItem item) {
        if (backpack.size() >= BACKPACK_SLOTS) {
            showBanner("Рюкзак полон!");
            return false;
        }
        backpack.add(item);
        // Автоматически кладём расходники в свободный слот хот-бара, если такой есть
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

        int startR = 2, startC = 2;
        float startCenterR = (roomMinR[startR][startC] + roomMaxR[startR][startC] + 1) / 2f;
        float startCenterC = (roomMinC[startR][startC] + roomMaxC[startR][startC] + 1) / 2f;
        playerX = startCenterC * TILE_SIZE - playerSize / 2f;
        playerY = startCenterR * TILE_SIZE - playerSize / 2f;
        facingX = 1f;
        facingY = 0f;

        currentRoomR = startR;
        currentRoomC = startC;

        initStartingGear();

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
        enemies.clear();
        isGameOver = false;
        isPaused = false;
        isCharWindowOpen = false;
        isPinchZooming = false;
        cameraZoom = 1.0f;
        minCameraZoom = 0.40f;
        maxCameraZoom = 1.20f;
        joystickPointerId = MotionEvent.INVALID_POINTER_ID;
        pendingReset = false;

        spawnFood();
    }

    // --- ГЕНЕРАЦИЯ ПОДЗЕМЕЛЬЯ В СТИЛЕ SHATTERED PIXEL DUNGEON ---
    private void generateDungeon() {
        // Фиксированное большое игровое поле (как этажи SPD), внутри которого комнаты имеют разную форму и соединяются коридорами
        worldCols = 42;
        worldRows = 42;
        worldMap = new int[worldRows][worldCols];
        isDoorTile = new boolean[worldRows][worldCols];

        for (int r = 0; r < worldRows; r++) {
            for (int c = 0; c < worldCols; c++) {
                worldMap[r][c] = 1;
            }
        }

        roomGrid = new boolean[GRID_SIZE][GRID_SIZE];
        roomCleared = new boolean[GRID_SIZE][GRID_SIZE];
        roomLocked = new boolean[GRID_SIZE][GRID_SIZE];
        roomEnemyCount = new int[GRID_SIZE][GRID_SIZE];
        roomMinR = new int[GRID_SIZE][GRID_SIZE];
        roomMaxR = new int[GRID_SIZE][GRID_SIZE];
        roomMinC = new int[GRID_SIZE][GRID_SIZE];
        roomMaxC = new int[GRID_SIZE][GRID_SIZE];

        int targetRooms = Math.min(MAX_ROOMS, 8 + random.nextInt(4)); // 8-11 комнат на этаже
        int startR = 2, startC = 2;
        roomGrid[startR][startC] = true;
        roomCleared[startR][startC] = true;

        List<int[]> connectedRooms = new ArrayList<>();
        connectedRooms.add(new int[]{startR, startC});

        Queue<int[]> q = new LinkedList<>();
        q.add(new int[]{startR, startC});
        int count = 1;

        int[][] dirs = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};

        // Строим связный граф комнат на каркасе GRID_SIZE x GRID_SIZE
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
                    connectedRooms.add(new int[]{nr, nc});
                    roomEnemyCount[nr][nc] = 1 + random.nextInt(6); // 1-6 врагов в комнате
                    count++;
                    if (count >= targetRooms) break;
                }
            }
        }

        // Размещаем комнаты разных размеров и форм внутри большого каркаса
        float sectorW = (worldCols - 4f) / GRID_SIZE;
        float sectorH = (worldRows - 4f) / GRID_SIZE;

        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                if (!roomGrid[r][c]) continue;

                // Небольшие и средние комнаты (5..8 тайлов по ширине и высоте)
                int w = 5 + random.nextInt(4);
                int h = 5 + random.nextInt(4);

                int secStartC = 2 + Math.round(c * sectorW);
                int secEndC = Math.min(worldCols - 3, 2 + Math.round((c + 1) * sectorW) - 1);
                int secStartR = 2 + Math.round(r * sectorH);
                int secEndR = Math.min(worldRows - 3, 2 + Math.round((r + 1) * sectorH) - 1);

                int maxOffsetC = Math.max(0, (secEndC - secStartC + 1) - w);
                int maxOffsetR = Math.max(0, (secEndR - secStartR + 1) - h);

                int minC = secStartC + (maxOffsetC > 0 ? random.nextInt(maxOffsetC + 1) : 0);
                int minR = secStartR + (maxOffsetR > 0 ? random.nextInt(maxOffsetR + 1) : 0);
                int maxC = Math.min(worldCols - 3, minC + w - 1);
                int maxR = Math.min(worldRows - 3, minR + h - 1);

                roomMinC[r][c] = minC;
                roomMaxC[r][c] = maxC;
                roomMinR[r][c] = minR;
                roomMaxR[r][c] = maxR;

                carveRoomShape(minR, maxR, minC, maxC, r == startR && c == startC);
            }
        }

        // Соединяем комнаты коридорами шириной в 1 тайл с изгибами и дверями
        boolean[][] corridorConnected = new boolean[GRID_SIZE][GRID_SIZE];
        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                if (!roomGrid[r][c]) continue;
                if (c + 1 < GRID_SIZE && roomGrid[r][c + 1]) {
                    carveCorridorBetweenRooms(r, c, r, c + 1);
                    corridorConnected[r][c] = true;
                }
                if (r + 1 < GRID_SIZE && roomGrid[r + 1][c]) {
                    carveCorridorBetweenRooms(r, c, r + 1, c);
                }
            }
        }

        // Добавляем 1-2 дополнительных коридора между соседними комнатами для петель и обходов в стиле SPD
        int extraLoops = 0;
        for (int r = 0; r < GRID_SIZE && extraLoops < 2; r++) {
            for (int c = 0; c < GRID_SIZE && extraLoops < 2; c++) {
                if (!roomGrid[r][c]) continue;
                if (r + 1 < GRID_SIZE && roomGrid[r + 1][c] && random.nextInt(100) < 35) {
                    carveCorridorBetweenRooms(r, c, r + 1, c);
                    extraLoops++;
                }
            }
        }
    }

    private void carveRoomShape(int minR, int maxR, int minC, int maxC, boolean isStartRoom) {
        int h = maxR - minR + 1;
        int w = maxC - minC + 1;
        int shapeType = isStartRoom ? 0 : random.nextInt(4);

        for (int r = minR; r <= maxR; r++) {
            for (int c = minC; c <= maxC; c++) {
                boolean cutCorner = false;
                if (shapeType == 1 && w >= 6 && h >= 6) {
                    // Скошенные углы (восьмиугольная/ромбовидная комната)
                    if ((r == minR || r == maxR) && (c == minC || c == maxC)) {
                        cutCorner = true;
                    }
                } else if (shapeType == 2 && w >= 6 && h >= 6) {
                    // Срезан один угол — Г-образная/нестандартная комната
                    if (r == minR && c == maxC) {
                        cutCorner = true;
                    }
                }

                if (!cutCorner) {
                    worldMap[r][c] = 0;
                }
            }
        }

        // В некоторых комнатах среднего размера добавляем 1 внутреннюю колонну в центре (не блокирует проходы)
        if (!isStartRoom && shapeType == 3 && w >= 6 && h >= 6) {
            int pillarR = (minR + maxR) / 2;
            int pillarC = (minC + maxC) / 2;
            worldMap[pillarR][pillarC] = 1;
        }
    }

    private void carveCorridorBetweenRooms(int r1, int c1, int r2, int c2) {
        int startR = (roomMinR[r1][c1] + roomMaxR[r1][c1]) / 2;
        int startC = (roomMinC[r1][c1] + roomMaxC[r1][c1]) / 2;
        int endR = (roomMinR[r2][c2] + roomMaxR[r2][c2]) / 2;
        int endC = (roomMinC[r2][c2] + roomMaxC[r2][c2]) / 2;

        // Находим точку выхода из первой комнаты вдоль направления к второй комнате
        int exitR = startR;
        int exitC = startC;
        if (c2 > c1) {
            exitC = roomMaxC[r1][c1];
            exitR = clampInt(endR, roomMinR[r1][c1] + 1, roomMaxR[r1][c1] - 1);
        } else if (c2 < c1) {
            exitC = roomMinC[r1][c1];
            exitR = clampInt(endR, roomMinR[r1][c1] + 1, roomMaxR[r1][c1] - 1);
        } else if (r2 > r1) {
            exitR = roomMaxR[r1][c1];
            exitC = clampInt(endC, roomMinC[r1][c1] + 1, roomMaxC[r1][c1] - 1);
        } else if (r2 < r1) {
            exitR = roomMinR[r1][c1];
            exitC = clampInt(endC, roomMinC[r1][c1] + 1, roomMaxC[r1][c1] - 1);
        }

        // Находим точку входа во вторую комнату
        int enterR = endR;
        int enterC = endC;
        if (c2 > c1) {
            enterC = roomMinC[r2][c2];
            enterR = clampInt(exitR, roomMinR[r2][c2] + 1, roomMaxR[r2][c2] - 1);
        } else if (c2 < c1) {
            enterC = roomMaxC[r2][c2];
            enterR = clampInt(exitR, roomMinR[r2][c2] + 1, roomMaxR[r2][c2] - 1);
        } else if (r2 > r1) {
            enterR = roomMinR[r2][c2];
            enterC = clampInt(exitC, roomMinC[r2][c2] + 1, roomMaxC[r2][c2] - 1);
        } else if (r2 < r1) {
            enterR = roomMaxR[r2][c2];
            enterC = clampInt(exitC, roomMinC[r2][c2] + 1, roomMaxC[r2][c2] - 1);
        }

        // Шаг наружу от стен обеих комнат, чтобы коридор шёл по пустому пространству
        int pathStartR = exitR;
        int pathStartC = exitC;
        if (c2 > c1) pathStartC = exitC + 1;
        else if (c2 < c1) pathStartC = exitC - 1;
        else if (r2 > r1) pathStartR = exitR + 1;
        else if (r2 < r1) pathStartR = exitR - 1;

        int pathEndR = enterR;
        int pathEndC = enterC;
        if (c2 > c1) pathEndC = enterC - 1;
        else if (c2 < c1) pathEndC = enterC + 1;
        else if (r2 > r1) pathEndR = enterR - 1;
        else if (r2 < r1) pathEndR = enterR + 1;

        // Прокладываем коридор шириной в 1 тайл с изгибом посередине
        int midR = (pathStartR + pathEndR) / 2;
        int midC = (pathStartC + pathEndC) / 2;

        carveLine(pathStartR, pathStartC, pathStartR, midC);
        carveLine(pathStartR, midC, pathEndR, midC);
        carveLine(pathEndR, midC, pathEndR, pathEndC);

        // Двери на границах комнат
        if (inBounds(exitR, exitC)) {
            worldMap[exitR][exitC] = 0;
            isDoorTile[exitR][exitC] = true;
        }
        if (inBounds(enterR, enterC)) {
            worldMap[enterR][enterC] = 0;
            isDoorTile[enterR][enterC] = true;
        }
    }

    private void carveLine(int rA, int cA, int rB, int cB) {
        int r = rA;
        int c = cA;
        while (r != rB) {
            if (inBounds(r, c)) worldMap[r][c] = 0;
            r += (rB > r) ? 1 : -1;
        }
        while (c != cB) {
            if (inBounds(r, c)) worldMap[r][c] = 0;
            c += (cB > c) ? 1 : -1;
        }
        if (inBounds(rB, cB)) worldMap[rB][cB] = 0;
    }

    private boolean inBounds(int r, int c) {
        return r >= 1 && r < worldRows - 1 && c >= 1 && c < worldCols - 1;
    }

    private int clampInt(int val, int min, int max) {
        if (min > max) return (min + max) / 2;
        return Math.max(min, Math.min(max, val));
    }

    // --- СПАВН ВРАГОВ В КОМНАТЕ ---
    private void spawnRoomEnemies(int roomR, int roomC, int count) {
        int minR = roomMinR[roomR][roomC];
        int maxR = roomMaxR[roomR][roomC];
        int minC = roomMinC[roomR][roomC];
        int maxC = roomMaxC[roomR][roomC];
        int spanR = Math.max(1, maxR - minR + 1);
        int spanC = Math.max(1, maxC - minC + 1);

        for (int i = 0; i < count; i++) {
            int attempts = 0;
            while (attempts < 50) {
                attempts++;
                int tr = minR + random.nextInt(spanR);
                int tc = minC + random.nextInt(spanC);

                float eX = tc * TILE_SIZE + (TILE_SIZE - 60f) / 2f;
                float eY = tr * TILE_SIZE + (TILE_SIZE - 60f) / 2f;

                if (worldMap[tr][tc] == 0 && !isDoorTile[tr][tc]
                        && Math.hypot(eX - playerX, eY - playerY) > TILE_SIZE * 2) {
                    enemies.add(new Enemy(eX, eY, 60f, 50f, 150f));
                    break;
                }
            }
        }
    }

    // --- СПАВН ЕДЫ ---
    private void spawnFood() {
        int c = 1, r = 1;
        int attempts = 0;
        while (attempts < 120) {
            attempts++;
            int roomR = random.nextInt(GRID_SIZE);
            int roomC = random.nextInt(GRID_SIZE);
            if (!roomGrid[roomR][roomC]) continue;

            int spanR = Math.max(1, roomMaxR[roomR][roomC] - roomMinR[roomR][roomC] + 1);
            int spanC = Math.max(1, roomMaxC[roomR][roomC] - roomMinC[roomR][roomC] + 1);
            r = roomMinR[roomR][roomC] + random.nextInt(spanR);
            c = roomMinC[roomR][roomC] + random.nextInt(spanC);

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
                            lootDrops.add(new LootDrop(playerX, playerY, 54f, sel));
                            removeItemEverywhere(sel);
                            showBanner("Выброшено: " + sel.name);
                        }
                    }
                }
            }
            return true;
        }

        // 1. Обрабатываем нажатие любым пальцем (первым или вторым, пока первый держит джойстик)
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

            // Если нажатие не попало в HUD-кнопки и джойстик свободен — закрепляем этот палец за джойстиком
            if (joystickPointerId == MotionEvent.INVALID_POINTER_ID) {
                joystickPointerId = event.getPointerId(actionIndex);
                forwardJoystickSingleTouch(event, MotionEvent.ACTION_DOWN, touchX, touchY);
            } else if (event.getPointerCount() >= 2 && Math.hypot(joystick.getDirX(), joystick.getDirY()) <= 0.05f) {
                // Второй палец коснулся экрана, пока джойстик не сдвинут — освобождаем джойстик для жеста масштабирования
                joystickPointerId = MotionEvent.INVALID_POINTER_ID;
                forwardJoystickSingleTouch(event, MotionEvent.ACTION_UP, 0f, 0f);
                scaleGestureDetector.onTouchEvent(event);
            }
            return true;
        }

        // Масштабирование двумя пальцами доступно только когда джойстик не активен (не зажат и не движет персонажа)
        boolean joystickMoving = Math.hypot(joystick.getDirX(), joystick.getDirY()) > 0.05f;
        if (joystickPointerId == MotionEvent.INVALID_POINTER_ID && !joystickMoving) {
            scaleGestureDetector.onTouchEvent(event);
        } else {
            isPinchZooming = false;
        }

        // 2. Перемещение пальцев — обновляем джойстик по закреплённому пальцу, если не идёт жест масштабирования двумя пальцами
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

        // 3. Отпускание пальца — сбрасываем джойстик только если отпущен именно палец джойстика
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

        // Обновление снарядов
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
            if (hit) {
                projectiles.remove(i);
            }
        }

        // --- ФИКС ДВЕРЕЙ (ЛОГИКА КОМНАТ) ---
        int pCol = (int) ((playerX + playerSize / 2) / TILE_SIZE);
        int pRow = (int) ((playerY + playerSize / 2) / TILE_SIZE);

        int checkRoomC = -1;
        int checkRoomR = -1;

        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                if (!roomGrid[r][c]) continue;
                if (pRow >= roomMinR[r][c] && pRow <= roomMaxR[r][c] &&
                    pCol >= roomMinC[r][c] && pCol <= roomMaxC[r][c]) {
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
                    roomLocked[currentRoomR][currentRoomC] = true;
                    spawnRoomEnemies(currentRoomR, currentRoomC, roomEnemyCount[currentRoomR][currentRoomC]);
                }
            }
        }

        // Проверка на зачистку комнаты и спавн лута
        if (currentRoomR >= 0 && currentRoomR < GRID_SIZE && currentRoomC >= 0 && currentRoomC < GRID_SIZE) {
            if (roomLocked[currentRoomR][currentRoomC] && enemies.isEmpty()) {
                roomLocked[currentRoomR][currentRoomC] = false;
                roomCleared[currentRoomR][currentRoomC] = true;
                spawnRoomLoot(currentRoomR, currentRoomC);
            }
        }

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

                if (dashActiveTimer <= 0f && currentTime - e.lastAttackTime >= 1000) {
                    e.lastAttackTime = currentTime;
                    currentHp -= 15f;
                }
            }
        }

        // Подбор лута из комнат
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
        if (playerX < foodX + foodSize && playerX + playerSize > foodX &&
            playerY < foodY + foodSize && playerY + playerSize > foodY) {

            currentHunger = Math.min(maxHunger, currentHunger + 30f);
            if (currentHunger >= maxHunger) {
                regenTimer = regenDuration;
            }
            spawnFood();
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
                // Рукоять молота по диагонали + тяжёлый боёк
                iconStrokePaint.setColor(Color.parseColor("#A1887F"));
                canvas.drawLine(cx - half * 0.75f, cy + half * 0.75f, cx + half * 0.35f, cy - half * 0.35f, iconStrokePaint);

                canvas.save();
                canvas.rotate(-45f, cx + half * 0.35f, cy - half * 0.35f);
                iconRect.set(cx + half * 0.05f, cy - half * 0.75f, cx + half * 0.65f, cy + half * 0.05f);
                canvas.drawRoundRect(iconRect, 5f, 5f, iconFillPaint);
                canvas.restore();
            } else {
                // Меч / кинжал по диагонали с гардой и рукоятью
                float bladeScale = item.name.contains("кинжал") ? 0.68f : 0.90f;
                canvas.drawLine(cx - half * 0.45f, cy + half * 0.45f,
                        cx + half * bladeScale, cy - half * bladeScale, iconStrokePaint);
                // Гарда
                iconStrokePaint.setColor(Color.parseColor("#FFD54F"));
                canvas.drawLine(cx - half * 0.62f, cy + half * 0.08f,
                        cx - half * 0.08f, cy + half * 0.62f, iconStrokePaint);
                // Рукоять
                iconStrokePaint.setColor(Color.parseColor("#8D6E63"));
                canvas.drawLine(cx - half * 0.45f, cy + half * 0.45f,
                        cx - half * 0.78f, cy + half * 0.78f, iconStrokePaint);
            }
        } else if (item.type == ItemType.RANGED_WEAPON) {
            if (item.name.contains("Арбалет")) {
                // Ложе арбалета + дуга + тетива
                iconStrokePaint.setColor(Color.parseColor("#8D6E63"));
                canvas.drawLine(cx - half * 0.70f, cy + half * 0.70f, cx + half * 0.60f, cy - half * 0.60f, iconStrokePaint);
                iconStrokePaint.setColor(item.color);
                iconRect.set(cx - half * 0.40f, cy - half * 0.85f, cx + half * 0.85f, cy + half * 0.40f);
                canvas.drawArc(iconRect, -135f, 180f, false, iconStrokePaint);
                iconStrokePaint.setColor(Color.LTGRAY);
                iconStrokePaint.setStrokeWidth(Math.max(2f, size * 0.05f));
                canvas.drawLine(cx - half * 0.22f, cy - half * 0.68f, cx + half * 0.68f, cy + half * 0.22f, iconStrokePaint);
            } else {
                // Дуга лука + тетива + стрела
                iconRect.set(cx - half * 0.75f, cy - half * 0.80f, cx + half * 0.55f, cy + half * 0.80f);
                canvas.drawArc(iconRect, -90f, 180f, false, iconStrokePaint);
                iconStrokePaint.setColor(Color.LTGRAY);
                iconStrokePaint.setStrokeWidth(Math.max(2f, size * 0.05f));
                canvas.drawLine(cx - half * 0.10f, cy - half * 0.80f, cx - half * 0.10f, cy + half * 0.80f, iconStrokePaint);
                canvas.drawLine(cx - half * 0.55f, cy, cx + half * 0.80f, cy, iconStrokePaint);
            }
        } else if (item.type == ItemType.CONSUMABLE) {
            if (isFoodConsumable(item)) {
                // Хрустящий сухарь / паёк с текстурой
                iconRect.set(cx - half * 0.78f, cy - half * 0.55f, cx + half * 0.78f, cy + half * 0.55f);
                canvas.drawRoundRect(iconRect, size * 0.22f, size * 0.22f, iconFillPaint);
                iconDetailPaint.setColor(Color.parseColor("#6D4C41"));
                canvas.drawCircle(cx - half * 0.30f, cy - half * 0.12f, size * 0.06f, iconDetailPaint);
                canvas.drawCircle(cx + half * 0.25f, cy + half * 0.15f, size * 0.06f, iconDetailPaint);
                canvas.drawCircle(cx + half * 0.05f, cy - half * 0.20f, size * 0.05f, iconDetailPaint);
            } else {
                // Колба зелья лечения с горлышком и пробкой
                canvas.drawCircle(cx, cy + half * 0.18f, half * 0.62f, iconFillPaint);
                iconRect.set(cx - half * 0.22f, cy - half * 0.65f, cx + half * 0.22f, cy - half * 0.25f);
                canvas.drawRect(iconRect, iconFillPaint);
                iconDetailPaint.setColor(Color.parseColor("#D7CCC8"));
                iconRect.set(cx - half * 0.26f, cy - half * 0.82f, cx + half * 0.26f, cy - half * 0.62f);
                canvas.drawRoundRect(iconRect, 3f, 3f, iconDetailPaint);
                // Белый крест лечения на флаконе
                iconDetailPaint.setColor(Color.WHITE);
                canvas.drawRect(cx - half * 0.09f, cy - half * 0.05f, cx + half * 0.09f, cy + half * 0.41f, iconDetailPaint);
                canvas.drawRect(cx - half * 0.23f, cy + half * 0.09f, cx + half * 0.23f, cy + half * 0.27f, iconDetailPaint);
            }
        } else if (item.type == ItemType.PERK_SCROLL) {
            // Свиток перка с валиками сверху/снизу и печатью
            iconRect.set(cx - half * 0.55f, cy - half * 0.65f, cx + half * 0.55f, cy + half * 0.65f);
            canvas.drawRoundRect(iconRect, 6f, 6f, iconFillPaint);
            iconDetailPaint.setColor(Color.parseColor("#FFF8E1"));
            iconRect.set(cx - half * 0.66f, cy - half * 0.78f, cx + half * 0.66f, cy - half * 0.54f);
            canvas.drawRoundRect(iconRect, 6f, 6f, iconDetailPaint);
            iconRect.set(cx - half * 0.66f, cy + half * 0.54f, cx + half * 0.66f, cy + half * 0.78f);
            canvas.drawRoundRect(iconRect, 6f, 6f, iconDetailPaint);
            // Красная сургучная печать в центре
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

                // Ограничение отрисовки (только то, что видно)
                int startCol = Math.max(0, (int) (cameraX / TILE_SIZE));
                int endCol = Math.min(worldCols - 1, (int) ((cameraX + viewWorldW) / TILE_SIZE));
                int startRow = Math.max(0, (int) (cameraY / TILE_SIZE));
                int endRow = Math.min(worldRows - 1, (int) ((cameraY + viewWorldH) / TILE_SIZE));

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

                // Лут в комнатах (с графической иконкой предмета)
                for (LootDrop drop : lootDrops) {
                    float lx = drop.x - cameraX;
                    float ly = drop.y - cameraY;
                    iconRect.set(lx, ly, lx + drop.size, ly + drop.size);
                    canvas.drawRoundRect(iconRect, 12f, 12f, slotBgPaint);
                    canvas.drawRoundRect(iconRect, 12f, 12f, selectedSlotBorderPaint);
                    drawItemGraphic(canvas, drop.item, iconRect);
                }

                // Враги
                for (Enemy e : enemies) {
                    canvas.drawRect(e.x - cameraX, e.y - cameraY,
                            e.x + e.size - cameraX, e.y + e.size - cameraY, enemyPaint);
                }

                // Снаряды
                for (Projectile p : projectiles) {
                    canvas.drawCircle(p.x - cameraX, p.y - cameraY, p.radius, projectilePaint);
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

    // --- ИНТЕРФЕЙС (HUD: КРУГЛЫЕ ПОЛОСКИ HP/FOOD В ВЕРХНЕМ ПРАВОМ УГЛУ И МИНИ-КАРТА В ВЕРХНЕМ ЛЕВОМ) ---
    private void drawHud(Canvas canvas) {
        // Кнопка паузы рядом с мини-картой в верхнем левом углу
        canvas.drawRoundRect(pauseBtnRect, 14f, 14f, pauseBtnPaint);
        canvas.drawRoundRect(pauseBtnRect, 14f, 14f, pauseBtnBorderPaint);

        float pcx = pauseBtnRect.centerX();
        float pcy = pauseBtnRect.centerY();
        canvas.drawRect(pcx - 16f, pcy - 20f, pcx - 5f, pcy + 20f, textPaint);
        canvas.drawRect(pcx + 5f, pcy - 20f, pcx + 16f, pcy + 20f, textPaint);

        // Мини-карта в верхнем левом углу (правее кнопки паузы)
        drawMinimap(canvas, pauseBtnRect.right + 14f, 16f, 150f);

        // Круглые полоски здоровья и голода в верхнем правом углу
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

        // Счётчик убийств по центру сверху
        canvas.drawText("" + kills, screenWidth / 2f, 75f, killPaint);

        // Баннер уведомлений о луте / действиях
        if (statusBannerTimer > 0f && !statusBannerText.isEmpty()) {
            canvas.drawText(statusBannerText, screenWidth / 2f, 162f, textPaint);
        }
    }

    private void drawCircularStat(Canvas canvas, float cx, float cy, float radius, float strokeW,
                                  float percent, Paint progressPaint, boolean isHeart) {
        // Тёмный круг-подложка
        iconFillPaint.setColor(Color.parseColor("#CC141414"));
        canvas.drawCircle(cx, cy, radius, iconFillPaint);

        // Фоновое кольцо
        iconStrokePaint.setColor(Color.parseColor("#383838"));
        iconStrokePaint.setStrokeWidth(strokeW);
        iconRect.set(cx - radius + strokeW / 2f, cy - radius + strokeW / 2f,
                cx + radius - strokeW / 2f, cy + radius - strokeW / 2f);
        canvas.drawArc(iconRect, 0f, 360f, false, iconStrokePaint);

        // Прогресс по дуге (начиная сверху, -90 град.)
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

        // Косточка снизу
        iconStrokePaint.setColor(Color.parseColor("#EFEBE9"));
        iconStrokePaint.setStrokeWidth(Math.max(3f, iconSize * 0.13f));
        canvas.drawLine(cx, cy + half * 0.12f, cx, cy + half * 0.82f, iconStrokePaint);

        iconDetailPaint.setColor(Color.parseColor("#EFEBE9"));
        canvas.drawCircle(cx - half * 0.12f, cy + half * 0.85f, half * 0.13f, iconDetailPaint);
        canvas.drawCircle(cx + half * 0.12f, cy + half * 0.85f, half * 0.13f, iconDetailPaint);

        // Мякоть куриной ножки сверху
        iconFillPaint.setColor(Color.parseColor("#FF9800"));
        iconRect.set(cx - half * 0.42f, cy - half * 0.78f, cx + half * 0.42f, cy + half * 0.22f);
        canvas.drawRoundRect(iconRect, half * 0.40f, half * 0.40f, iconFillPaint);

        // Блик на мякоти
        iconDetailPaint.setColor(Color.parseColor("#FFE082"));
        canvas.drawCircle(cx - half * 0.14f, cy - half * 0.45f, half * 0.11f, iconDetailPaint);

        canvas.restore();
    }

    private void drawMinimap(Canvas canvas, float left, float top, float mapSize) {
        if (worldMap == null || worldCols <= 0 || worldRows <= 0) return;

        iconRect.set(left, top, left + mapSize, top + mapSize);
        canvas.drawRoundRect(iconRect, 12f, 12f, hudBgPaint);

        canvas.save();
        canvas.clipRect(left, top, left + mapSize, top + mapSize);

        float pad = 8f;
        float innerSize = mapSize - pad * 2f;
        float scaleX = innerSize / worldCols;
        float scaleY = innerSize / worldRows;
        float tileScale = Math.min(scaleX, scaleY);
        float drawW = worldCols * tileScale;
        float drawH = worldRows * tileScale;
        float offsetX = left + pad + (innerSize - drawW) / 2f;
        float offsetY = top + pad + (innerSize - drawH) / 2f;

        // Коридоры и пол на мини-карте
        iconFillPaint.setColor(Color.parseColor("#616161"));
        for (int r = 0; r < worldRows; r++) {
            for (int c = 0; c < worldCols; c++) {
                if (worldMap[r][c] == 0 && !isDoorTile[r][c]) {
                    float tx = offsetX + c * tileScale;
                    float ty = offsetY + r * tileScale;
                    canvas.drawRect(tx, ty, tx + tileScale + 0.5f, ty + tileScale + 0.5f, iconFillPaint);
                }
            }
        }

        // Комнаты с учётом их реальных размеров и состояния
        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                if (!roomGrid[r][c]) continue;
                float rx1 = offsetX + roomMinC[r][c] * tileScale;
                float ry1 = offsetY + roomMinR[r][c] * tileScale;
                float rx2 = offsetX + (roomMaxC[r][c] + 1) * tileScale;
                float ry2 = offsetY + (roomMaxR[r][c] + 1) * tileScale;

                if (r == currentRoomR && c == currentRoomC) {
                    iconFillPaint.setColor(Color.parseColor("#4CAF50"));
                } else if (roomLocked[r][c]) {
                    iconFillPaint.setColor(Color.parseColor("#E53935"));
                } else if (roomCleared[r][c]) {
                    iconFillPaint.setColor(Color.parseColor("#9E9E9E"));
                } else {
                    iconFillPaint.setColor(Color.parseColor("#FFB74D"));
                }
                iconRect.set(rx1, ry1, rx2, ry2);
                canvas.drawRect(iconRect, iconFillPaint);
            }
        }

        // Двери на мини-карте
        boolean lockedInCurrentRoom = currentRoomR >= 0 && currentRoomR < GRID_SIZE
                && currentRoomC >= 0 && currentRoomC < GRID_SIZE
                && roomLocked[currentRoomR][currentRoomC];
        iconFillPaint.setColor(lockedInCurrentRoom ? Color.parseColor("#FF5252") : Color.parseColor("#D7CCC8"));
        for (int r = 0; r < worldRows; r++) {
            for (int c = 0; c < worldCols; c++) {
                if (isDoorTile[r][c]) {
                    float dx = offsetX + c * tileScale;
                    float dy = offsetY + r * tileScale;
                    canvas.drawRect(dx - 0.5f, dy - 0.5f, dx + tileScale + 1f, dy + tileScale + 1f, iconFillPaint);
                }
            }
        }

        // Точка позиции игрока на мини-карте
        float worldPixelW = worldCols * TILE_SIZE;
        float worldPixelH = worldRows * TILE_SIZE;
        float normX = Math.max(0f, Math.min(1f, (playerX + playerSize / 2f) / worldPixelW));
        float normY = Math.max(0f, Math.min(1f, (playerY + playerSize / 2f) / worldPixelH));
        float px = offsetX + normX * drawW;
        float py = offsetY + normY * drawH;

        iconDetailPaint.setColor(Color.WHITE);
        canvas.drawCircle(px, py, 4.5f, iconDetailPaint);

        canvas.restore();

        // Рамка мини-карты поверх содержимого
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

        // Кнопка «Сумка» с графическим значком рюкзака
        canvas.drawRoundRect(bagBtnRect, 12f, 12f, menuItemPaint);
        canvas.drawRoundRect(bagBtnRect, 12f, 12f, selectedSlotBorderPaint);
        drawBagIcon(canvas, bagBtnRect);

        // Кнопка «Рывок»
        boolean ready = dashCooldownTimer <= 0f;
        canvas.drawRoundRect(dashBtnRect, 18f, 18f, ready ? dashReadyPaint : dashCooldownPaint);
        canvas.drawRoundRect(dashBtnRect, 18f, 18f, pauseBtnBorderPaint);

        String dashLabel = ready ? "РЫВОК" : String.format("%.1f", dashCooldownTimer);
        float dashTextY = dashBtnRect.centerY() - (menuTextPaint.descent() + menuTextPaint.ascent()) / 2f;
        canvas.drawText(dashLabel, dashBtnRect.centerX(), dashTextY, menuTextPaint);
    }

    // --- ГРАФИЧЕСКИЙ ЗНАЧОК КНОПКИ ИНВЕНТАРЯ («СУМКА») ---
    private void drawBagIcon(Canvas canvas, RectF bounds) {
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        float size = Math.min(bounds.width(), bounds.height()) * 0.62f;
        float half = size / 2f;

        // Ручка рюкзака сверху
        iconStrokePaint.setColor(Color.parseColor("#FFD54F"));
        iconStrokePaint.setStrokeWidth(Math.max(3.5f, size * 0.10f));
        iconRect.set(cx - half * 0.34f, cy - half * 0.88f, cx + half * 0.34f, cy - half * 0.36f);
        canvas.drawArc(iconRect, 180f, 180f, false, iconStrokePaint);

        // Основной корпус сумки/рюкзака
        iconFillPaint.setColor(Color.parseColor("#8D6E63"));
        iconRect.set(cx - half * 0.68f, cy - half * 0.45f, cx + half * 0.68f, cy + half * 0.78f);
        canvas.drawRoundRect(iconRect, size * 0.16f, size * 0.16f, iconFillPaint);

        // Клапан сумки сверху
        iconFillPaint.setColor(Color.parseColor("#A1887F"));
        iconRect.set(cx - half * 0.68f, cy - half * 0.45f, cx + half * 0.68f, cy + half * 0.05f);
        canvas.drawRoundRect(iconRect, size * 0.14f, size * 0.14f, iconFillPaint);

        // Пряжка / застёжка по центру
        iconDetailPaint.setColor(Color.parseColor("#FFD54F"));
        iconRect.set(cx - half * 0.14f, cy - half * 0.08f, cx + half * 0.14f, cy + half * 0.22f);
        canvas.drawRoundRect(iconRect, 3f, 3f, iconDetailPaint);
    }

    // --- ОКНО ПЕРСОНАЖА (ИНВЕНТАРЬ И ХАРАКТЕРИСТИКИ) ---
    private void drawCharacterWindow(Canvas canvas) {
        canvas.drawRect(0, 0, screenWidth, screenHeight, overlayPaint);
        canvas.drawRoundRect(charModalRect, 24f, 24f, menuBoxPaint);
        canvas.drawRoundRect(charModalRect, 24f, 24f, pauseBtnBorderPaint);

        // Вкладки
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
            // Слоты экипировки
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

            // Сетка рюкзака (графическое отображение предметов вместо текста)
            for (int i = 0; i < BACKPACK_SLOTS; i++) {
                RectF r = backpackSlotRects[i];
                canvas.drawRoundRect(r, 10f, 10f, slotBgPaint);
                canvas.drawRoundRect(r, 10f, 10f,
                        i == selectedBackpackIndex ? selectedSlotBorderPaint : pauseBtnBorderPaint);

                if (i < backpack.size()) {
                    drawItemGraphic(canvas, backpack.get(i), r);
                }
            }

            // Описание выбранного предмета и кнопки действий (оставлено прежним)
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
                drawMenuButton(canvas, actionDropBtnRect, "Выбросить");
            }
        } else {
            // Вкладка «Герой»: базовые характеристики и перки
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

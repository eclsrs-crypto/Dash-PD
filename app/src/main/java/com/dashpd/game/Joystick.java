package com.dashpd.game;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;

public class Joystick {
    private float centerX, centerY;
    private float knobX, knobY;
    private final float baseRadius = 150f; // радиус внешнего круга
    private final float knobRadius = 60f;  // радиус внутреннего круга
    
    private boolean isPressed = false;
    private int activePointerId = -1;
    private float dirX = 0f, dirY = 0f;

    private final Paint basePaint = new Paint();
    private final Paint knobPaint = new Paint();

    public Joystick() {
        basePaint.setColor(Color.parseColor("#55FFFFFF")); // полупрозрачный белый
        basePaint.setStyle(Paint.Style.FILL);
        
        knobPaint.setColor(Color.parseColor("#AAFFFFFF")); // менее прозрачный белый
        knobPaint.setStyle(Paint.Style.FILL);
    }

    public void draw(Canvas canvas) {
        if (!isPressed) return; // Рисуем только когда нажат
        
        canvas.drawCircle(centerX, centerY, baseRadius, basePaint);
        canvas.drawCircle(knobX, knobY, knobRadius, knobPaint);
    }

    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Активируем джойстик, если нажали в нижней половине экрана
                if (event.getY() > canvasHeight() / 2f) {
                    isPressed = true;
                    activePointerId = event.getPointerId(0);
                    centerX = event.getX();
                    centerY = event.getY();
                    knobX = centerX;
                    knobY = centerY;
                    return true;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (isPressed && activePointerId != -1) {
                    int pointerIndex = event.findPointerIndex(activePointerId);
                    if (pointerIndex != -1) {
                        float touchX = event.getX(pointerIndex);
                        float touchY = event.getY(pointerIndex);
                        updateKnob(touchX, touchY);
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(event.getActionIndex()) == activePointerId) {
                    isPressed = false;
                    activePointerId = -1;
                    dirX = 0f;
                    dirY = 0f;
                    knobX = centerX;
                    knobY = centerY;
                }
                break;
        }
        return false;
    }

    private void updateKnob(float touchX, float touchY) {
        float dx = touchX - centerX;
        float dy = touchY - centerY;
        float distance = (float) Math.sqrt(dx * dx + dy * dy);

        if (distance <= baseRadius) {
            knobX = touchX;
            knobY = touchY;
        } else {
            // Ограничиваем движение кнопки радиусом базы
            knobX = centerX + (dx / distance) * baseRadius;
            knobY = centerY + (dy / distance) * baseRadius;
        }

        // Нормализуем вектор направления (от -1 до 1)
        dirX = (knobX - centerX) / baseRadius;
        dirY = (knobY - centerY) / baseRadius;
        
        // Если отклонение слишком маленькое, считаем что стоим на месте (мертвая зона)
        if (distance < 20f) {
            dirX = 0f;
            dirY = 0f;
        }
    }

    public float getDirX() { return dirX; }
    public float getDirY() { return dirY; }
    
    // Заглушка, чтобы узнать высоту экрана (передадим из GameView)
    private int screenHeight = 0;
    public void setScreenHeight(int h) { this.screenHeight = h; }
    private int canvasHeight() { return screenHeight; }
}

package com.dashpd.game;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {
    private GameView gameView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        gameView = new GameView(this);
        setContentView(gameView);
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Пауза (пока просто ничего не делаем, поток сам остановится через surfaceDestroyed)
    }

    @Override
    protected void onResume() {
        super.onResume();
    }
}

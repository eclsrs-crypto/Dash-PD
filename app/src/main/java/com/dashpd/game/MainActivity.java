package com.dashpd.game;

import android.os.Bundle;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView tv = new TextView(this);
        tv.setText("Hello, Dash PD!");
        tv.setTextSize(32f);
        tv.setGravity(android.view.Gravity.CENTER);
        setContentView(tv);
    }
}

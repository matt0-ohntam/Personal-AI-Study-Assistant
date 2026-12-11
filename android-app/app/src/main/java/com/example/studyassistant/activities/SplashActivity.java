package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.utils.SessionManager;

/**
 * Màn hình khởi động (Splash Screen) kiểm tra phiên làm việc trong SharedPreferences
 * và điều hướng tới MainActivity hoặc LoginActivity qua Explicit Intent (Chương 2 & Chương 5).
 */
public class SplashActivity extends AppCompatActivity {

    private static final long SPLASH_DELAY_MS = 850L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable navigationRunnable = this::routeNextScreen;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        handler.postDelayed(navigationRunnable, SPLASH_DELAY_MS);
    }

    private void routeNextScreen() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        SessionManager sessionManager = new SessionManager(this);
        Intent intent;
        if (sessionManager.shouldAutoLoginOnLaunch()) {
            intent = new Intent(SplashActivity.this, MainActivity.class);
        } else {
            intent = new Intent(SplashActivity.this, LoginActivity.class);
        }
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(navigationRunnable);
        super.onDestroy();
    }
}

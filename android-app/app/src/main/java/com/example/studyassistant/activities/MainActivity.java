package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.example.studyassistant.R;
import com.example.studyassistant.fragments.ChatFragment;
import com.example.studyassistant.fragments.DocumentsFragment;
import com.example.studyassistant.fragments.HomeFragment;
import com.example.studyassistant.fragments.ProfileFragment;
import com.example.studyassistant.fragments.StudyHubFragment;
import com.example.studyassistant.interfaces.NavigationHost;
import com.example.studyassistant.repositories.AuthRepository;
import com.example.studyassistant.utils.SessionManager;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Màn hình trung tâm điều phối 5 Fragment chính qua BottomNavigationView
 * và FragmentManager / FragmentTransaction (Tuân thủ Chương 4.1).
 */
public class MainActivity extends AppCompatActivity implements NavigationHost {

    private static final String KEY_SELECTED_NAV_ID = "selected_nav_id";

    private TextView tvTopBarTitle;
    private TextView tvSessionModeBadge;
    private ImageButton btnTopSettings;
    private BottomNavigationView bottomNavigation;

    private SessionManager sessionManager;
    private int currentNavItemId = R.id.nav_home;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sessionManager = new SessionManager(this);
        if (!sessionManager.isLoggedIn()) {
            redirectToLogin();
            return;
        }

        setContentView(R.layout.activity_main);
        bindViews();
        setupNavigation();
        setupBackNavigation();
        refreshSessionBadge();

        if (savedInstanceState != null) {
            currentNavItemId = savedInstanceState.getInt(KEY_SELECTED_NAV_ID, R.id.nav_home);
            updateTopBarTitleForTab(currentNavItemId);
        } else {
            switchFragmentForTab(R.id.nav_home);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!sessionManager.isLoggedIn()) {
            redirectToLogin();
            return;
        }
        refreshSessionBadge();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_SELECTED_NAV_ID, currentNavItemId);
    }

    private void bindViews() {
        tvTopBarTitle = findViewById(R.id.tvTopBarTitle);
        tvSessionModeBadge = findViewById(R.id.tvSessionModeBadge);
        btnTopSettings = findViewById(R.id.btnTopSettings);
        bottomNavigation = findViewById(R.id.bottomNavigation);
    }

    private void setupNavigation() {
        btnTopSettings.setOnClickListener(v -> openSettingsScreen());

        bottomNavigation.setOnItemSelectedListener(item -> {
            int itemId = item.getItemId();
            if (itemId == currentNavItemId
                    && getSupportFragmentManager().findFragmentById(R.id.fragmentContainer) != null) {
                return true;
            }
            switchFragmentForTab(itemId);
            return true;
        });
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (currentNavItemId != R.id.nav_home) {
                    navigateToTab(R.id.nav_home);
                } else {
                    finish();
                }
            }
        });
    }

    private void switchFragmentForTab(int itemId) {
        currentNavItemId = itemId;
        updateTopBarTitleForTab(itemId);

        Fragment targetFragment;
        if (itemId == R.id.nav_documents) {
            targetFragment = new DocumentsFragment();
        } else if (itemId == R.id.nav_chat) {
            targetFragment = new ChatFragment();
        } else if (itemId == R.id.nav_study) {
            targetFragment = new StudyHubFragment();
        } else if (itemId == R.id.nav_profile) {
            targetFragment = new ProfileFragment();
        } else {
            targetFragment = new HomeFragment();
        }

        FragmentManager fragmentManager = getSupportFragmentManager();
        FragmentTransaction transaction = fragmentManager.beginTransaction();
        transaction.replace(R.id.fragmentContainer, targetFragment);
        transaction.commit();
    }

    private void updateTopBarTitleForTab(int itemId) {
        if (itemId == R.id.nav_documents) {
            tvTopBarTitle.setText(R.string.nav_documents);
        } else if (itemId == R.id.nav_chat) {
            tvTopBarTitle.setText(R.string.nav_chat);
        } else if (itemId == R.id.nav_study) {
            tvTopBarTitle.setText(R.string.nav_study);
        } else if (itemId == R.id.nav_profile) {
            tvTopBarTitle.setText(R.string.nav_profile);
        } else {
            tvTopBarTitle.setText(R.string.app_name);
        }
    }

    private void refreshSessionBadge() {
        if (sessionManager.isRemoteSession()) {
            tvSessionModeBadge.setText("ONLINE");
        } else {
            tvSessionModeBadge.setText("LOCAL");
        }
    }

    @Override
    public void navigateToTab(int menuItemId) {
        if (bottomNavigation != null) {
            bottomNavigation.setSelectedItemId(menuItemId);
        }
    }

    @Override
    public void openSettingsScreen() {
        Intent intent = new Intent(MainActivity.this, SettingsActivity.class);
        startActivity(intent);
    }

    @Override
    public void performLogout() {
        new AlertDialog.Builder(this)
                .setTitle("Xác nhận đăng xuất")
                .setMessage("Bạn có chắc chắn muốn đăng xuất khỏi phiên làm việc hiện tại?")
                .setPositiveButton("Đăng xuất", (dialog, which) ->
                        new AuthRepository(this).logout(this::redirectToLogin))
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void redirectToLogin() {
        Intent intent = new Intent(MainActivity.this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}

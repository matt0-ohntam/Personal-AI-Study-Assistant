package com.example.studyassistant.interfaces;

/**
 * Interface giao tiếp giữa các Fragment và MainActivity (Tuân thủ Chương 4.1 - Giao tiếp Fragment).
 */
public interface NavigationHost {
    void navigateToTab(int menuItemId);

    void openSettingsScreen();

    void performLogout();
}

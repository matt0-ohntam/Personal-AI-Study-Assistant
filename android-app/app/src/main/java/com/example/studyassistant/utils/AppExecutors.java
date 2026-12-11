package com.example.studyassistant.utils;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Bộ điều phối luồng nền (Background Thread) và luồng giao diện (Main Thread) bằng Java chuẩn.
 * Đảm bảo tuyệt đối không thực hiện network request hay I/O nặng trên Main Thread.
 */
public final class AppExecutors {

    private static volatile AppExecutors instance;

    private final ExecutorService networkIo;
    private final Handler mainHandler;

    private AppExecutors() {
        this.networkIo = Executors.newFixedThreadPool(4);
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public static synchronized AppExecutors getInstance() {
        if (instance == null) {
            instance = new AppExecutors();
        }
        return instance;
    }

    public void executeNetwork(Runnable task) {
        networkIo.execute(task);
    }

    public void postMain(Runnable task) {
        mainHandler.post(task);
    }
}

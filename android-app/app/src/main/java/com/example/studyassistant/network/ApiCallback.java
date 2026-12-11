package com.example.studyassistant.network;

/**
 * Callback chuẩn trả kết quả bất đồng bộ từ Repository về UI trên Main Thread.
 */
public interface ApiCallback<T> {
    void onSuccess(T result);

    void onError(int statusCode, String message);
}

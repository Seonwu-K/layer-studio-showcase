package com.layerstudio.backend.global.api;

public record ApiResponse<T>(T data) {

    public static <T> ApiResponse<T> from(T data) {
        return new ApiResponse<>(data);
    }
}

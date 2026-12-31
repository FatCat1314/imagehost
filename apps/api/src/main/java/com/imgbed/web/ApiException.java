package com.imgbed.web;

import lombok.Getter;

@Getter
public class ApiException extends RuntimeException {

    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public static ApiException badRequest(String message) {
        return new ApiException(400, message);
    }

    public static ApiException unauthorized(String message) {
        return new ApiException(401, message);
    }

    public static ApiException forbidden(String message) {
        return new ApiException(403, message);
    }

    public static ApiException notFound(String message) {
        return new ApiException(404, message);
    }

    public static ApiException conflict(String message) {
        return new ApiException(409, message);
    }

    public static ApiException quotaExceeded(String message) {
        return new ApiException(413, message);
    }

    public static void require(boolean condition, int status, String message) {
        if (!condition) {
            throw new ApiException(status, message);
        }
    }

    public static void requireOwner(boolean admin, Long actorId, Long ownerId) {
        if (!admin && !actorId.equals(ownerId)) {
            throw forbidden("无权访问该资源");
        }
    }
}

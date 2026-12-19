package com.mistakemap.ai;

public class AiException extends RuntimeException {

    private final int statusCode;

    public AiException(int statusCode, String message, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}

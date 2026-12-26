package com.gongkun.cantoneseagent.security;

public final class AuthContext {

    private static final ThreadLocal<Long> USER_ID = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void setUserId(long userId) {
        USER_ID.set(userId);
    }

    public static long userId() {
        Long userId = USER_ID.get();
        if (userId == null) {
            throw new IllegalStateException("No authenticated user in this request");
        }
        return userId;
    }

    public static void clear() {
        USER_ID.remove();
    }
}

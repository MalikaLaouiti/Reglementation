package com.reglementation.discipline.application;

import java.util.UUID;

/** Who acts and in which business flow, for the current thread. Copied into every event envelope. */
public final class MessageContext {

    public record Ctx(UUID correlationId, UUID causationId, String actorId) {
    }

    private static final ThreadLocal<Ctx> CURRENT = new ThreadLocal<>();

    private MessageContext() {
    }

    public static Ctx current() {
        var ctx = CURRENT.get();
        return ctx != null ? ctx : new Ctx(UUID.randomUUID(), null, null);
    }

    public static void set(Ctx ctx) {
        CURRENT.set(ctx);
    }

    public static void clear() {
        CURRENT.remove();
    }
}

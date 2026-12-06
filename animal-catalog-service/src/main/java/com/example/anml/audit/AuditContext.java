package com.example.anml.audit;

public final class AuditContext {

    private static final ThreadLocal<String> OVERRIDE_AUDITOR = new ThreadLocal<>();

    private AuditContext() {
    }

    public static void set(String auditor) {
        if (auditor == null || auditor.isBlank()) {
            OVERRIDE_AUDITOR.remove();
            return;
        }
        OVERRIDE_AUDITOR.set(auditor.trim());
    }

    public static String get() {
        return OVERRIDE_AUDITOR.get();
    }

    public static void clear() {
        OVERRIDE_AUDITOR.remove();
    }

    public static void runAs(String auditor, Runnable action) {
        String previous = OVERRIDE_AUDITOR.get();
        try {
            set(auditor);
            action.run();
        } finally {
            if (previous == null) {
                OVERRIDE_AUDITOR.remove();
            } else {
                OVERRIDE_AUDITOR.set(previous);
            }
        }
    }
}

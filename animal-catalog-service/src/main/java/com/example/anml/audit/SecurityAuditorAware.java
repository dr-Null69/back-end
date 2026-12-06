package com.example.anml.audit;

import org.springframework.data.domain.AuditorAware;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

public class SecurityAuditorAware implements AuditorAware<String> {

    public static final String SYSTEM_AUDITOR = "SYSTEM";
    public static final String ANONYMOUS_USER = "anonymousUser";

    @Override
    public Optional<String> getCurrentAuditor() {
        String override = AuditContext.get();
        if (override != null && !override.isBlank()) {
            return Optional.of(override.trim());
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()) {
            String name = authentication.getName();
            if (name != null && !name.isBlank() && !ANONYMOUS_USER.equalsIgnoreCase(name)) {
                return Optional.of(name);
            }
        }
        return Optional.of(SYSTEM_AUDITOR);
    }

    public static String resolveCurrentAuditor() {
        return new SecurityAuditorAware().getCurrentAuditor().orElse(SYSTEM_AUDITOR);
    }
}

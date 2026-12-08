package com.example.anml.audit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SecurityAuditorAwareTest {

    private final SecurityAuditorAware auditorAware = new SecurityAuditorAware();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        AuditContext.clear();
    }

    @Test
    void returnsAuthenticatedUserName() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("keeper_anna", "n/a", AuthorityUtils.createAuthorityList("ROLE_USER")));

        assertEquals("keeper_anna", auditorAware.getCurrentAuditor().orElseThrow());
    }

    @Test
    void fallsBackToSystemWhenNoUserOrAnonymous() {
        assertEquals(SecurityAuditorAware.SYSTEM_AUDITOR, auditorAware.getCurrentAuditor().orElseThrow());

        SecurityContextHolder.getContext().setAuthentication(
                new AnonymousAuthenticationToken("key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        assertEquals(SecurityAuditorAware.SYSTEM_AUDITOR, auditorAware.getCurrentAuditor().orElseThrow());
    }

    @Test
    void auditContextOverridesSecurityContextAndIsRestored() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("keeper_anna", "n/a", AuthorityUtils.createAuthorityList("ROLE_USER")));

        AuditContext.runAs("BATCH_CSV_IMPORT", () ->
                assertEquals("BATCH_CSV_IMPORT", auditorAware.getCurrentAuditor().orElseThrow()));

        assertNull(AuditContext.get());
        assertEquals("keeper_anna", auditorAware.getCurrentAuditor().orElseThrow());
    }
}

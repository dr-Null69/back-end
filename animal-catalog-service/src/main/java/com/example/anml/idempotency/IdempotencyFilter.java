package com.example.anml.idempotency;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    public static final String IDEMPOTENT_REPLAY_HEADER = "Idempotent-Replay";
    private static final String TARGET_PATH = "/api/animals";

    private final IdempotencyStore store;

    public IdempotencyFilter(IdempotencyStore store) {
        this.store = store;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!"POST".equalsIgnoreCase(request.getMethod())
                || (!TARGET_PATH.equals(request.getRequestURI()) && !TARGET_PATH.equals(request.getServletPath()))) {
            filterChain.doFilter(request, response);
            return;
        }

        String idempotencyKey = request.getHeader(IDEMPOTENCY_KEY_HEADER);
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }

        String compositeKey = resolveOwner(request) + ":" + idempotencyKey.trim();
        IdempotencyStore.Begin begin = store.begin(compositeKey);

        switch (begin.state()) {
            case DONE -> replay(response, begin.saved());
            case IN_PROGRESS -> rejectConflict(response);
            case STARTED -> process(compositeKey, request, response, filterChain);
        }
    }

    private void process(String compositeKey,
                         HttpServletRequest request,
                         HttpServletResponse response,
                         FilterChain filterChain) throws ServletException, IOException {
        ContentCachingResponseWrapper wrappedResponse = new ContentCachingResponseWrapper(response);
        try {
            filterChain.doFilter(request, wrappedResponse);
            int status = wrappedResponse.getStatus();
            if (status >= 500) {
                store.remove(compositeKey);
            } else {
                store.complete(compositeKey, new IdempotencyStore.SavedResponse(
                        status,
                        wrappedResponse.getContentType(),
                        wrappedResponse.getContentAsByteArray()
                ));
            }
            wrappedResponse.copyBodyToResponse();
        } catch (Throwable ex) {
            store.remove(compositeKey);
            throw ex;
        }
    }

    private void replay(HttpServletResponse response, IdempotencyStore.SavedResponse saved) throws IOException {
        response.setStatus(saved.status());
        if (saved.contentType() != null) {
            response.setContentType(saved.contentType());
        }
        response.setHeader(IDEMPOTENT_REPLAY_HEADER, "true");
        if (saved.body() != null && saved.body().length > 0) {
            response.getOutputStream().write(saved.body());
            response.getOutputStream().flush();
        }
    }

    private void rejectConflict(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.CONFLICT.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String body = "{\"status\":409,\"error\":\"Conflict\",\"message\":\"Запит із таким Idempotency-Key ще виконується\"}";
        response.getWriter().write(body);
        response.getWriter().flush();
    }

    private String resolveOwner(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getName() != null) {
            return authentication.getName();
        }
        if (request.getUserPrincipal() != null && request.getUserPrincipal().getName() != null) {
            return request.getUserPrincipal().getName();
        }
        return "anonymous";
    }
}

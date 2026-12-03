package com.example.anml.idempotency;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdempotencyFilterTest {

    private IdempotencyStore store;
    private IdempotencyFilter filter;

    @BeforeEach
    void setUp() {
        store = new IdempotencyStore();
        filter = new IdempotencyFilter(store);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void firstRequestCachesResponseAndReplayReturnsSavedWithoutCallingController() throws Exception {
        AtomicInteger downstreamCalls = new AtomicInteger();
        FilterChain chain = (req, res) -> {
            downstreamCalls.incrementAndGet();
            HttpServletResponse response = (HttpServletResponse) res;
            response.setStatus(201);
            response.setContentType("application/json");
            response.getWriter().write("{\"id\":10,\"name\":\"Simba\"}");
        };

        setUser("alice");
        MockHttpServletRequest firstReq = postAnimalsWithKey("abc-1");
        MockHttpServletResponse firstRes = new MockHttpServletResponse();
        filter.doFilter(firstReq, firstRes, chain);

        assertEquals(201, firstRes.getStatus());
        assertEquals("{\"id\":10,\"name\":\"Simba\"}", firstRes.getContentAsString(StandardCharsets.UTF_8));
        assertNull(firstRes.getHeader(IdempotencyFilter.IDEMPOTENT_REPLAY_HEADER));
        assertEquals(1, downstreamCalls.get());

        MockHttpServletRequest replayReq = postAnimalsWithKey("abc-1");
        MockHttpServletResponse replayRes = new MockHttpServletResponse();
        filter.doFilter(replayReq, replayRes, chain);

        assertEquals(201, replayRes.getStatus());
        assertEquals("{\"id\":10,\"name\":\"Simba\"}", replayRes.getContentAsString(StandardCharsets.UTF_8));
        assertEquals("true", replayRes.getHeader(IdempotencyFilter.IDEMPOTENT_REPLAY_HEADER));
        assertEquals(1, downstreamCalls.get());
    }

    @Test
    void sameKeyFromTwoDifferentUsersIsProcessedSeparately() throws Exception {
        AtomicInteger downstreamCalls = new AtomicInteger();
        FilterChain chain = (req, res) -> {
            int callNo = downstreamCalls.incrementAndGet();
            HttpServletResponse response = (HttpServletResponse) res;
            response.setStatus(201);
            response.setContentType("application/json");
            response.getWriter().write("{\"call\":" + callNo + "}");
        };

        setUser("alice");
        MockHttpServletResponse aliceRes = new MockHttpServletResponse();
        filter.doFilter(postAnimalsWithKey("shared-key"), aliceRes, chain);
        assertEquals("{\"call\":1}", aliceRes.getContentAsString(StandardCharsets.UTF_8));
        assertNull(aliceRes.getHeader(IdempotencyFilter.IDEMPOTENT_REPLAY_HEADER));

        setUser("bob");
        MockHttpServletResponse bobRes = new MockHttpServletResponse();
        filter.doFilter(postAnimalsWithKey("shared-key"), bobRes, chain);
        assertEquals("{\"call\":2}", bobRes.getContentAsString(StandardCharsets.UTF_8));
        assertNull(bobRes.getHeader(IdempotencyFilter.IDEMPOTENT_REPLAY_HEADER));

        MockHttpServletResponse bobReplayRes = new MockHttpServletResponse();
        filter.doFilter(postAnimalsWithKey("shared-key"), bobReplayRes, chain);
        assertEquals("{\"call\":2}", bobReplayRes.getContentAsString(StandardCharsets.UTF_8));
        assertEquals("true", bobReplayRes.getHeader(IdempotencyFilter.IDEMPOTENT_REPLAY_HEADER));
        assertEquals(2, downstreamCalls.get());
    }

    @Test
    void concurrentDuplicateWhileInProgressReturns409Conflict() throws Exception {
        CountDownLatch enteredChain = new CountDownLatch(1);
        CountDownLatch releaseChain = new CountDownLatch(1);
        AtomicInteger downstreamCalls = new AtomicInteger();

        FilterChain slowChain = (req, res) -> {
            downstreamCalls.incrementAndGet();
            enteredChain.countDown();
            try {
                assertTrue(releaseChain.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            HttpServletResponse response = (HttpServletResponse) res;
            response.setStatus(201);
            response.setContentType("application/json");
            response.getWriter().write("{\"id\":22}");
        };

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<MockHttpServletResponse> firstFuture = executor.submit(() -> {
                setUser("alice");
                try {
                    MockHttpServletResponse res = new MockHttpServletResponse();
                    filter.doFilter(postAnimalsWithKey("busy-key"), res, slowChain);
                    return res;
                } finally {
                    SecurityContextHolder.clearContext();
                }
            });

            assertTrue(enteredChain.await(3, TimeUnit.SECONDS));

            setUser("alice");
            MockHttpServletResponse conflictRes = new MockHttpServletResponse();
            filter.doFilter(postAnimalsWithKey("busy-key"), conflictRes, slowChain);
            assertEquals(409, conflictRes.getStatus());
            assertEquals(1, downstreamCalls.get());

            releaseChain.countDown();
            MockHttpServletResponse firstRes = firstFuture.get(3, TimeUnit.SECONDS);
            assertEquals(201, firstRes.getStatus());
            assertEquals("{\"id\":22}", firstRes.getContentAsString(StandardCharsets.UTF_8));

            MockHttpServletResponse replayRes = new MockHttpServletResponse();
            filter.doFilter(postAnimalsWithKey("busy-key"), replayRes, slowChain);
            assertEquals(201, replayRes.getStatus());
            assertEquals("true", replayRes.getHeader(IdempotencyFilter.IDEMPOTENT_REPLAY_HEADER));
            assertEquals(1, downstreamCalls.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void serverError5xxIsNotCachedAndAllowsClientRetry() throws Exception {
        AtomicInteger downstreamCalls = new AtomicInteger();
        FilterChain flakyChain = (req, res) -> {
            int attempt = downstreamCalls.incrementAndGet();
            HttpServletResponse response = (HttpServletResponse) res;
            if (attempt == 1) {
                response.setStatus(500);
                response.setContentType("application/json");
                response.getWriter().write("{\"error\":\"temporary\"}");
            } else {
                response.setStatus(201);
                response.setContentType("application/json");
                response.getWriter().write("{\"id\":99}");
            }
        };

        setUser("alice");
        MockHttpServletResponse failedRes = new MockHttpServletResponse();
        filter.doFilter(postAnimalsWithKey("retry-key"), failedRes, flakyChain);
        assertEquals(500, failedRes.getStatus());
        assertEquals(1, downstreamCalls.get());

        MockHttpServletResponse retriedRes = new MockHttpServletResponse();
        filter.doFilter(postAnimalsWithKey("retry-key"), retriedRes, flakyChain);
        assertEquals(201, retriedRes.getStatus());
        assertEquals("{\"id\":99}", retriedRes.getContentAsString(StandardCharsets.UTF_8));
        assertNull(retriedRes.getHeader(IdempotencyFilter.IDEMPOTENT_REPLAY_HEADER));
        assertEquals(2, downstreamCalls.get());

        MockHttpServletResponse replayRes = new MockHttpServletResponse();
        filter.doFilter(postAnimalsWithKey("retry-key"), replayRes, flakyChain);
        assertEquals(201, replayRes.getStatus());
        assertEquals("true", replayRes.getHeader(IdempotencyFilter.IDEMPOTENT_REPLAY_HEADER));
        assertEquals(2, downstreamCalls.get());
    }

    @Test
    void requestsWithoutHeaderOrNonPostBypassFilter() throws Exception {
        AtomicInteger downstreamCalls = new AtomicInteger();
        FilterChain chain = (req, res) -> {
            downstreamCalls.incrementAndGet();
            ((MockHttpServletResponse) res).setStatus(201);
        };

        MockHttpServletRequest postNoHeader = new MockHttpServletRequest("POST", "/api/animals");
        filter.doFilter(postNoHeader, new MockHttpServletResponse(), chain);
        filter.doFilter(postNoHeader, new MockHttpServletResponse(), chain);
        assertEquals(2, downstreamCalls.get());

        MockHttpServletRequest getWithHeader = new MockHttpServletRequest("GET", "/api/animals");
        getWithHeader.addHeader(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "ignored-for-get");
        filter.doFilter(getWithHeader, new MockHttpServletResponse(), chain);
        filter.doFilter(getWithHeader, new MockHttpServletResponse(), chain);
        assertEquals(4, downstreamCalls.get());
    }

    private MockHttpServletRequest postAnimalsWithKey(String key) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/animals");
        request.addHeader(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, key);
        return request;
    }

    private void setUser(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, "n/a", List.of())
        );
    }
}

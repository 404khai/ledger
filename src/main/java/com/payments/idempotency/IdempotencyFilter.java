package com.payments.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payments.domain.IdempotencyKey;
import com.payments.domain.IdempotencyStatus;
import com.payments.dto.response.ErrorResponse;
import com.payments.exception.IdempotencyConflictException;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.http.MediaType;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;
import org.springframework.web.filter.OncePerRequestFilter;

public class IdempotencyFilter extends OncePerRequestFilter {

    private static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    private static final String REPLAYED_HEADER = "Idempotency-Replayed";
    private static final String CONFLICT_MESSAGE = "The idempotency key was reused with a different request.";

    private final IdempotencyStore idempotencyStore;
    private final ObjectMapper objectMapper;

    public IdempotencyFilter(IdempotencyStore idempotencyStore, ObjectMapper objectMapper) {
        this.idempotencyStore = idempotencyStore;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    jakarta.servlet.FilterChain filterChain)
            throws ServletException, IOException {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String key = request.getHeader(IDEMPOTENCY_KEY_HEADER);
        if (key == null || key.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }

        ContentCachingRequestWrapper cachingRequest = new ContentCachingRequestWrapper(request);
        byte[] requestBody = cachingRequest.getInputStream().readAllBytes();
        String requestPath = request.getRequestURI();
        String requestBodyHash = sha256(requestBody);
        CachedBodyRequest replayableRequest = new CachedBodyRequest(cachingRequest, requestBody);

        Optional<IdempotencyKey> activeKey = idempotencyStore.findActiveKey(key);
        if (activeKey.isPresent()) {
            if (!matches(activeKey.get(), requestPath, requestBodyHash)) {
                writeConflict(response, CONFLICT_MESSAGE);
                return;
            }
            if (activeKey.get().getStatus() == IdempotencyStatus.COMPLETED) {
                replay(response, activeKey.get());
                return;
            }
            writeConflict(response, "The idempotency key is currently being processed.");
            return;
        }

        IdempotencyKey started;
        try {
            started = idempotencyStore.startRequest(key, requestPath, requestBodyHash);
        } catch (IdempotencyConflictException exception) {
            writeConflict(response, exception.getMessage());
            return;
        }

        if (!matches(started, requestPath, requestBodyHash)) {
            writeConflict(response, CONFLICT_MESSAGE);
            return;
        }
        if (started.getStatus() == IdempotencyStatus.COMPLETED) {
            replay(response, started);
            return;
        }

        ContentCachingResponseWrapper cachingResponse = new ContentCachingResponseWrapper(response);
        try {
            filterChain.doFilter(replayableRequest, cachingResponse);
        } finally {
            byte[] responseBody = cachingResponse.getContentAsByteArray();
            try {
                idempotencyStore.completeRequest(
                        key, cachingResponse.getStatus(), new String(responseBody, StandardCharsets.UTF_8));
            } finally {
                cachingResponse.copyBodyToResponse();
            }
        }
    }

    private void replay(HttpServletResponse response, IdempotencyKey key) throws IOException {
        response.setStatus(Optional.ofNullable(key.getResponseStatus()).orElse(HttpServletResponse.SC_OK));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(REPLAYED_HEADER, "true");
        if (key.getResponseBody() != null) {
            response.getWriter().write(key.getResponseBody());
        }
    }

    private void writeConflict(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        ErrorResponse body = new ErrorResponse(new ErrorResponse.Error(
                "idempotency_conflict", message, null));
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }

    private static boolean matches(IdempotencyKey key, String requestPath, String requestBodyHash) {
        return requestPath.equals(key.getRequestPath())
                && requestBodyHash.equals(key.getRequestBodyHash());
    }

    private static String sha256(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private static final class CachedBodyRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        private CachedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener readListener) {
                    // Synchronous request processing does not need a listener.
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}

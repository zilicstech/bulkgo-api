package com.bulkorder.api.security;

import com.bulkorder.api.dispatch.DispatchService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class HmacFilter extends OncePerRequestFilter {
    private final DispatchService dispatch;

    public HmacFilter(DispatchService dispatch) {
        this.dispatch = dispatch;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path.startsWith("/internal/google/push") || path.startsWith("/internal/google/sync/")) {
            return true;
        }
        return !path.startsWith("/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        byte[] body = request.getInputStream().readAllBytes();
        CachedBodyRequest cached = new CachedBodyRequest(request, body);
        byte[] signed = "GET".equals(request.getMethod())
                ? (request.getQueryString() == null ? new byte[0] : request.getQueryString().getBytes(java.nio.charset.StandardCharsets.UTF_8))
                : body;
        String server = request.getHeader("X-Server-Id");
        UUID serverId = server == null || server.isBlank() ? null : UUID.fromString(server);
        boolean register = request.getRequestURI().endsWith("/servers/register");
        if (!dispatch.authorized(serverId, signed, request.getHeader("X-Signature"), register)) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        chain.doFilter(cached, response);
    }
}

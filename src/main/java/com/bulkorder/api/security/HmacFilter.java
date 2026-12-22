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
        if (!dispatch.authorizedTenant(request.getHeader("X-Tenant-Id"), signed, request.getHeader("X-Signature"))) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        chain.doFilter(cached, response);
    }
}

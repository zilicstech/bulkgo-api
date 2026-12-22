package com.bulkorder.api.security;

import com.bulkorder.api.store.PlatformStore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Stops a tenant from using Amazon or Flipkart while that module is off. */
@Component
public class ModuleGate extends OncePerRequestFilter {
    private final PlatformStore store;

    public ModuleGate(PlatformStore store) {
        this.store = store;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String module = module(request.getRequestURI());
        if (module != null) {
            Object principal = SecurityContextHolder.getContext().getAuthentication() == null
                    ? null
                    : SecurityContextHolder.getContext().getAuthentication().getPrincipal();
            if (principal instanceof JwtService.Caller caller
                    && caller.tenantId() != null
                    && !store.moduleEnabled(caller.tenantId(), module)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/json");
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.getWriter().write("{\"message\":\"This module is not enabled.\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static String module(String path) {
        if (path == null) {
            return null;
        }
        if (path.startsWith("/api/flipkart/google/callback")) {
            return null;
        }
        if (path.startsWith("/api/amazon")) {
            return "AMAZON";
        }
        if (path.startsWith("/api/flipkart")) {
            return "FLIPKART";
        }
        return null;
    }
}

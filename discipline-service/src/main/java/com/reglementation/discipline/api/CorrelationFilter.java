package com.reglementation.discipline.api;

import java.io.IOException;
import java.util.UUID;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.reglementation.discipline.application.MessageContext;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Runs after Spring Security: sets the correlation id and the acting user for the events of this request. */
@Component
class CorrelationFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        var actorId = auth instanceof JwtAuthenticationToken jwt ? jwt.getToken().getSubject() : null;
        MessageContext.set(new MessageContext.Ctx(correlationId(request), null, actorId));
        try {
            chain.doFilter(request, response);
        } finally {
            MessageContext.clear();
        }
    }

    private static UUID correlationId(HttpServletRequest request) {
        var header = request.getHeader("X-Correlation-Id");
        try {
            return header != null ? UUID.fromString(header) : UUID.randomUUID();
        } catch (IllegalArgumentException e) {
            return UUID.randomUUID();
        }
    }
}

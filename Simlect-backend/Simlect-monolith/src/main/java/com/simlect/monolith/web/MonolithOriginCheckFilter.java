package com.simlect.monolith.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 单体版 CSRF 同源校验，沿用原网关 OriginCheckGlobalFilter 规则。
 *
 * <p>对 POST/PUT/DELETE/PATCH 校验 Origin/Referer 的主机与当前 Host 一致，
 * 额外允许本地开发来源。内部接口与支付回调放行。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class MonolithOriginCheckFilter extends OncePerRequestFilter {

    private static final Set<String> SKIP_PREFIXES = new HashSet<>(Arrays.asList(
            "/internal/", "/notify/", "/api/notify/"
    ));

    @Value("${simlect.monolith.allowed-origins:127.0.0.1,localhost}")
    private String allowedOrigins;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String method = request.getMethod();
        if (!requiresCheck(method)) {
            chain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI();
        for (String prefix : SKIP_PREFIXES) {
            if (path.startsWith(prefix)) {
                chain.doFilter(request, response);
                return;
            }
        }
        if (originMatches(request)) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
    }

    private boolean requiresCheck(String method) {
        return HttpMethod.POST.matches(method) || HttpMethod.PUT.matches(method)
                || HttpMethod.DELETE.matches(method) || HttpMethod.PATCH.matches(method);
    }

    private boolean originMatches(HttpServletRequest request) {
        String source = request.getHeader("Origin");
        if (source == null || source.isBlank()) {
            source = request.getHeader("Referer");
        }
        // 非浏览器客户端（curl/SDK）没有来源头，沿用原网关放行策略
        if (source == null || source.isBlank()) {
            return true;
        }
        String sourceHost = extractHost(source);
        if (sourceHost == null || sourceHost.isBlank()) {
            return false;
        }
        if (isAllowed(sourceHost)) {
            return true;
        }
        return sourceHost.equalsIgnoreCase(stripPort(request.getHeader("Host")));
    }

    private boolean isAllowed(String host) {
        if (allowedOrigins == null) {
            return false;
        }
        for (String item : allowedOrigins.split(",")) {
            if (host.equalsIgnoreCase(item.trim())) {
                return true;
            }
        }
        return false;
    }

    private String stripPort(String host) {
        if (host == null || host.isBlank()) {
            return null;
        }
        String value = host.trim();
        if (value.startsWith("[")) {
            int close = value.indexOf(']');
            return close >= 0 ? value.substring(1, close) : value;
        }
        int colon = value.indexOf(':');
        return colon >= 0 ? value.substring(0, colon) : value;
    }

    private String extractHost(String urlOrOrigin) {
        try {
            URI uri = URI.create(urlOrOrigin);
            String host = uri.getHost();
            if (host != null) {
                return host;
            }
            String withoutScheme = urlOrOrigin.replaceFirst("(?i)^[a-z][a-z0-9+.-]*://", "");
            int slash = withoutScheme.indexOf('/');
            return stripPort(slash >= 0 ? withoutScheme.substring(0, slash) : withoutScheme);
        } catch (Exception e) {
            return null;
        }
    }
}

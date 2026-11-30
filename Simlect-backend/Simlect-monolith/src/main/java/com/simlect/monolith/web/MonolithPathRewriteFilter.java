package com.simlect.monolith.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 单体路径兼容：保留原网关对外路径。
 *
 * <ul>
 *   <li>/api/**       -> /**（用户端）</li>
 *   <li>/admin-api/** -> /admin/**（管理端）</li>
 *   <li>/internal/**  原样（内部接口）</li>
 *   <li>/api/agent/** 与 /ws/** 属于独立 Agent 进程，不在单体处理</li>
 * </ul>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 30)
public class MonolithPathRewriteFilter extends OncePerRequestFilter {

    private static final String API_PREFIX = "/api/";
    private static final String ADMIN_API_PREFIX = "/admin-api/";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (path.startsWith("/api/agent") || path.startsWith("/ws")) {
            chain.doFilter(request, response);
            return;
        }
        String rewritten = rewrite(path);
        if (rewritten.equals(path)) {
            chain.doFilter(request, response);
            return;
        }
        chain.doFilter(new RewrittenRequest(request, rewritten), response);
    }

    private String rewrite(String path) {
        if (path.startsWith(ADMIN_API_PREFIX)) {
            return "/admin/" + path.substring(ADMIN_API_PREFIX.length());
        }
        if ("/admin-api".equals(path) || "/admin-api/".equals(path)) {
            return "/admin";
        }
        if (path.startsWith(API_PREFIX)) {
            return "/" + path.substring(API_PREFIX.length());
        }
        if ("/api".equals(path) || "/api/".equals(path)) {
            return "/";
        }
        return path;
    }

    private static final class RewrittenRequest extends HttpServletRequestWrapper {

        private final String uri;

        private RewrittenRequest(HttpServletRequest request, String uri) {
            super(request);
            this.uri = uri;
        }

        @Override
        public String getRequestURI() {
            return uri;
        }

        @Override
        public String getServletPath() {
            return uri;
        }

        @Override
        public String getPathInfo() {
            return null;
        }

        @Override
        public Object getAttribute(String name) {
            if ("org.springframework.web.servlet.HandlerMapping.bestMatchingPattern".equals(name)) {
                return null;
            }
            return super.getAttribute(name);
        }
    }
}

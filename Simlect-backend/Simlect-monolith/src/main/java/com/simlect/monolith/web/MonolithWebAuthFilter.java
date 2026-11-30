package com.simlect.monolith.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.simlect.component.RedisComponent;
import com.simlect.utils.AuthCookieHelper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 单体版全局会话校验，等价于原 Gateway AuthGlobalFilter。
 *
 * <p>保留原网关规则：/api/** 除公开白名单外必须有有效 web token；
 * /admin-api/** 除账号/静态资源外必须有有效 admin token；/internal/** 由内部令牌过滤器负责。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class MonolithWebAuthFilter extends OncePerRequestFilter {

    private static final int CODE_LOGIN_TIMEOUT = 901;

    private static final List<String> WEB_EXCLUDE_PATHS = Arrays.asList(
            "/api/account/autoLogin",
            "/api/account/checkCode",
            "/api/account/register",
            "/api/account/login",
            "/api/account/logout",
            "/api/account/getEmailCode",
            "/api/account/forgetPassword",
            "/api/captcha/**",
            "/api/product/**",
            "/api/discountCoupon/getDiscountCouponDetail",
            "/api/discountCoupon/loadDiscountCoupon",
            "/api/order/comment/loadComment",
            "/api/order/comment/getProductCommentStats",
            "/api/search/loadHotKeywords",
            "/api/file/getResource",
            "/api/userMember/getLevelBadge",
            "/api/notify/alipayNotify"
    );

    private static final List<String> ADMIN_EXCLUDE_PATHS = Arrays.asList(
            "/admin-api/account/**",
            "/admin-api/file/getResource",
            "/admin-api/file/getResource/**"
    );

    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    private final RedisComponent redisComponent;
    private final AuthCookieHelper authCookieHelper;
    private final ObjectMapper objectMapper;

    @Value("${simlect.monolith.web-auth-enabled:true}")
    private boolean enabled;

    public MonolithWebAuthFilter(RedisComponent redisComponent,
                                 AuthCookieHelper authCookieHelper,
                                 ObjectMapper objectMapper) {
        this.redisComponent = redisComponent;
        this.authCookieHelper = authCookieHelper;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!enabled || HttpMethod.OPTIONS.matches(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI();
        if (isInfraPath(path) || path.startsWith("/internal/") || path.startsWith("/api/agent")
                || path.startsWith("/ws")) {
            chain.doFilter(request, response);
            return;
        }
        if (path.startsWith("/admin-api/")) {
            if (matchAny(path, ADMIN_EXCLUDE_PATHS) || hasAdminToken(request)) {
                chain.doFilter(request, response);
                return;
            }
            unauthorized(response);
            return;
        }
        if (path.startsWith("/api/")) {
            if (matchAny(path, WEB_EXCLUDE_PATHS) || hasWebToken(request)) {
                chain.doFilter(request, response);
                return;
            }
            unauthorized(response);
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean hasWebToken(HttpServletRequest request) {
        String token = authCookieHelper.resolveWebToken(request);
        return StringUtils.hasText(token) && redisComponent.getTokenUserInfo(token) != null;
    }

    private boolean hasAdminToken(HttpServletRequest request) {
        String token = authCookieHelper.resolveAdminToken(request);
        return StringUtils.hasText(token) && redisComponent.getLoginInfo4Admin(token) != null;
    }

    private boolean matchAny(String path, List<String> patterns) {
        for (String pattern : patterns) {
            if (pathMatcher.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    private boolean isInfraPath(String path) {
        return "/actuator/health".equals(path)
                || "/actuator/health/liveness".equals(path)
                || "/actuator/health/readiness".equals(path)
                || "/favicon.ico".equals(path);
    }

    private void unauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "error");
        body.put("code", CODE_LOGIN_TIMEOUT);
        body.put("info", "登录超时");
        body.put("data", null);
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}

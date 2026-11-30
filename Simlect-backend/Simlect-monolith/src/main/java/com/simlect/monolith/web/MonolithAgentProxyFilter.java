package com.simlect.monolith.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 单体版 Agent HTTP 代理：保留原网关 /api/agent/** 路由。
 *
 * <p>Agent 仍是独立进程（默认 7050）；WebSocket /ws 由 Nginx 或前端 dev proxy 直连，
 * HTTP 对话接口在这里转发，使直接访问单体 8080 的行为与网关版一致。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 40)
public class MonolithAgentProxyFilter extends OncePerRequestFilter {

    private static final Set<String> SKIP_HEADERS = new HashSet<>(Arrays.asList(
            "host", "content-length", "connection", "transfer-encoding", "upgrade", "proxy-connection",
            "accept-encoding"
    ));

    private final HttpClient httpClient = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Value("${simlect.agent.base-url:http://127.0.0.1:7050}")
    private String agentBaseUrl;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI() == null || !request.getRequestURI().startsWith("/api/agent");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        String query = request.getQueryString();
        String target = agentBaseUrl.replaceAll("/+$", "") + path + (query == null ? "" : "?" + query);
        try {
            byte[] body = readBody(request);
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(target))
                    .timeout(Duration.ofSeconds(60));
            copyHeaders(request, builder);
            HttpRequest.BodyPublisher publisher = body.length == 0
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofByteArray(body);
            builder.method(request.getMethod().toUpperCase(Locale.ROOT), publisher);
            HttpResponse<byte[]> upstream = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            response.setStatus(upstream.statusCode());
            upstream.headers().firstValue("content-type").ifPresent(value -> response.setContentType(value));
            response.getOutputStream().write(upstream.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            writeError(response, "Agent 请求被中断");
        } catch (Exception e) {
            writeError(response, "Agent 服务暂不可用");
        }
    }

    private byte[] readBody(HttpServletRequest request) throws IOException {
        String method = request.getMethod();
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            return new byte[0];
        }
        return request.getInputStream().readAllBytes();
    }

    private void copyHeaders(HttpServletRequest request, HttpRequest.Builder builder) {
        request.getHeaderNames().asIterator().forEachRemaining(name -> {
            if (name == null || SKIP_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                return;
            }
            request.getHeaders(name).asIterator().forEachRemaining(value -> {
                try {
                    builder.header(name, value);
                } catch (IllegalArgumentException ignored) {
                    // 忽略受限制的请求头
                }
            });
        });
    }

    private void writeError(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"status\":\"error\",\"code\":502,\"info\":\"" + message + "\",\"data\":null}");
    }
}

package com.bank.agent.governance.common;

import com.bank.agent.governance.context.AgentContext;
import com.bank.agent.governance.context.AgentContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 统一错误响应体：{code, error, message, traceId, timestamp}。
 * 过滤器与全局异常处理器共用，保证 400/401/403/404/409/413/500 响应结构一致、可凭 traceId 回放审计。
 */
public final class ErrorResponse {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ErrorResponse() {
    }

    public static Map<String, Object> body(int code, String error, String message) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", code);
        out.put("error", error);
        out.put("message", message == null || message.isBlank() ? defaultMessage(code) : message);
        out.put("traceId", resolveTraceId());
        out.put("timestamp", Instant.now().toString());
        return out;
    }

    public static void write(HttpServletResponse response, int status,
                             String error, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        MAPPER.writeValue(response.getWriter(), body(status, error, message));
    }

    private static String resolveTraceId() {
        AgentContext ctx = AgentContextHolder.get();
        if (ctx != null && ctx.traceId() != null && !ctx.traceId().isBlank()) {
            return ctx.traceId();
        }
        String fromMdc = MDC.get(AgentContextHolder.MDC_TRACE);
        if (fromMdc != null && !fromMdc.isBlank()) {
            return fromMdc;
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static String defaultMessage(int code) {
        return switch (code) {
            case 400 -> "请求参数错误";
            case 401 -> "未认证或凭证无效";
            case 403 -> "权限不足";
            case 404 -> "资源不存在";
            case 409 -> "状态冲突";
            case 413 -> "请求体过大";
            default -> code >= 500 ? "服务内部错误" : "请求失败";
        };
    }
}

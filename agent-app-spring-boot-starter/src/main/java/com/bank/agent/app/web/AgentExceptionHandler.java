package com.bank.agent.app.web;

import com.bank.agent.governance.common.ErrorResponse;
import com.bank.agent.governance.security.InputSecurityException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * 应用层统一异常兜底：最高优先级留给治理层 GovernanceExceptionHandler（400/403/409），
 * 本 Advice 最低优先级，统一封装输入安全 400、Spring MVC 状态异常与 500，响应体含 traceId/timestamp。
 * 不向调用方泄漏异常堆栈或内部路径。
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class AgentExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(AgentExceptionHandler.class);

    @ExceptionHandler(InputSecurityException.class)
    public ResponseEntity<Map<String, Object>> inputBlocked(InputSecurityException e) {
        return ResponseEntity.badRequest()
                .body(ErrorResponse.body(400, "input_security_blocked", e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handle(Exception e) {
        if (e instanceof org.springframework.web.ErrorResponse webError
                && webError.getStatusCode().value() < 500) {
            int status = webError.getStatusCode().value();
            String detail = webError.getBody() == null ? null : webError.getBody().getDetail();
            return ResponseEntity.status(status)
                    .body(ErrorResponse.body(status, errorCode(status), detail));
        }
        log.error("未预期异常", e);
        return ResponseEntity.internalServerError()
                .body(ErrorResponse.body(500, "internal_error", "服务内部错误，详见服务端日志"));
    }

    private static String errorCode(int status) {
        return switch (status) {
            case 400 -> "bad_request";
            case 401 -> "unauthorized";
            case 403 -> "access_denied";
            case 404 -> "not_found";
            case 405 -> "method_not_allowed";
            case 408 -> "timeout";
            case 413 -> "payload_too_large";
            case 415 -> "unsupported_media_type";
            case 429 -> "rate_limited";
            default -> "http_" + status;
        };
    }
}

package com.bank.agent.app.web;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class RequestSizeLimitFilterTest {

    @Test
    void rejectsOversizedBodyOnConfiguredPath() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(16, List.of("/api/**"));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/demo/ask");
        request.setContent("01234567890123456789".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, resp) -> fail("超限请求不应进入后续链路"));
        assertEquals(413, response.getStatus());
    }

    @Test
    void rejectsChunkedOversizedBodyWithoutContentLength() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(8, List.of("/api/**"));
        // 模拟 chunked 传输：不提供 Content-Length，只能流式读取判定
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/demo/ask") {
            @Override
            public long getContentLengthLong() {
                return -1;
            }

            @Override
            public int getContentLength() {
                return -1;
            }
        };
        request.setContent("0123456789".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, resp) -> fail("chunked 超限请求不应进入后续链路"));
        assertEquals(413, response.getStatus());
    }

    @Test
    void passesThroughWithinLimitAndKeepsBodyReadable() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(64, List.of("/api/**"));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/demo/ask");
        request.setContent("{\"query\":\"你好\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean passed = new AtomicBoolean(false);
        AtomicReference<String> body = new AtomicReference<>();
        filter.doFilter(request, response, (req, resp) -> {
            passed.set(true);
            body.set(new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        });
        assertTrue(passed.get());
        assertEquals("{\"query\":\"你好\"}", body.get());
        assertFalse(response.getStatus() == 413);
    }

    @Test
    void skipsPathsOutsideConfiguration() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(4, List.of("/api/limited/**"));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/other/ask");
        request.setContent("0123456789".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean passed = new AtomicBoolean(false);
        filter.doFilter(request, response, (req, resp) -> passed.set(true));
        assertTrue(passed.get());
        assertFalse(response.getStatus() == 413);
    }
}

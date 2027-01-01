package com.bank.agent.governance.rbac;

import com.bank.agent.governance.config.GovernanceProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminPortIsolationFilterTest {

    private static final int ADMIN_PORT = 18090;
    private static final int BIZ_PORT = 18080;

    private AdminPortIsolationFilter filter() {
        GovernanceProperties.Rbac props = new GovernanceProperties.Rbac();
        props.setEnabled(true);
        props.setIsolatePorts(true);
        props.setAdminPort(ADMIN_PORT);
        props.setAdminPathPrefix("/admin/");
        return new AdminPortIsolationFilter(props);
    }

    private static MockHttpServletRequest request(String path, int localPort) {
        return new MockHttpServletRequest("GET", path) {
            @Override
            public int getLocalPort() {
                return localPort;
            }
        };
    }

    @Test
    void adminApiBlockedOnBusinessPort() throws Exception {
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean passed = new AtomicBoolean(false);
        filter().doFilter(request("/admin/api/overview", BIZ_PORT), resp,
                (req, res) -> passed.set(true));
        assertEquals(403, resp.getStatus());
        assertFalse(passed.get());
    }

    @Test
    void adminHtmlBlockedOnBusinessPort() throws Exception {
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean passed = new AtomicBoolean(false);
        filter().doFilter(request("/admin.html", BIZ_PORT), resp,
                (req, res) -> passed.set(true));
        assertEquals(403, resp.getStatus());
        assertFalse(passed.get());
    }

    @Test
    void adminPathsAllowedOnAdminPort() throws Exception {
        for (String path : new String[]{"/admin", "/admin.html", "/admin/api/overview"}) {
            MockHttpServletResponse resp = new MockHttpServletResponse();
            AtomicBoolean passed = new AtomicBoolean(false);
            filter().doFilter(request(path, ADMIN_PORT), resp, (req, res) -> passed.set(true));
            assertTrue(passed.get(), "管理端口应放行: " + path);
            assertEquals(200, resp.getStatus());
        }
    }

    @Test
    void businessPathAllowedOnBusinessPort() throws Exception {
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean passed = new AtomicBoolean(false);
        filter().doFilter(request("/api/qc/health", BIZ_PORT), resp, (req, res) -> passed.set(true));
        assertTrue(passed.get());
    }

    @Test
    void isolationStillAppliesWhenRbacDisabled() throws Exception {
        GovernanceProperties.Rbac props = new GovernanceProperties.Rbac();
        props.setEnabled(false);
        props.setIsolatePorts(true);
        props.setAdminPort(ADMIN_PORT);
        props.setAdminPathPrefix("/admin/");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean passed = new AtomicBoolean(false);
        new AdminPortIsolationFilter(props).doFilter(request("/admin/api/governance/eval/sets", BIZ_PORT),
                resp, (req, res) -> passed.set(true));
        assertEquals(403, resp.getStatus(), "关闭 RBAC 授权不得放开管理面端口隔离");
        assertFalse(passed.get());
    }

    @Test
    void adminPathsBlockedWhenAdminPortDisabled() throws Exception {
        GovernanceProperties.Rbac props = new GovernanceProperties.Rbac();
        props.setIsolatePorts(true);
        props.setAdminPort(0);
        props.setAdminPathPrefix("/admin/");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean passed = new AtomicBoolean(false);
        new AdminPortIsolationFilter(props).doFilter(request("/admin/api/overview", BIZ_PORT),
                resp, (req, res) -> passed.set(true));
        assertEquals(403, resp.getStatus());
        assertFalse(passed.get());
    }

    @Test
    void isolationCanBeDisabledExplicitly() throws Exception {
        GovernanceProperties.Rbac props = new GovernanceProperties.Rbac();
        props.setIsolatePorts(false);
        props.setAdminPort(ADMIN_PORT);
        props.setAdminPathPrefix("/admin/");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean passed = new AtomicBoolean(false);
        new AdminPortIsolationFilter(props).doFilter(request("/admin/api/overview", BIZ_PORT),
                resp, (req, res) -> passed.set(true));
        assertTrue(passed.get());
        assertEquals(200, resp.getStatus());
    }
}

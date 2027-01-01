package com.bank.agent.app.audit;

import com.bank.agent.governance.audit.AuditEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonlFileAuditArchiveSinkTest {

    @TempDir
    Path tempDir;

    @Test
    void writesPerTenantDailyJsonlLines() throws Exception {
        JsonlFileAuditArchiveSink sink = new JsonlFileAuditArchiveSink(tempDir, new ObjectMapper());
        AuditEvent e1 = AuditEvent.of("tool_call").tenantId("tenant-a").action("tool_call")
                .decision("ALLOWED").traceId("t-1");
        AuditEvent e2 = AuditEvent.of("rbac_denied").tenantId("tenant-a").decision("DENIED").traceId("t-2");
        sink.archive(e1, 1);
        sink.archive(e2, 2);

        Path tenantDir = tempDir.resolve("tenant-a");
        assertTrue(Files.isDirectory(tenantDir));
        try (var stream = Files.list(tenantDir)) {
            List<Path> files = stream.toList();
            assertEquals(1, files.size());
            List<String> lines = Files.readAllLines(files.get(0), StandardCharsets.UTF_8);
            assertEquals(2, lines.size());
            assertTrue(lines.get(0).contains("\"action\":\"tool_call\""));
            assertTrue(lines.get(1).contains("rbac_denied"));
        }
    }

    @Test
    void missingTenantFallsBackToUnderscoreDirectory() {
        JsonlFileAuditArchiveSink sink = new JsonlFileAuditArchiveSink(tempDir, new ObjectMapper());
        sink.archive(AuditEvent.of("agent_preflight").traceId("t-3"), 1);
        assertTrue(Files.isDirectory(tempDir.resolve("_")));
    }

    @Test
    void badRootDoesNotThrow() {
        Path file = tempDir.resolve("not-a-dir");
        try {
            Files.writeString(file, "x");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        JsonlFileAuditArchiveSink sink = new JsonlFileAuditArchiveSink(file.resolve("child"), new ObjectMapper());
        // 写入失败只记日志，不向主流程抛异常
        sink.archive(AuditEvent.of("x").tenantId("t"), 1);
    }
}

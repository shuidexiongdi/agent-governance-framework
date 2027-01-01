package com.bank.agent.app.audit;

import com.bank.agent.governance.audit.AuditArchiveSink;
import com.bank.agent.governance.audit.AuditEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * 默认审计冷归档实现：按 tenant/yyyy-MM-dd.jsonl 分片追加已脱敏的审计事件（UTC 日期）。
 * 零额外依赖、异常不外抛（只记告警）；生产如需对象存储可提供自定义 AuditArchiveSink 覆盖本 Bean。
 */
public class JsonlFileAuditArchiveSink implements AuditArchiveSink {

    private static final Logger log = LoggerFactory.getLogger(JsonlFileAuditArchiveSink.class);

    private final Path root;
    private final ObjectMapper objectMapper;

    public JsonlFileAuditArchiveSink(Path archiveRoot, ObjectMapper objectMapper) {
        this.root = archiveRoot.toAbsolutePath();
        this.objectMapper = objectMapper.copy().findAndRegisterModules();
        try {
            Files.createDirectories(root);
        } catch (Exception e) {
            log.warn("审计归档根目录创建失败 root={} err={}", root, e.getMessage());
        }
    }

    @Override
    public void archive(AuditEvent event, long seq) {
        if (event == null) {
            return;
        }
        String tenant = sanitize(event.getTenantId());
        LocalDate day = event.getCreatedAt() == null
                ? LocalDate.now(ZoneOffset.UTC)
                : LocalDate.ofInstant(event.getCreatedAt(), ZoneOffset.UTC);
        Path file = root.resolve(tenant).resolve(day + ".jsonl");
        try {
            Files.createDirectories(file.getParent());
            byte[] line = (objectMapper.writeValueAsString(event) + "\n").getBytes(StandardCharsets.UTF_8);
            Files.write(file, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            log.warn("审计冷归档写入失败 tenant={} action={} err={}",
                    tenant, event.getAction(), e.getMessage());
        }
    }

    private static String sanitize(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return "_";
        }
        String safe = tenantId.replaceAll("[^A-Za-z0-9_-]", "_");
        return safe.isBlank() ? "_" : safe;
    }
}

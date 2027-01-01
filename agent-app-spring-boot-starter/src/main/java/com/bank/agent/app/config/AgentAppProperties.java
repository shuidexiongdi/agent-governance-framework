package com.bank.agent.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * 应用基础层配置：场景标识、身份接入方式、请求体上限、演示环境放行路径。
 * 业务应用只需覆盖差异项，其余走默认值。
 */
@ConfigurationProperties(prefix = "agent.app")
public class AgentAppProperties {

    /** 场景标识：写入 AgentContext.scenario，用于审计/指标/工作区隔离。 */
    private String scenario = "default";

    private final Auth auth = new Auth();
    private final RequestLimit requestLimit = new RequestLimit();
    private final Demo demo = new Demo();
    private final Audit audit = new Audit();

    public String getScenario() { return scenario; }
    public void setScenario(String scenario) { this.scenario = scenario; }
    public Auth getAuth() { return auth; }
    public RequestLimit getRequestLimit() { return requestLimit; }
    public Demo getDemo() { return demo; }
    public Audit getAudit() { return audit; }

    /**
     * 身份接入方式。
     * demo profile 默认启用 X-* Header 身份（本地演示）；prod profile 默认走网关 JWT
     * （DefaultJwtTokenParser），仅显式打开 headerIdentityEnabled 才使用 Header 身份（仅限联调，禁止上线）。
     */
    public static class Auth {
        private boolean headerIdentityEnabled = false;
        /** 无需身份即可访问的公开路径（Ant 风格）。prod 默认仅放行健康检查探针。 */
        private List<String> publicPaths = List.of("/actuator/health", "/actuator/health/**");

        public boolean isHeaderIdentityEnabled() { return headerIdentityEnabled; }
        public void setHeaderIdentityEnabled(boolean headerIdentityEnabled) {
            this.headerIdentityEnabled = headerIdentityEnabled;
        }
        public List<String> getPublicPaths() { return publicPaths; }
        public void setPublicPaths(List<String> publicPaths) {
            this.publicPaths = publicPaths == null ? List.of() : publicPaths;
        }
    }

    /** 业务接口请求体大小上限（默认 2MB）。 */
    public static class RequestLimit {
        private long maxBodyBytes = 2 * 1024 * 1024L;
        /** 生效路径（Ant 风格），限制在这些路径上读取请求体。 */
        private List<String> paths = List.of("/api/**");

        public long getMaxBodyBytes() { return maxBodyBytes; }
        public void setMaxBodyBytes(long maxBodyBytes) { this.maxBodyBytes = maxBodyBytes; }
        public List<String> getPaths() { return paths; }
        public void setPaths(List<String> paths) { this.paths = paths == null ? List.of() : paths; }
    }

    /** 审计冷归档（文件实现，空值表示不启用，默认关闭）。 */
    public static class Audit {
        /** 归档根目录，按 tenant/yyyy-MM-dd.jsonl 分片；生产建议挂独立持久卷。 */
        private String archiveRoot = "";

        public String getArchiveRoot() { return archiveRoot; }
        public void setArchiveRoot(String archiveRoot) { this.archiveRoot = archiveRoot; }
    }

    /** demo 环境放行静态资源路径（API 仍强制鉴权）。 */
    public static class Demo {
        private List<String> publicPaths = List.of(
                "/", "/index.html", "/admin", "/admin.html",
                "/favicon.ico", "/static/**", "/actuator/**");

        public List<String> getPublicPaths() { return publicPaths; }
        public void setPublicPaths(List<String> publicPaths) {
            this.publicPaths = publicPaths == null ? List.of() : publicPaths;
        }
    }
}

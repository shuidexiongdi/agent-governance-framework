package com.bank.agent.app.config;

import com.bank.agent.governance.config.GovernanceProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * prod 输入安全默认值：未显式设置 agent.governance.security.fail-open 时默认 fail-close；
 * 业务若显式设 true，保留配置但记录告警（需风险评审认可）。
 */
final class ProdSecurityDefaults {

    private static final Logger log = LoggerFactory.getLogger(ProdSecurityDefaults.class);

    private ProdSecurityDefaults() {
    }

    static void apply(GovernanceProperties props) {
        if (props.getSecurity() == null) {
            return;
        }
        if (props.getSecurity().getFailOpenRaw() == null) {
            props.getSecurity().setFailOpen(false);
            log.info("prod profile 未显式配置 agent.governance.security.fail-open，默认按 fail-close 运行");
        } else if (props.getSecurity().isFailOpen()) {
            log.warn("prod profile 显式开启输入安全 fail-open（agent.governance.security.fail-open=true），"
                    + "检测异常时将放行，请确认已经风险评估");
        }
    }
}

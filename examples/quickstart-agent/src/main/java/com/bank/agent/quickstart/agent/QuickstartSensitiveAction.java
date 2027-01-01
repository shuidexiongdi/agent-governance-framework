package com.bank.agent.quickstart.agent;

import com.bank.agent.governance.common.RiskLevel;
import com.bank.agent.governance.hitl.Sensitive;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 高风险动作示例：独立 Bean + @Sensitive，由治理层切面强制挂起等待 COMPLIANCE 审批。
 * 注意不能与调用方写在同一个类里自调用，否则 Spring AOP 代理不生效。
 */
@Component
public class QuickstartSensitiveAction {

    private static final Logger log = LoggerFactory.getLogger(QuickstartSensitiveAction.class);

    @Sensitive(value = "quickstart.close_case", level = RiskLevel.HIGH,
            approverRole = "COMPLIANCE", reason = "高风险结案结论提交示例")
    public void closeCase(String tenantId, String query) {
        log.info("高风险动作已获审批并执行 tenant={} query={}", tenantId, query);
    }
}

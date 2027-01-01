package com.bank.agent.quickstart;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 新场景快速上手示例：一个最小合规 Agent。
 * 只依赖框架 Starter，不写任何租户/鉴权/审计/HITL 样板代码。
 */
@SpringBootApplication
public class QuickstartApplication {

    public static void main(String[] args) {
        SpringApplication.run(QuickstartApplication.class, args);
    }
}

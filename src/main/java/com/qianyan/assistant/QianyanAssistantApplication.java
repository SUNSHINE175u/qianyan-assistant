package com.qianyan.assistant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 千言 AI 智能助手入口。
 * 技术文档问答 Agent：两阶段混合检索 / 运行时增量入库 / Agent Skills / MCP 联网搜索 / 邮件。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class QianyanAssistantApplication {

    public static void main(String[] args) {
        SpringApplication.run(QianyanAssistantApplication.class, args);
    }
}
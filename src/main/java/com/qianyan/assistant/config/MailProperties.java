package com.qianyan.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/** 邮件工具安全边界：白名单 + 发送前确认。 */
@ConfigurationProperties(prefix = "qianyan.mail")
public record MailProperties(
        @DefaultValue("assistant@example.com") String from,
        @DefaultValue List<String> whitelist,
        @DefaultValue("true") boolean requireConfirm) {
}

package com.qianyan.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Agent Skills 目录配置（渐进式披露：元数据常驻，正文懒加载）。 */
@ConfigurationProperties(prefix = "qianyan.skills")
public record SkillsProperties(@DefaultValue("./skills") String dir) {
}

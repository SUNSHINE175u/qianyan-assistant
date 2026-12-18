package com.qianyan.assistant.agent.skill;

import com.qianyan.assistant.config.SkillsProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Agent Skills 注册表（渐进式披露 progressive disclosure）：
 * - 启动时扫描 skills/&lt;name&gt;/SKILL.md，仅解析 YAML frontmatter 元数据（name/description）；
 * - 元数据注入系统提示词的技能清单；正文在 Agent 命中技能时经 read_skill 工具按需读取。
 * 新增技能 = 新增一个目录文件，无需改代码。
 */
@Component
public class SkillRegistry {

    private static final Logger log = LoggerFactory.getLogger(SkillRegistry.class);

    private final SkillsProperties props;
    private final Map<String, SkillMeta> skills = new LinkedHashMap<>();

    public SkillRegistry(SkillsProperties props) {
        this.props = props;
    }

    /** 技能元数据（常驻上下文）；正文路径用于懒加载。 */
    public record SkillMeta(String name, String description, Path file) {
    }

    @PostConstruct
    public void load() {
        Path dir = Path.of(props.dir());
        if (!Files.isDirectory(dir)) {
            log.warn("技能目录不存在: {}（跳过技能加载）", dir.toAbsolutePath());
            return;
        }
        try (Stream<Path> paths = Files.list(dir)) {
            paths.filter(Files::isDirectory).forEach(sub -> {
                Path file = sub.resolve("SKILL.md");
                if (!Files.isRegularFile(file)) return;
                try {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    Map<String, Object> front = parseFrontmatter(text);
                    String name = str(front.get("name"), sub.getFileName().toString());
                    String description = str(front.get("description"), "");
                    skills.put(name, new SkillMeta(name, description, file));
                    log.info("加载技能元数据: {} - {}", name, description);
                } catch (Exception e) {
                    log.warn("技能文件解析失败 {}: {}", file, e.getMessage());
                }
            });
        } catch (Exception e) {
            log.warn("技能目录扫描失败: {}", e.getMessage());
        }
    }

    public List<SkillMeta> catalog() {
        return new ArrayList<>(skills.values());
    }

    /** 按需读取技能正文（去掉 frontmatter）。 */
    public String readBody(String name) {
        SkillMeta meta = skills.get(name);
        if (meta == null) {
            return "技能不存在: " + name + "。可用技能: " + String.join(", ", skills.keySet());
        }
        try {
            String text = Files.readString(meta.file(), StandardCharsets.UTF_8);
            return stripFrontmatter(text);
        } catch (Exception e) {
            return "技能正文读取失败: " + e.getMessage();
        }
    }

    /** 系统提示词中的技能清单（仅元数据，控制常驻 token）。 */
    public String catalogPrompt() {
        if (skills.isEmpty()) return "（当前无可用技能）";
        StringBuilder sb = new StringBuilder();
        for (SkillMeta m : skills.values()) {
            sb.append("- ").append(m.name()).append(": ").append(m.description()).append('\n');
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> parseFrontmatter(String text) {
        if (!text.startsWith("---")) return Map.of();
        int end = text.indexOf("\n---", 3);
        if (end < 0) return Map.of();
        String yaml = text.substring(3, end).trim();
        Object loaded = new Yaml().load(yaml);
        return loaded instanceof Map ? (Map<String, Object>) loaded : Map.of();
    }

    static String stripFrontmatter(String text) {
        if (!text.startsWith("---")) return text;
        int end = text.indexOf("\n---", 3);
        if (end < 0) return text;
        int bodyStart = text.indexOf('\n', end + 4);
        return bodyStart < 0 ? "" : text.substring(bodyStart + 1).trim();
    }

    private static String str(Object o, String fallback) {
        return o == null ? fallback : o.toString();
    }
}
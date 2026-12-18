package com.qianyan.assistant.web;

import com.qianyan.assistant.agent.skill.SkillRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 技能接口：元数据清单 + 正文查看（调试用）。 */
@RestController
@RequestMapping("/api/skills")
public class SkillController {

    private final SkillRegistry skillRegistry;

    public SkillController(SkillRegistry skillRegistry) {
        this.skillRegistry = skillRegistry;
    }

    @GetMapping
    public List<Map<String, String>> list() {
        return skillRegistry.catalog().stream()
                .map(m -> Map.of("name", m.name(), "description", m.description()))
                .toList();
    }

    @GetMapping("/{name}")
    public Map<String, String> body(@PathVariable String name) {
        return Map.of("name", name, "body", skillRegistry.readBody(name));
    }
}
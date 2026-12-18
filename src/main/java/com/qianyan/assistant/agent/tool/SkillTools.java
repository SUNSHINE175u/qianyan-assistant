package com.qianyan.assistant.agent.tool;

import com.qianyan.assistant.agent.skill.SkillRegistry;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

/**
 * 技能正文懒加载工具：渐进式披露的“按需读取”端。
 * 系统提示词只含技能元数据清单；Agent 判断任务匹配某技能时调用本工具读取完整规程。
 */
@Component
public class SkillTools {

    private final SkillRegistry skillRegistry;

    public SkillTools(SkillRegistry skillRegistry) {
        this.skillRegistry = skillRegistry;
    }

    @Tool(name = "read_skill",
            description = "读取指定技能的完整操作正文。当任务匹配技能清单中的某个技能时，先调用本工具获取规程再执行。")
    public String readSkill(@P("技能名称，如 kb-curator") String name) {
        return skillRegistry.readBody(name);
    }
}
package com.qianyan.assistant.agent.skill;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillRegistryParsingTest {

    private static final String SKILL = """
            ---
            name: kb-curator
            description: 知识库入库规程
            ---

            # 正文标题

            步骤一……
            """;

    @Test
    void parseFrontmatter() {
        Map<String, Object> front = SkillRegistry.parseFrontmatter(SKILL);
        assertEquals("kb-curator", front.get("name"));
        assertEquals("知识库入库规程", front.get("description"));
    }

    @Test
    void stripFrontmatterKeepsBody() {
        String body = SkillRegistry.stripFrontmatter(SKILL);
        assertTrue(body.startsWith("# 正文标题"));
        assertFalse(body.contains("name:"));
    }

    @Test
    void noFrontmatterReturnsAsIs() {
        assertEquals("plain text", SkillRegistry.stripFrontmatter("plain text"));
        assertTrue(SkillRegistry.parseFrontmatter("plain text").isEmpty());
    }
}
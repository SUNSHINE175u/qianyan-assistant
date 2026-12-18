package com.qianyan.assistant.ingestion;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownSectionSplitterTest {

    @Test
    void headingPathPreserved() {
        String md = """
                # 指南

                ## 安装

                执行安装命令即可完成安装，这里需要足够长度的正文内容来满足最小切分长度要求，因此补充一些说明文字，确保本小节正文超过五十字符从而独立成块。

                ## 配置

                配置文件的默认路径位于 conf 目录，这里同样补充足够长度的说明文字以满足最小切分长度的要求，确保本小节正文超过五十字符从而独立成块。
                """;
        List<MarkdownSectionSplitter.Section> sections = MarkdownSectionSplitter.split(md, "指南", 50, 1500);
        assertEquals(2, sections.size());
        assertEquals("指南 / 安装", sections.get(0).titlePath());
        assertEquals("指南 / 配置", sections.get(1).titlePath());
    }

    @Test
    void smallSectionMergedIntoPrevious() {
        String md = """
                ## A

                这一段正文足够长，可以满足最小长度要求，因此会独立成为一个切分块，不需要再补充更多文字。

                ## B

                短。
                """;
        List<MarkdownSectionSplitter.Section> sections = MarkdownSectionSplitter.split(md, "doc", 50, 1500);
        assertEquals(1, sections.size(), "过短小节应并入上一节");
        assertTrue(sections.get(0).content().contains("短。"));
    }

    @Test
    void longSectionSplitByParagraphKeepsPath() {
        String para = "这是一个较长的段落，用于测试超长小节的二次切分行为。".repeat(6);
        String md = "## 长节\n\n" + para + "\n\n" + para + "\n\n" + para;
        List<MarkdownSectionSplitter.Section> sections = MarkdownSectionSplitter.split(md, "doc", 50, 200);
        assertTrue(sections.size() >= 2, "超长小节应按段落二次切分");
        assertTrue(sections.stream().allMatch(s -> s.titlePath().equals("doc / 长节")),
                "二次切分必须保留标题路径");
    }
}
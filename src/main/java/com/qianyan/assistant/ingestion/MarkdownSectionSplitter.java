package com.qianyan.assistant.ingestion;

import java.util.ArrayList;
import java.util.List;

/**
 * 标题切分器（评测证明优于段落切分）：
 * - 以 Markdown H1~H4 标题为切分边界，每个 chunk 携带完整标题路径；
 * - 过短小节（< minChars）并入上一节；过长小节（> maxChars）按段落二次切分但保留标题路径。
 */
public final class MarkdownSectionSplitter {

    private MarkdownSectionSplitter() {
    }

    public record Section(String titlePath, String content) {
    }

    public static List<Section> split(String markdown, String docTitle, int minChars, int maxChars) {
        List<Section> sections = new ArrayList<>();
        String[] lines = markdown.split("\r?\n");
        String[] headingStack = new String[5]; // index 1..4 对应 H1..H4
        StringBuilder body = new StringBuilder();
        String currentPath = docTitle;

        for (String line : lines) {
            int level = headingLevel(line);
            if (level > 0) {
                flush(sections, currentPath, body, minChars);
                headingStack[level] = line.substring(level).trim();
                for (int i = level + 1; i <= 4; i++) headingStack[i] = null;
                currentPath = buildPath(docTitle, headingStack);
            } else {
                body.append(line).append('\n');
            }
        }
        flush(sections, currentPath, body, minChars);

        // 超长小节二次切分
        List<Section> result = new ArrayList<>();
        for (Section s : sections) {
            if (s.content().length() <= maxChars) {
                result.add(s);
            } else {
                result.addAll(splitLong(s, maxChars));
            }
        }
        return result;
    }

    private static void flush(List<Section> sections, String path, StringBuilder body, int minChars) {
        String text = body.toString().trim();
        body.setLength(0);
        if (text.isEmpty()) return;
        if (text.length() < minChars && !sections.isEmpty()) {
            Section prev = sections.remove(sections.size() - 1);
            sections.add(new Section(prev.titlePath(), prev.content() + "\n\n" + text));
        } else {
            sections.add(new Section(path, text));
        }
    }

    private static List<Section> splitLong(Section s, int maxChars) {
        List<Section> parts = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        for (String para : s.content().split("\n\\s*\n")) {
            if (buf.length() + para.length() + 2 > maxChars && buf.length() > 0) {
                parts.add(new Section(s.titlePath(), buf.toString().trim()));
                buf.setLength(0);
            }
            buf.append(para).append("\n\n");
        }
        if (buf.length() > 0) {
            parts.add(new Section(s.titlePath(), buf.toString().trim()));
        }
        return parts;
    }

    private static int headingLevel(String line) {
        if (!line.startsWith("#")) return 0;
        int n = 0;
        while (n < line.length() && line.charAt(n) == '#') n++;
        if (n >= 1 && n <= 4 && n < line.length() && line.charAt(n) == ' ') return n;
        return 0;
    }

    private static String buildPath(String docTitle, String[] stack) {
        StringBuilder sb = new StringBuilder(docTitle);
        for (int i = 1; i <= 4; i++) {
            // 与文档标题相同的标题（通常是正文 H1）不重复拼入路径
            if (stack[i] != null && !stack[i].equals(docTitle)) {
                sb.append(" / ").append(stack[i]);
            }
        }
        return sb.toString();
    }
}
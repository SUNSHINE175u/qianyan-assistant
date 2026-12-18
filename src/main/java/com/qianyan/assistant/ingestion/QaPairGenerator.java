package com.qianyan.assistant.ingestion;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.ChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * QA 对整理器：调用 Chat 模型把新增内容改写为若干“独立可读”的问答对。
 * 要求：每对自包含（不依赖“上文/该版本”等指代）、保留标题路径、只输出 JSON。
 * 解析失败返回空列表，由 IngestionService 回退到标题切分。
 */
@Component
public class QaPairGenerator {

    private static final Logger log = LoggerFactory.getLogger(QaPairGenerator.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ChatModel chatModel;

    public QaPairGenerator(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    /** 一个独立可读的问答对。 */
    public record QaPair(String question, String answer) {
    }

    public List<QaPair> generate(String title, String content, int maxPairs) {
        String prompt = """
                你是技术知识库管理员。请把下面的新增内容整理为最多 %d 个独立可读的问答对。
                要求：
                1. 每个问答对必须自包含：不依赖“上文”“该版本”“上面提到的”等指代，单独阅读即可理解；
                2. 问题覆盖内容的核心知识点，答案忠实于原文，不得编造；
                3. 保留原文中的关键术语、版本号、API 名称；
                4. 只输出 JSON 数组，格式：[{"question":"...","answer":"..."}]，不要输出其他文字。

                文档标题：%s
                文档内容：
                %s
                """.formatted(maxPairs, title, content);
        try {
            String resp = chatModel.chat(prompt);
            String json = extractJsonArray(resp);
            if (json == null) {
                log.warn("QA 对整理输出无法解析为 JSON 数组，回退标题切分");
                return List.of();
            }
            List<QaPair> pairs = MAPPER.readValue(json, new TypeReference<List<QaPair>>() {
            });
            return pairs.stream()
                    .filter(p -> p.question() != null && !p.question().isBlank()
                            && p.answer() != null && !p.answer().isBlank())
                    .limit(maxPairs)
                    .toList();
        } catch (Exception e) {
            log.warn("QA 对整理失败，回退标题切分: {}", e.getMessage());
            return List.of();
        }
    }

    /** 从模型输出中截取首个 '[' 到末个 ']' 的 JSON 数组片段。 */
    static String extractJsonArray(String text) {
        if (text == null) return null;
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        if (start < 0 || end <= start) return null;
        return text.substring(start, end + 1);
    }
}
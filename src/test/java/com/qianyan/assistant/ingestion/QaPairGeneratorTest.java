package com.qianyan.assistant.ingestion;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class QaPairGeneratorTest {

    @Test
    void extractJsonArrayFromNoisyOutput() {
        String resp = "好的，以下是整理结果：\n[{\"question\":\"q1\",\"answer\":\"a1\"}]\n希望对你有帮助。";
        assertEquals("[{\"question\":\"q1\",\"answer\":\"a1\"}]", QaPairGenerator.extractJsonArray(resp));
    }

    @Test
    void noArrayReturnsNull() {
        assertNull(QaPairGenerator.extractJsonArray("没有数组"));
        assertNull(QaPairGenerator.extractJsonArray(null));
    }
}
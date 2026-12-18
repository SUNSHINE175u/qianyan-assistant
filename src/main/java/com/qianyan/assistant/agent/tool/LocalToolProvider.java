package com.qianyan.assistant.agent.tool;

import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.agent.tool.ToolSpecifications;
import dev.langchain4j.service.tool.DefaultToolExecutor;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本地 @Tool 工具的 ToolProvider 适配：
 * 扫描工具对象上带 @Tool 注解的方法，生成 ToolSpecification + DefaultToolExecutor。
 * 规格在构造期一次性构建（本地工具集静态不变）。
 */
@Component
public class LocalToolProvider implements ToolProvider {

    private final Map<ToolSpecification, ToolExecutor> tools = new LinkedHashMap<>();

    public LocalToolProvider(KnowledgeSearchTool searchTool,
                             KnowledgeIngestTool ingestTool,
                             MailTool mailTool,
                             SkillTools skillTools) {
        register(List.of(searchTool, ingestTool, mailTool, skillTools));
    }

    private void register(List<Object> toolObjects) {
        for (Object obj : toolObjects) {
            for (Method m : obj.getClass().getMethods()) {
                if (!m.isAnnotationPresent(Tool.class)) continue;
                ToolSpecification spec = ToolSpecifications.toolSpecificationFrom(m);
                ToolExecutor executor = new DefaultToolExecutor(obj, m);
                tools.put(spec, executor);
            }
        }
    }

    @Override
    public ToolProviderResult provideTools(ToolProviderRequest request) {
        return ToolProviderResult.builder().addAll(tools).build();
    }
}
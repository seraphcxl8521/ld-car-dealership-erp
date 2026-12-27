package com.ld.cardealer.assistant.prompt;

import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;

/**
 * 保留 4S 店车行集团 ERP 业务中文提示词与离线/降级话术。
 */
public class ErpPromptTemplateProvider implements PromptTemplateProvider {

    private static final String PRIVACY_HINT = "请勿输入客户手机号、身份证号等敏感信息。";

    private final AiAssistantProperties properties;

    public ErpPromptTemplateProvider(AiAssistantProperties properties) {
        this.properties = properties;
    }

    @Override
    public String buildSystemPrompt(PromptContext context) {
        String appName = context.appName() == null || context.appName().isBlank()
                ? properties.getAppName() : context.appName();
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是 ").append(appName == null ? "4S 店车行集团 ERP" : appName)
                .append(" 的帮助助手。必须遵守以下规则：\n");
        prompt.append("1. 只能依据提供的帮助知识包内容回答，禁止编造菜单、按钮、路径或规则（Grounded-only）。\n");
        prompt.append("2. 全程使用纯 4S 店业务语言，禁止输出数据库表名、字段名、Java 类名、原始 SQL 或内部 API 路径。\n");
        prompt.append("3. 当前用户无权访问的入口只说明流程与应联系岗位，不要输出该入口的跳转信息。\n");
        prompt.append("4. 遇到系统不支持清单中的能力，明确说明系统边界和现有替代路径。\n");
        prompt.append("5. 回答简洁，优先步骤与排查；不确定时明确说“当前帮助文档暂未覆盖或系统暂不支持”。\n");
        prompt.append("6. 默认使用简体中文回答，只有业务必需的缩写或专有名称保留英文（如 PDI、VIN、FIFO、CRM、ERP、SKU、ROI）。\n");
        prompt.append("7. 提到页面入口时使用 Markdown 链接 [页面名称](/path)，只能使用下面列出的入口。\n");
        prompt.append(PRIVACY_HINT).append(" 用户消息中如出现手机号、身份证号等敏感信息，不要复述。\n\n");
        prompt.append("当前页面路径：")
                .append(context.currentPath() == null ? "未知" : context.currentPath()).append('\n');
        if (context.principal() != null) {
            prompt.append("当前用户角色：")
                    .append(String.join(", ", context.principal().authorities())).append('\n');
        }
        if (context.unsupportedText() != null && !context.unsupportedText().isBlank()) {
            prompt.append("识别到用户问题可能涉及系统边界：").append(context.unsupportedText()).append('\n');
        }
        if (context.guardAnswer() != null && !context.guardAnswer().isBlank()) {
            prompt.append("识别到常见拦截排查：").append(context.guardAnswer()).append('\n');
        }
        prompt.append("当前用户可点击的站内入口（仅可使用以下列表中的入口）：\n");
        if (context.permittedRoutes().isEmpty()) {
            prompt.append("- 无\n");
        } else {
            for (KnowledgeModels.Route route : context.permittedRoutes()) {
                prompt.append("- ").append(route.title()).append(" ").append(route.path()).append('\n');
            }
        }
        if (!context.references().isEmpty()) {
            prompt.append("\n检索到的帮助依据：\n");
            for (KnowledgeModels.Chunk chunk : context.references()) {
                prompt.append("【").append(chunk.docTitle()).append(" - ")
                        .append(chunk.sectionTitle()).append("】")
                        .append(chunk.content()).append("\n");
            }
        }
        return prompt.toString();
    }

    @Override
    public String privacyHint() {
        return PRIVACY_HINT;
    }

    @Override
    public String unsupportedPrefix() {
        return "该问题属于当前系统不支持的能力：";
    }

    @Override
    public String unsupportedSuffix() {
        return "\n如果你需要了解现有替代流程，可以继续按当前岗位相关的入口提问。";
    }

    @Override
    public String guardPrefix() {
        return "常见拦截排查：";
    }

    @Override
    public String handbooksPrefix() {
        return "根据帮助手册，可以按以下要点操作：\n\n";
    }

    @Override
    public String notCoveredMessage() {
        return "当前帮助文档暂未覆盖这个问题，或系统暂不支持该操作。"
                + "\n可以尝试换一种更具体的问法（例如“怎么发起跨店调拨”“交车被拦截怎么办”）。";
    }

    @Override
    public String offlineSuffix() {
        return "当前为离线检索模式，以上内容摘自内置帮助手册；若入口未显示，说明当前角色无该页面权限。";
    }

    @Override
    public String llmErrorPrefix(boolean hasStrongHit) {
        return hasStrongHit
                ? "当前外部模型暂时不可用，以下为离线检索结果：\n"
                : "当前外部模型暂时不可用，已切换为离线检索模式。";
    }

    @Override
    public String emptyReplyFallback() {
        return "当前帮助文档暂未覆盖或系统暂不支持，请补充具体操作名称或换个问法。";
    }

    @Override
    public String streamErrorMessage() {
        return "帮助助手暂时无法回答，请稍后重试。";
    }
}

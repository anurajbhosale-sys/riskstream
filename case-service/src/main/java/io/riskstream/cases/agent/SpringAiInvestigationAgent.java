package io.riskstream.cases.agent;

import org.springframework.ai.chat.client.ChatClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** LLM-backed investigator (OpenAI or Anthropic through Spring AI), configured by environment variables. */
public class SpringAiInvestigationAgent implements InvestigationAgent {

    private final ChatClient chat;
    private final InvestigationTools tools;
    private final String provider;
    private final String model;
    private final JsonMapper json = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    public SpringAiInvestigationAgent(ChatClient chat, InvestigationTools tools, String provider, String model) {
        this.chat = chat;
        this.tools = tools;
        this.provider = provider;
        this.model = model;
    }

    @Override
    public String provider() {
        return provider;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public AgentOutput investigate(CaseContext ctx, EvidenceLedger ledger) {
        String content = chat.prompt()
                .system(PromptBuilder.SYSTEM_PROMPT)
                .user(PromptBuilder.userPrompt(ctx))
                .tools(new AgentToolset(tools, ledger, ctx.caseId(), ctx.transactionId(), ctx.accountId()))
                .call()
                .content();
        return parse(content);
    }

    /** Extracts the JSON object from the reply; anything unparseable is an invalid output, not a crash. */
    AgentOutput parse(String content) {
        if (content == null) {
            throw new InvalidAgentOutputException("empty reply", null);
        }
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new InvalidAgentOutputException("reply contains no JSON object", content);
        }
        try {
            return json.readValue(content.substring(start, end + 1), AgentOutput.class);
        } catch (JacksonException e) {
            throw new InvalidAgentOutputException("reply is not valid AgentOutput JSON: " + e.getOriginalMessage(),
                    content);
        }
    }
}

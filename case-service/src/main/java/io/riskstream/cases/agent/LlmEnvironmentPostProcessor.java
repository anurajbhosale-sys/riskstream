package io.riskstream.cases.agent;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Maps the single switch {@code RISKSTREAM_LLM_PROVIDER} (stub | openai | anthropic) onto Spring AI's model
 * selection properties, so only the chosen chat model is auto-configured and nothing else from the provider
 * starters (embeddings, images, audio, moderation) is created. With {@code stub}, no Spring AI model is created
 * at all and no network call is ever made.
 */
public class LlmEnvironmentPostProcessor implements EnvironmentPostProcessor {

    static final String DEFAULT_ANTHROPIC_MODEL = "claude-opus-5-5";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication app) {
        String provider = env.getProperty("riskstream.llm.provider", "stub").trim().toLowerCase(Locale.ROOT);
        String model = env.getProperty("riskstream.llm.model", "").trim();
        Map<String, Object> p = new HashMap<>();
        for (String k : new String[] {"embedding", "embedding.text", "embedding.multimodal", "image",
                "audio.speech", "audio.transcription", "moderation", "decision"}) {
            p.put("spring.ai.model." + k, "none");
        }
        switch (provider) {
            case "stub" -> p.put("spring.ai.model.chat", "none");
            case "anthropic" -> {
                p.put("spring.ai.model.chat", "anthropic");
                p.put("spring.ai.anthropic.api-key", env.getProperty("ANTHROPIC_API_KEY", ""));
                p.put("spring.ai.anthropic.chat.options.model", model.isEmpty() ? DEFAULT_ANTHROPIC_MODEL : model);
            }
            case "openai" -> {
                if (model.isEmpty()) {
                    throw new IllegalStateException("RISKSTREAM_LLM_MODEL is required when RISKSTREAM_LLM_PROVIDER=openai");
                }
                p.put("spring.ai.model.chat", "openai");
                p.put("spring.ai.openai.api-key", env.getProperty("OPENAI_API_KEY", ""));
                p.put("spring.ai.openai.base-url", env.getProperty("OPENAI_BASE_URL", "https://api.openai.com"));
                p.put("spring.ai.openai.chat.options.model", model);
            }
            default -> throw new IllegalStateException(
                    "unknown RISKSTREAM_LLM_PROVIDER '" + provider + "' (expected stub, openai or anthropic)");
        }
        p.put("riskstream.llm.resolved-model", provider.equals("stub") ? "deterministic-knn-v1"
                : String.valueOf(p.getOrDefault("spring.ai.anthropic.chat.options.model",
                p.get("spring.ai.openai.chat.options.model"))));
        env.getPropertySources().addFirst(new MapPropertySource("riskstreamLlm", p));
    }
}

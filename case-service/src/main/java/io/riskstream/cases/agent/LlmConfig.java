package io.riskstream.cases.agent;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class LlmConfig {

    private static final Logger log = LoggerFactory.getLogger(LlmConfig.class);

    @Bean
    InvestigationAgent investigationAgent(@Value("${riskstream.llm.provider:stub}") String provider,
                                          @Value("${riskstream.llm.resolved-model:}") String model,
                                          ObjectProvider<ChatModel> chatModel, InvestigationTools tools) {
        if ("stub".equalsIgnoreCase(provider)) {
            log.info("investigation agent: deterministic stub (no LLM calls)");
            return new StubInvestigationAgent();
        }
        ChatModel m = chatModel.getIfAvailable();
        if (m == null) {
            throw new IllegalStateException("provider " + provider + " selected but no Spring AI ChatModel was created");
        }
        log.info("investigation agent: {} model {}", provider, model);
        return new SpringAiInvestigationAgent(ChatClient.create(m), tools, provider.toLowerCase(), model);
    }

    @Bean
    GuardedInvestigator guardedInvestigator(InvestigationAgent agent, CircuitBreakerRegistry breakers,
                                            TimeLimiterRegistry limiters, MeterRegistry meters) {
        return new GuardedInvestigator(agent, breakers.circuitBreaker("llm"), limiters.timeLimiter("llm"), meters);
    }
}

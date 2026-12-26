package io.riskstream.cases;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.jdbc.core.simple.JdbcClient;

@AnalyzeClasses(packages = "io.riskstream.cases", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    /** The agent's data access is read-only: the tool class never issues an UPDATE/INSERT/DELETE. */
    @ArchTest
    static final ArchRule agentToolsAreReadOnly = noClasses().that()
            .haveSimpleNameStartingWith("InvestigationTools").or().haveSimpleName("AgentToolset")
            .should().callMethod(JdbcClient.StatementSpec.class, "update");

    /** Agents and guardrails cannot reach case state, the audit log or Kafka: only the orchestrator can. */
    @ArchTest
    static final ArchRule agentsCannotChangeCases = noClasses().that()
            .resideInAPackage("..agent..")
            .and().doNotHaveSimpleName("InvestigationService")
            .and().haveNameNotMatching(".*\\.InvestigationRepository(\\$.*)?")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository")
            .orShould().dependOnClassesThat().haveSimpleName("AuditLog")
            .orShould().dependOnClassesThat().resideInAPackage("org.springframework.kafka..");

    @ArchTest
    static final ArchRule guardrailsAreFrameworkFree = noClasses().that()
            .haveSimpleName("OutputValidator").or().haveSimpleName("InjectionDetector")
            .or().haveSimpleName("PromptBuilder").or().haveSimpleName("StubInvestigationAgent")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "java.sql..");
}

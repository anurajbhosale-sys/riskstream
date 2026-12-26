package io.riskstream.risk;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "io.riskstream.risk", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    /** Scoring logic is plain Java: deterministic, unit-testable, reusable offline. */
    @ArchTest
    static final ArchRule scoringCoreIsFrameworkFree = noClasses().that()
            .haveSimpleNameStartingWith("RuleType").or().haveSimpleName("RuleEngine")
            .or().haveSimpleName("RuleDefinition").or().haveSimpleName("Ruleset").or().haveSimpleName("Evaluation")
            .or().haveSimpleName("FeatureCalculator").or().haveSimpleName("FeatureVector")
            .or().haveSimpleName("HistoryEvent").or().haveSimpleName("SeedRulesets")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "org.apache.kafka..",
                    "tools.jackson..", "io.lettuce..", "java.sql..");

    @ArchTest
    static final ArchRule apiDoesNotTalkToKafkaDirectly = noClasses().that().resideInAPackage("..api..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.kafka..", "org.apache.kafka..");

    @ArchTest
    static final ArchRule decisionsPublishOnlyThroughOutbox = noClasses().that().resideInAPackage("..decision..")
            .should().dependOnClassesThat().resideInAPackage("org.springframework.kafka..");

    @ArchTest
    static final ArchRule featureStoresImplementTheInterface = classes().that().resideInAPackage("..features..")
            .and().haveSimpleNameEndingWith("FeatureStore").and().areNotInterfaces()
            .should().implement(io.riskstream.risk.features.FeatureStore.class);
}

package io.riskstream.transaction;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "io.riskstream.transaction", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule domainDoesNotDependOnWebLayer = noClasses().that()
            .resideInAPackage("..domain..").should().dependOnClassesThat()
            .resideInAnyPackage("..api..", "org.springframework.web..", "jakarta.servlet..");

    @ArchTest
    static final ArchRule controllersDoNotTouchJdbcOrKafka = noClasses().that()
            .resideInAPackage("..api..").should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework.jdbc..", "org.springframework.kafka..", "..outbox..");

    @ArchTest
    static final ArchRule onlyRelayTalksToKafka = noClasses().that()
            .resideOutsideOfPackages("..outbox..", "..config..").should().dependOnClassesThat()
            .resideInAPackage("org.springframework.kafka.core..");
}

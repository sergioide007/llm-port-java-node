package com.codigosintetico.llmport;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La regla de dependencia del proyecto, escrita con ArchUnit como en un proyecto real:
 * el núcleo (domain, application) no conoce infraestructura, evaluación ni frameworks.
 * Equivale a ArchitectureTest.java, que revisa el código fuente sin dependencias.
 */
class ArchitectureRulesTest {

    private static final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.codigosintetico.llmport");

    @Test
    @DisplayName("domain y application no dependen de infrastructure ni de eval")
    void coreDoesNotKnowTheOuterRings() {
        noClasses().that().resideInAnyPackage("..domain..", "..application..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("..infrastructure..", "..eval..")
                .check(classes);
    }

    @Test
    @DisplayName("domain no depende de application")
    void domainDoesNotKnowApplication() {
        noClasses().that().resideInAPackage("..domain..")
                .should().dependOnClassesThat().resideInAPackage("..application..")
                .check(classes);
    }

    @Test
    @DisplayName("el núcleo no usa frameworks ni APIs de red")
    void coreHasNoFrameworksOrNetwork() {
        noClasses().that().resideInAnyPackage("..domain..", "..application..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("org.springframework..", "jakarta..", "com.fasterxml..",
                        "okhttp3..", "io.netty..", "java.net..")
                .check(classes);
    }

    @Test
    @DisplayName("solo infrastructure conoce proveedores por nombre de clase")
    void providerNamesStayInInfrastructure() {
        classes().that().haveNameMatching(".*(OpenAi|Anthropic|Ollama|Gemini|Llama|Claude|Gpt).*")
                .should().resideInAPackage("..infrastructure..")
                .check(classes);
    }
}

package com.kitchensink.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Keeps the migration finished: legacy APIs cannot creep back in, and layers stay separate. */
@AnalyzeClasses(packages = "com.kitchensink", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule noLegacyPlatformApis = noClasses().should().dependOnClassesThat().resideInAnyPackage(
            "jakarta.persistence..", "jakarta.ejb..", "jakarta.faces..", "jakarta.enterprise..",
            "jakarta.ws.rs..", "org.jboss..", "java.sql..");

    @ArchTest
    static final ArchRule membersDoNotKnowAboutTheWeb = noClasses().that().resideInAPackage("..member..")
            .should().dependOnClassesThat().resideInAnyPackage("..web..", "..security..", "jakarta.servlet..");

    @ArchTest
    static final ArchRule webGoesThroughTheService = noClasses().that().resideInAPackage("..web..")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository");
}

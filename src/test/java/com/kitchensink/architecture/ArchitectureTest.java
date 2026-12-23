package com.kitchensink.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.GeneralCodingRules;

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

    /** So the migration package, and its relational database driver, can be deleted after the switch. */
    @ArchTest
    static final ArchRule nothingDependsOnTheMigration = noClasses().that().resideOutsideOfPackage("..migration..")
            .should().dependOnClassesThat().resideInAnyPackage("..migration..", "org.springframework.jdbc..");

    @ArchTest
    static final ArchRule webGoesThroughTheService = noClasses().that().resideInAPackage("..web..")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository");

    /** Packages can be understood, tested and moved one at a time. */
    @ArchTest
    static final ArchRule packagesHaveNoCycles = slices().matching("com.kitchensink.(*)..").should().beFreeOfCycles();

    /** Dependencies arrive through the constructor, so they are visible and can be replaced in a test. */
    @ArchTest
    static final ArchRule noFieldInjection = GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;
}

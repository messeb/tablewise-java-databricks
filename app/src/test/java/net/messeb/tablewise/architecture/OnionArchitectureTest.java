package net.messeb.tablewise.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.onionArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import net.messeb.tablewise.application.UseCase;

/** The dependency rules of the onion, checked on every build. */
@AnalyzeClasses(packages = "net.messeb.tablewise", importOptions = ImportOption.DoNotIncludeTests.class)
class OnionArchitectureTest {

    @ArchTest
    static final ArchRule onion = onionArchitecture()
            .domainModels("..domain..")
            .applicationServices("..application..")
            .adapter("persistence & platform", "..infrastructure..")
            .adapter("web", "..web..")
            .withOptionalLayers(true)
            // the composition root may see every ring
            .ignoreDependency(net.messeb.tablewise.TablewiseApplication.class, Object.class);

    @ArchTest
    static final ArchRule domainIsPlainJava = classes().that().resideInAPackage("..domain..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("..domain..", "java..")
            .because("the domain model must not depend on frameworks, SDKs or serialization");

    @ArchTest
    static final ArchRule applicationIsFrameworkFree = classes().that().resideInAPackage("..application..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("..domain..", "..application..", "java..")
            .because("use cases talk to the outside world only through their ports");

    @ArchTest
    static final ArchRule webDoesNotReachIntoInfrastructure = noClasses().that().resideInAPackage("..web..")
            .should().dependOnClassesThat().resideInAPackage("..infrastructure..");

    @ArchTest
    static final ArchRule databricksSdkOnlyInItsAdapter = noClasses().that().resideOutsideOfPackages(
                    "..infrastructure.databricks..", "..infrastructure.config..")
            .should().dependOnClassesThat().resideInAPackage("com.databricks..")
            .because("the Databricks SDK is an implementation detail of the Databricks adapters");

    @ArchTest
    static final ArchRule useCasesLiveInTheApplicationRing = classes().that().areAnnotatedWith(UseCase.class)
            .should().resideInAPackage("..application..");

    @ArchTest
    static final ArchRule noCyclesBetweenFeatures = slices().matching("net.messeb.tablewise.(*).(*)..")
            .should().beFreeOfCycles();
}

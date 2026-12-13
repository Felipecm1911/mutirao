package br.com.mutirao;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RestController;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Regras de arquitetura que antes eram só combinadas: agora quebram o build. */
@AnalyzeClasses(packages = "br.com.mutirao", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    /** Regras puras (permissão, posição no quadro…) são Java puro: testáveis sem Spring e sem banco. */
    @ArchTest
    static final ArchRule regrasPurasNaoConhecemFramework = classes()
            .that().resideInAnyPackage("..domain..").and().resideOutsideOfPackage("..users.domain..")
            .and().resideOutsideOfPackage("..auth.domain..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "br.com.mutirao..domain..");

    /** Funcionalidades não formam ciclos (ex.: tarefas ↔ comentários). */
    @ArchTest
    static final ArchRule semCiclosEntreFuncionalidades = slices().matching("br.com.mutirao.(*)..").should().beFreeOfCycles();

    /** Controllers são a borda: ninguém chama um controller. */
    @ArchTest
    static final ArchRule ninguemDependeDeController = noClasses()
            .should().dependOnClassesThat().areAnnotatedWith(RestController.class);

    /** Toda decisão de acesso a projeto passa pelo ProjectAccess: ninguém lê project_member para autorizar por conta própria. */
    @ArchTest
    static final ArchRule acessoSoPelaRegraUnica = noClasses()
            .that().resideOutsideOfPackages("..projects..", "..orgs..")
            .should().dependOnClassesThat().haveSimpleName("Access");

    /** Injeção por construtor: dependência explícita e objeto testável sem Spring. */
    @ArchTest
    static final ArchRule semInjecaoEmCampo = noFields().should().beAnnotatedWith(Autowired.class);
}

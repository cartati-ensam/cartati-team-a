package com.cartati.acquirer;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

/**
 * acquirer-service holds two modules (ADR-0004): payment (P1 Hanane) and merchant (P2 Mohamed). A module
 * reaches the other only through its service package, so each one can change safely and could become a
 * separate service again.
 */
class ModuleBoundariesTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.cartati.acquirer");

    private static final String[] INTERNALS = {"repository", "domain", "web", "client", "messaging", "mapper"};

    @Test
    void merchantUsesPaymentOnlyThroughItsServices() {
        onlyThroughServices("merchant", "payment");
    }

    @Test
    void paymentUsesMerchantOnlyThroughItsServices() {
        onlyThroughServices("payment", "merchant");
    }

    @Test
    void sharedCodeDependsOnNoModule() {
        noClasses().that().resideInAPackage("..acquirer.shared..")
                .should().dependOnClassesThat().resideInAnyPackage("..acquirer.payment..", "..acquirer.merchant..")
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    private static void onlyThroughServices(String from, String to) {
        String[] forbidden = new String[INTERNALS.length];
        for (int i = 0; i < INTERNALS.length; i++) {
            forbidden[i] = "..acquirer." + to + "." + INTERNALS[i] + "..";
        }
        noClasses().that().resideInAPackage("..acquirer." + from + "..")
                .should().dependOnClassesThat().resideInAnyPackage(forbidden)
                .because("a module reads another one through its service package only")
                .allowEmptyShould(true)
                .check(CLASSES);
    }
}

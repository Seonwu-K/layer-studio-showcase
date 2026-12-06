package com.layerstudio.backend.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.layerstudio.backend.global.api.ApiResponse;
import com.layerstudio.backend.point.service.PointLedgerService;
import com.layerstudio.backend.user.domain.User;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.GeneralCodingRules;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@AnalyzeClasses(packages = "com.layerstudio.backend", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

    private static final String SPRING_TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional";
    private static final String JAKARTA_TRANSACTIONAL = "jakarta.transaction.Transactional";

    private static final DescribedPredicate<JavaAccess<?>> USER_CHANGE_POINT = describe(
            "User.changePoint(..)",
            access -> access.getTargetOwner().isEquivalentTo(User.class) && access.getName().equals("changePoint")
    );

    // 아래 컨트롤러 규칙은 패키지로 대상을 고르므로, 컨트롤러가 다른 패키지에 있으면 검사를 벗어난다.
    @ArchTest
    static final ArchRule restControllersResideInControllerPackages = classes()
            .that().areAnnotatedWith(RestController.class)
            .should().resideInAPackage("..controller..");

    @ArchTest
    static final ArchRule controllersDoNotDependOnRepositories = noClasses()
            .that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().resideInAPackage("..repository..");

    @ArchTest
    static final ArchRule controllerClassesAreNotTransactional = noClasses()
            .that().resideInAPackage("..controller..")
            .should().beAnnotatedWith(SPRING_TRANSACTIONAL)
            .orShould().beAnnotatedWith(JAKARTA_TRANSACTIONAL);

    @ArchTest
    static final ArchRule controllerMethodsAreNotTransactional = noMethods()
            .that().areDeclaredInClassesThat().resideInAPackage("..controller..")
            .should().beAnnotatedWith(SPRING_TRANSACTIONAL)
            .orShould().beAnnotatedWith(JAKARTA_TRANSACTIONAL);

    @ArchTest
    static final ArchRule handlersReturnTheCommonEnvelope = methods()
            .that().areMetaAnnotatedWith(RequestMapping.class)
            .should().haveRawReturnType(ApiResponse.class)
            .orShould().haveRawReturnType(void.class);

    // ADR-011: 잔액과 원장 행은 PointLedgerService 안에서만 함께 바뀐다.
    @ArchTest
    static final ArchRule onlyPointLedgerServiceChangesPointBalance = noClasses()
            .that().doNotHaveFullyQualifiedName(PointLedgerService.class.getName())
            .should().accessTargetWhere(USER_CHANGE_POINT);

    @ArchTest
    static final ArchRule pointDoesNotDependOnSubmissionOrShop = noClasses()
            .that().resideInAPackage("com.layerstudio.backend.point..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("com.layerstudio.backend.submission..", "com.layerstudio.backend.shop..");

    @ArchTest
    static final ArchRule domainDoesNotDependOnOuterLayers = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..controller..", "..service..", "..repository..", "..dto..");

    @ArchTest
    static final ArchRule lowerLayersDoNotDependOnControllers = noClasses()
            .that().resideInAnyPackage("..service..", "..repository..")
            .should().dependOnClassesThat().resideInAPackage("..controller..");

    @ArchTest
    static final ArchRule repositoriesDoNotDependOnServices = noClasses()
            .that().resideInAPackage("..repository..")
            .should().dependOnClassesThat().resideInAPackage("..service..");

    @ArchTest
    static final ArchRule noFieldInjection = GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;
}

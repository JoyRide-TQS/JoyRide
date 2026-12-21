package ua.tqs.joyride.unit.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RestController;

/**
 * Every controller of the operator area checks the role on the endpoint, so a new endpoint cannot rely only on its
 * service's check (SCRUM-472, REV-12). The services keep their own checks.
 */
class OperatorControllersRoleTest {

    private static final String OPERATOR_CONTROLLERS = "ua.tqs.joyride.controller.operator";

    @Test
    void everyOperatorControllerRequiresTheOperatorRole() {
        List<Class<?>> controllers = operatorControllers();

        assertThat(controllers).isNotEmpty();
        assertThat(controllers)
            .allSatisfy(controller -> assertThat(controller.getAnnotation(PreAuthorize.class))
                .as("%s must have @PreAuthorize(\"hasRole('OPERATOR')\")", controller.getSimpleName())
                .isNotNull()
                .extracting(PreAuthorize::value)
                .isEqualTo("hasRole('OPERATOR')"));
    }

    private static List<Class<?>> operatorControllers() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        return scanner.findCandidateComponents(OPERATOR_CONTROLLERS).stream()
            .map(BeanDefinition::getBeanClassName)
            .<Class<?>>map(name -> ClassUtils.resolveClassName(name, OperatorControllersRoleTest.class.getClassLoader()))
            .toList();
    }
}

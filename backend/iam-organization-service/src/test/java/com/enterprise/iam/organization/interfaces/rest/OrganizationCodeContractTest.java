package com.enterprise.iam.organization.interfaces.rest;

import com.enterprise.iam.organization.interfaces.rest.dto.CreateOrganizationRequest;
import com.enterprise.iam.organization.interfaces.rest.dto.UpdateOrganizationRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract verification ensuring orgCode validation rules are consistent between create and update
 * (DEF-005) and that OrganizationPersistenceMapper.xml contains no cross-database iam_user SQL (DEF-004).
 */
class OrganizationCodeContractTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void createAndUpdateAcceptBothUppercaseUnderscoreAndLowercaseHyphenCodes() {
        assertThat(validator.validate(new CreateOrganizationRequest("DEPT_HR_01", "HR", null, null))).isEmpty();
        assertThat(validator.validate(new UpdateOrganizationRequest("DEPT_HR_01", "HR", null, null, 1L))).isEmpty();

        assertThat(validator.validate(new CreateOrganizationRequest("eng-core", "Engineering", null, null))).isEmpty();
        assertThat(validator.validate(new UpdateOrganizationRequest("eng-core", "Engineering", null, null, 1L))).isEmpty();

        // Still rejects invalid codes starting with digits or illegal characters
        assertThat(validator.validate(new CreateOrganizationRequest("123_BAD", "Bad", null, null))).isNotEmpty();
        assertThat(validator.validate(new UpdateOrganizationRequest("BAD CODE!", "Bad", null, null, 1L))).isNotEmpty();
    }

    @Test
    void organizationMapperXmlDoesNotQueryCrossDatabaseIamUserTable() throws Exception {
        String xml = new ClassPathResource("mapper/OrganizationPersistenceMapper.xml")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(xml).doesNotContain("FROM iam_user");
        assertThat(xml).doesNotContain("${");
    }
}

package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.common.web.json.IdAsStringSerializer;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.service.CreateUserUseCase;
import cc.ivera.iam.identity.application.service.DisableUserUseCase;
import cc.ivera.iam.identity.application.service.ManageUserAssignmentsUseCase;
import cc.ivera.iam.identity.domain.model.AssignmentStatus;
import cc.ivera.iam.identity.domain.model.AssignmentType;
import cc.ivera.iam.identity.domain.model.UserAssignmentException;
import cc.ivera.iam.identity.domain.model.UserDepartmentAssignment;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contract tests for {@link UserController} multi-department assignment endpoints:
 * verifies 64-bit ID string serialization, @NumericLong version handling, and SPEC §2.2 error codes.
 */
class UserControllerAssignmentsContractTest {

    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");

    private CreateUserUseCase createUserUseCase;
    private ManageUserAssignmentsUseCase manageUserAssignmentsUseCase;
    private MockMvc mockMvc;
    private TrustedRequestContext trusted;

    @BeforeEach
    void setUp() {
        createUserUseCase = Mockito.mock(CreateUserUseCase.class);
        manageUserAssignmentsUseCase = Mockito.mock(ManageUserAssignmentsUseCase.class);
        UserController controller = new UserController(
                createUserUseCase, null, Mockito.mock(DisableUserUseCase.class),
                null, null, null, null, null,
                Mockito.mock(UserRepository.class), manageUserAssignmentsUseCase);

        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        SimpleModule idModule = new SimpleModule("iam-id-as-string");
        IdAsStringSerializer serializer = new IdAsStringSerializer();
        idModule.addSerializer(Long.class, serializer);
        idModule.addSerializer(Long.TYPE, serializer);
        mapper.registerModule(idModule);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new IdentityExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
        trusted = new TrustedRequestContext(
                1001L, 2002L, 3003L, "tok-1", "req-1", Instant.now().plusSeconds(60));
    }

    @Test
    void listAssignmentsSerializes64BitIdsAsStringsAndVersionAsNumber() throws Exception {
        long assignmentId = 9007199254740999L;
        long userId = 9007199254740995L;
        long deptId = 9007199254740997L;
        long posId = 9007199254740998L;

        when(manageUserAssignmentsUseCase.listAssignments(1001L, userId, false)).thenReturn(List.of(
                new UserDepartmentAssignment(
                        assignmentId, 1001L, userId, deptId, posId, AssignmentType.PRIMARY, true,
                        null, 0, AssignmentStatus.ACTIVE, NOW, null, 4L, NOW, NOW)));

        mockMvc.perform(get("/admin/v1/users/{userId}/assignments", userId)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").isString())
                .andExpect(jsonPath("$.data[0].id").value(String.valueOf(assignmentId)))
                .andExpect(jsonPath("$.data[0].departmentId").value(String.valueOf(deptId)))
                .andExpect(jsonPath("$.data[0].positionId").value(String.valueOf(posId)))
                .andExpect(jsonPath("$.data[0].assignmentType").value("PRIMARY"))
                .andExpect(jsonPath("$.data[0].isPrimary").value(true))
                .andExpect(jsonPath("$.data[0].version").isNumber())
                .andExpect(jsonPath("$.data[0].version").value(4));
    }

    @Test
    void replaceAndRemoveAndSetPrimaryMapTypedErrorCodesCleanly() throws Exception {
        when(manageUserAssignmentsUseCase.replaceAssignments(eq(1001L), eq(501L), eq(2L), any(), eq(2002L)))
                .thenThrow(UserAssignmentException.badRequest(
                        UserAssignmentException.CODE_PRIMARY_REQUIRED, "must have one primary"));

        mockMvc.perform(put("/admin/v1/users/501/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted)
                        .content("""
                                {
                                  "version": 2,
                                  "assignments": [
                                    { "departmentId": 10, "assignmentType": "SECONDARY" }
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_PRIMARY_ASSIGNMENT_REQUIRED"));

        doThrow(UserAssignmentException.conflict(
                UserAssignmentException.CODE_PRIMARY_CONFLICT, "switch primary first"))
                .when(manageUserAssignmentsUseCase).removeAssignment(1001L, 501L, 7001L, 2002L);

        mockMvc.perform(delete("/admin/v1/users/501/assignments/7001")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IAM_PRIMARY_ASSIGNMENT_CONFLICT"));

        when(manageUserAssignmentsUseCase.addAssignment(eq(1001L), eq(501L), any(), eq(2002L)))
                .thenThrow(UserAssignmentException.unprocessable(
                        UserAssignmentException.CODE_TARGET_INVALID, "dept inactive"));

        mockMvc.perform(post("/admin/v1/users/501/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted)
                        .content("""
                                {
                                  "departmentId": 999,
                                  "assignmentType": "SECONDARY"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("IAM_ASSIGNMENT_TARGET_INVALID"));

        when(manageUserAssignmentsUseCase.setPrimaryAssignment(eq(1001L), eq(501L), eq(7002L), eq(true), eq(2002L)))
                .thenReturn(List.of(new UserDepartmentAssignment(
                        7002L, 1001L, 501L, 20L, null, AssignmentType.PRIMARY, true,
                        null, 0, AssignmentStatus.ACTIVE, NOW, null, 2L, NOW, NOW)));

        mockMvc.perform(post("/admin/v1/users/501/assignments/7002/set-primary")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted)
                        .content("""
                                { "revokePreviousPrimary": true }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("7002"))
                .andExpect(jsonPath("$.data[0].isPrimary").value(true));
    }
}

package cc.ivera.iam.sharing.interfaces.rest;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import cc.ivera.iam.security.permission.RequirePermission;
import cc.ivera.iam.sharing.application.port.out.ShareAclRepository;
import cc.ivera.iam.sharing.application.port.out.ShareRepository;
import cc.ivera.iam.sharing.application.service.CreateShareUseCase;
import cc.ivera.iam.sharing.application.service.GetShareUseCase;
import cc.ivera.iam.sharing.application.service.ReshareUseCase;
import cc.ivera.iam.sharing.application.service.RevokeShareUseCase;
import cc.ivera.iam.sharing.domain.model.Share;
import cc.ivera.iam.sharing.domain.model.ShareStatus;
import cc.ivera.iam.sharing.domain.model.ShareTargetType;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security regression tests for ShareController#get blocking horizontal IDOR (DEF-043 / DEF-049).
 */
class ShareControllerSecurityTest {

    private ShareRepository shareRepository;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        shareRepository = Mockito.mock(ShareRepository.class);
        ShareAclRepository aclRepository = Mockito.mock(ShareAclRepository.class);
        ShareController controller = new ShareController(
                Mockito.mock(CreateShareUseCase.class),
                Mockito.mock(RevokeShareUseCase.class),
                Mockito.mock(ReshareUseCase.class),
                new GetShareUseCase(shareRepository, aclRepository),
                Mockito.mock(cc.ivera.iam.sharing.application.service.ListSharesUseCase.class));
        mockMvc = MockMvcBuilders
                .standaloneSetup(controller)
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void getShareDeclaresReadPermission() throws Exception {
        Method method = ShareController.class.getMethod(
                "get", Long.class, Long.class, long.class, HttpServletRequest.class);
        RequirePermission perm = method.getAnnotation(RequirePermission.class);
        assertThat(perm).isNotNull();
        assertThat(perm.resource()).isEqualTo("share");
        assertThat(perm.operation()).isEqualTo("read");
    }

    @Test
    void getShareAllowsCreatorAndDirectTargetButBlocksUnrelatedUser() throws Exception {
        Instant now = Instant.parse("2026-12-10T00:00:00Z");
        Share share = new Share(
                501L, 1001L, 10L, "doc-1", ShareTargetType.USER, 2002L,
                2001L, null, 501L, 0, ShareStatus.ACTIVE,
                now, now.plusSeconds(3600), false, 1, null, null, null, 0L, now, now);
        when(shareRepository.findById(1001L, 501L)).thenReturn(Optional.of(share));

        TrustedRequestContext creator = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/api/v1/shares/501")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, creator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        TrustedRequestContext target = new TrustedRequestContext(
                1001L, 2002L, 3002L, "tok-2", "req-2", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/api/v1/shares/501")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, target))
                .andExpect(status().isOk());

        TrustedRequestContext bystander = new TrustedRequestContext(
                1001L, 2999L, 3999L, "tok-3", "req-3", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/api/v1/shares/501")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, bystander))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_SHARE_ACCESS_DENIED"));
    }
}

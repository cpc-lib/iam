package cc.ivera.iam.sharing.interfaces.rest;

import cc.ivera.iam.common.web.json.IamWebJacksonAutoConfiguration;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import cc.ivera.iam.sharing.application.service.CreateShareUseCase;
import cc.ivera.iam.sharing.application.service.GetShareUseCase;
import cc.ivera.iam.sharing.application.service.ListSharesUseCase;
import cc.ivera.iam.sharing.application.service.ReshareUseCase;
import cc.ivera.iam.sharing.application.service.RevokeShareUseCase;
import cc.ivera.iam.sharing.domain.model.Share;
import cc.ivera.iam.sharing.domain.model.ShareScopeType;
import cc.ivera.iam.sharing.domain.model.ShareStatus;
import cc.ivera.iam.sharing.domain.model.ShareTargetType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DEF-178 contract test: persistent share listing scoped to the calling subject.
 */
class ShareControllerListTest {

    private ListSharesUseCase listSharesUseCase;
    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        listSharesUseCase = Mockito.mock(ListSharesUseCase.class);
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        new IamWebJacksonAutoConfiguration().iamIdAsStringCustomizer().customize(builder);
        builder.configure(objectMapper);
        ShareController controller = new ShareController(
                Mockito.mock(CreateShareUseCase.class),
                Mockito.mock(RevokeShareUseCase.class),
                Mockito.mock(ReshareUseCase.class),
                Mockito.mock(GetShareUseCase.class),
                listSharesUseCase);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .defaultRequest(get("/")
                        .requestAttr(TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, true))
                .build();
    }

    @Test
    void listReturnsSubjectScopedSharesWithStringIds() throws Exception {
        Share share = Mockito.mock(Share.class);
        when(share.id()).thenReturn(900123L);
        when(share.resourceId()).thenReturn(5001L);
        when(share.resourceInstanceKey()).thenReturn("file:5001");
        when(share.targetType()).thenReturn(ShareTargetType.USER);
        when(share.targetId()).thenReturn(2002L);
        when(share.creatorUserId()).thenReturn(2001L);
        when(share.status()).thenReturn(ShareStatus.ACTIVE);
        when(share.version()).thenReturn(3L);
        when(share.scopeType()).thenReturn(ShareScopeType.INSTANCE);
        when(share.folderPath()).thenReturn(null);
        when(share.collectionResourceIds()).thenReturn(List.of());
        when(share.expireTime()).thenReturn(Instant.parse("2026-12-31T00:00:00Z"));
        when(listSharesUseCase.listForSubject(Mockito.anyLong(), Mockito.anyLong()))
                .thenReturn(List.of(share));

        mockMvc.perform(get("/api/v1/shares")
                        .header("X-Tenant-Id", "1001")
                        .header("X-User-Id", "2001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].shareId").value("900123"))
                .andExpect(jsonPath("$.data[0].resourceId").value("5001"))
                .andExpect(jsonPath("$.data[0].targetType").value("USER"))
                .andExpect(jsonPath("$.data[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.data[0].version").value(3))
                .andExpect(jsonPath("$.data[0].expireTime").value("2026-12-31T00:00:00Z"));
    }
}

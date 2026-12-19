package com.omcryfio.security.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.security.AdminKeyVerifier;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class AdminKeyFilterTest {

    private final AdminKeyFilter filter =
            new AdminKeyFilter(AdminKeys.verifier(), new ObjectMapper().findAndRegisterModules());
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void refusesAnAdminRequestWithoutAKey() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request("/api/v1/admin/maintenance"), response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("FORBIDDEN");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void grantsTheAdminAuthorityOnlyWhileTheRequestRuns() throws Exception {
        MockHttpServletRequest request = request("/api/v1/admin/maintenance");
        request.addHeader(AdminKeyVerifier.KEY_HEADER, AdminKeys.OWNER_KEY);
        AtomicReference<Authentication> during = new AtomicReference<>();
        FilterChain chain = (req, res) -> during.set(SecurityContextHolder.getContext().getAuthentication());

        filter.doFilter(request, response, chain);

        assertThat(during.get().getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly(AdminKeyFilter.ADMIN_AUTHORITY);
        assertThat(request.getAttribute(AdminKeyVerifier.CALLER_ATTRIBUTE)).isInstanceOf(AdminCaller.class);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void leavesOtherPathsAlone() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request("/api/v1/folders"), response, chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    private static MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setServletPath(path);
        return request;
    }
}

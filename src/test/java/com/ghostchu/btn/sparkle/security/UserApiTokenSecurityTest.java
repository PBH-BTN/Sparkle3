package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.UserApiTokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserApiTokenSecurityTest {
    private static final String USER_PATH = "/api/ui/token-test";
    private static final String ADMIN_PATH = "/api/admin/token-test";
    private static final String INTEGRATION_PATH = "/api/integrations/flarum/token-test";
    private static final String TOKEN = "sbt_test";
    private final AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
    private UserApiTokenService tokens;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        context.setServletContext(new MockServletContext());
        context.register(Config.class);
        context.refresh();
        tokens = context.getBean(UserApiTokenService.class);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void closeContext() {
        context.close();
    }

    @Test
    void usesBearerWithoutCookieOrCsrfAndDoesNotCreateASession() throws Exception {
        when(tokens.authenticate(TOKEN)).thenReturn(Optional.of(principal(42L, "user")));
        var result = mvc.perform(post(USER_PATH).header(HttpHeaders.AUTHORIZATION, "bEaReR " + TOKEN))
                .andExpect(status().isOk()).andExpect(content().string("42")).andReturn();
        assertNull(result.getRequest().getSession(false));

        mvc.perform(get(USER_PATH)).andExpect(status().isUnauthorized());
    }

    @Test
    void validBearerTakesPrecedenceWithoutChangingBrowserSessionAndInvalidBearerFailsClosed() throws Exception {
        var session = new MockHttpSession();
        var browserUser = principal(12L, "user");
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                        browserUser, null, browserUser.getAuthorities())));
        when(tokens.authenticate(TOKEN)).thenReturn(Optional.of(principal(42L, "user")));

        mvc.perform(post(USER_PATH).session(session)).andExpect(status().isForbidden());
        mvc.perform(post(USER_PATH).session(session).with(csrf()))
                .andExpect(status().isOk()).andExpect(content().string("12"));
        mvc.perform(post(USER_PATH).session(session).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk()).andExpect(content().string("42"));
        mvc.perform(post(USER_PATH).session(session).with(csrf()).header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                .andExpect(status().isUnauthorized()).andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer error=\"invalid_token\""));
        mvc.perform(get(USER_PATH).session(session).header(HttpHeaders.AUTHORIZATION, "Basic abc", "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(USER_PATH).session(session))
                .andExpect(status().isOk()).andExpect(content().string("12"));
    }

    @Test
    void stillEnforcesLiveAdminPermissionsAndIndependentCredentials() throws Exception {
        var admin = principal(42L, "admin");
        when(tokens.authenticate(TOKEN)).thenReturn(Optional.of(admin));
        IUserService users = context.getBean(IUserService.class);
        when(users.getById(42L)).thenReturn(admin.getUser()).thenReturn(principal(42L, "user").getUser());

        mvc.perform(post(ADMIN_PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk()).andExpect(content().string("42"));
        mvc.perform(post(ADMIN_PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isForbidden());
        mvc.perform(get(INTEGRATION_PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk()).andExpect(content().string("anonymous"));
        mvc.perform(post("/api/ui/registration").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/ui/logout").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized());
    }

    private static SparkleUserDetails principal(long id, String role) {
        return new SparkleUserDetails(new User().setId(id).setNickname("user-" + id).setRole(role), null);
    }

    @Configuration
    @Import({MailUnsubscribeSecurityTest.Config.class, ProbeController.class})
    static class Config implements WebMvcConfigurer {
        @Bean IUserService users() { return mock(IUserService.class); }

        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(new AdminAccessInterceptor(users())).addPathPatterns("/api/admin/**");
        }
    }

    @RestController
    static class ProbeController {
        @GetMapping({USER_PATH, INTEGRATION_PATH})
        String read(@AuthenticationPrincipal SparkleUserDetails user) {
            return user == null ? "anonymous" : user.getUsername();
        }

        @PostMapping({USER_PATH, ADMIN_PATH})
        String write(@AuthenticationPrincipal SparkleUserDetails user) {
            return user.getUsername();
        }
    }
}

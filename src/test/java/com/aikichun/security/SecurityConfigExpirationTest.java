package com.aikichun.security;

import com.aikichun.Security.CustomUserDetailsService;
import com.aikichun.Security.JwtAuthenticationFilter;
import com.aikichun.auth.JwtService;
import com.aikichun.config.SecurityConfig;
import com.aikichun.user.entites.AccountStatus;
import com.aikichun.user.entites.Role;
import com.aikichun.user.entites.User;
import com.aikichun.user.repo.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = SecurityConfigExpirationTest.TestConfig.class)
@TestPropertySource(properties = {
        "aikichun.jwt.secret=404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
        "aikichun.jwt.expiration-hours=12"
})
class SecurityConfigExpirationTest {

    private static final String JWT_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    private MockMvc mockMvc;
    private UUID memberId;
    private User memberUser;

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import(SecurityConfig.class)
    static class TestConfig {
        @Bean
        static PropertySourcesPlaceholderConfigurer propertySourcesPlaceholderConfigurer() {
            return new PropertySourcesPlaceholderConfigurer();
        }

        @Bean
        JwtService jwtService() {
            return new JwtService();
        }

        @Bean
        UserRepository userRepository() {
            return mock(UserRepository.class);
        }

        @Bean
        CustomUserDetailsService customUserDetailsService(UserRepository userRepository) {
            return new CustomUserDetailsService(userRepository);
        }

        @Bean
        JwtAuthenticationFilter jwtAuthenticationFilter(JwtService jwtService, CustomUserDetailsService uds) {
            return new JwtAuthenticationFilter(jwtService, uds);
        }

        @Bean
        DummyController dummyController() {
            return new DummyController();
        }
    }

    @RestController
    static class DummyController {
        @GetMapping("/api/v1/user/me")
        String userMe() {
            return "ok";
        }

        @GetMapping("/api/v1/coach/roadmap")
        String coachRoadmap() {
            return "ok";
        }

        @PostMapping("/api/v1/auth/logout")
        String logout() {
            return "ok";
        }
    }

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        memberId = UUID.randomUUID();
        memberUser = User.builder()
                .id(memberId)
                .email("member@aikichun.com")
                .passwordHash("hashed")
                .role(Role.MEMBER)
                .accountStatus(AccountStatus.ACTIVE)
                .build();
        when(userRepository.findById(memberId)).thenReturn(Optional.of(memberUser));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Expired JWT on protected endpoint returns 401 Unauthorized instead of 403")
    void expiredTokenReturns401OnProtectedEndpoint() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(JWT_SECRET.getBytes());
        String expiredToken = Jwts.builder()
                .subject(memberId.toString())
                .claim("email", memberUser.getEmail())
                .claim("role", "MEMBER")
                .issuedAt(new Date(System.currentTimeMillis() - 120_000))
                .expiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(key)
                .compact();

        mockMvc.perform(get("/api/v1/user/me")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @DisplayName("Valid MEMBER JWT on ADMIN endpoint returns 403 Forbidden")
    void validMemberTokenOnAdminEndpointReturns403() throws Exception {
        String validToken = jwtService.generateToken(memberId, memberUser.getEmail(), "MEMBER");

        mockMvc.perform(get("/api/v1/coach/roadmap")
                        .header("Authorization", "Bearer " + validToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("Valid JWT on protected endpoint returns 200 OK")
    void validTokenReturns200() throws Exception {
        String validToken = jwtService.generateToken(memberId, memberUser.getEmail(), "MEMBER");

        mockMvc.perform(get("/api/v1/user/me")
                        .header("Authorization", "Bearer " + validToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Public auth logout endpoint remains accessible even with expired token")
    void publicLogoutRemainsAccessible() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(JWT_SECRET.getBytes());
        String expiredToken = Jwts.builder()
                .subject(memberId.toString())
                .issuedAt(new Date(System.currentTimeMillis() - 120_000))
                .expiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(key)
                .compact();

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isOk());
    }
}

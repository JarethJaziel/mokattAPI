package com.mokatta.mokatta_api.auth;

import com.mokatta.mokatta_api.auth.dtos.AuthResponse;
import com.mokatta.mokatta_api.auth.dtos.LoginRequest;
import com.mokatta.mokatta_api.config.jwt.JwtService;
import com.mokatta.mokatta_api.users.User;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAndAuthServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService mockedJwtService;

    @InjectMocks
    private AuthService authService;

    private JwtService realJwtService;
    private User qaUser;

    @BeforeEach
    void setUp() {
        realJwtService = new JwtService();
        ReflectionTestUtils.setField(realJwtService, "secret",
                "mokatta-unit-test-secret-key-at-least-32-bytes-long-2026");
        ReflectionTestUtils.setField(realJwtService, "expirationMs", 3_600_000L);

        qaUser = User.builder()
                .id(UUID.randomUUID())
                .name("QA User")
                .email("qa@mokatta.com")
                .password("encoded")
                .active(true)
                .build();
    }

    @Test
    void jwtServiceGeneratesValidTokenAndDetectsTampering() {
        String token = realJwtService.generateToken(qaUser);

        assertThat(realJwtService.extractUsername(token)).isEqualTo("qa@mokatta.com");
        assertThat(realJwtService.isTokenValid(token, qaUser)).isTrue();

        User otherUser = User.builder().email("other@mokatta.com").active(true).build();
        assertThat(realJwtService.isTokenValid(token, otherUser)).isFalse();

        String tampered = token.substring(0, token.length() - 4) + "XXXX";
        assertThrows(JwtException.class, () -> realJwtService.extractUsername(tampered));
    }

    @Test
    void authServiceLoginReturnsBearerTokenForValidCredentials() {
        LoginRequest req = new LoginRequest();
        req.setEmail("qa@mokatta.com");
        req.setPassword("ValidPass123");

        UsernamePasswordAuthenticationToken authenticated =
                new UsernamePasswordAuthenticationToken(qaUser, null, qaUser.getAuthorities());

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authenticated);
        when(mockedJwtService.generateToken(qaUser)).thenReturn("signed.jwt.token");

        AuthResponse response = authService.login(req);

        assertThat(response.getAccessToken()).isEqualTo("signed.jwt.token");
        assertThat(response.getTokenType()).isEqualTo("Bearer");
        assertThat(response.getUser().getEmail()).isEqualTo("qa@mokatta.com");
    }

    @Test
    void authServiceLoginTranslatesBadCredentialsToIllegalArgument() {
        LoginRequest req = new LoginRequest();
        req.setEmail("qa@mokatta.com");
        req.setPassword("WrongPass");

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> authService.login(req));
        assertThat(ex.getMessage()).isEqualTo("Invalid email or password");
    }
}

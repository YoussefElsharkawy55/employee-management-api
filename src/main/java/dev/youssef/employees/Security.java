package dev.youssef.employees;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Configuration
class Security {
    @Bean
    SecretKey signingKey(@Value("${JWT_SECRET}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) throw new IllegalArgumentException("JWT_SECRET requires at least 32 bytes");
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    JwtDecoder decoder(SecretKey key) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("directory"));
        return decoder;
    }

    @Bean
    SecurityFilterChain filter(HttpSecurity http) throws Exception {
        return http.csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                .requestMatchers(HttpMethod.POST, "/token").permitAll()
                .requestMatchers(HttpMethod.GET, "/employees/**").hasAuthority("SCOPE_read")
                .requestMatchers("/employees/**").hasAuthority("SCOPE_write")
                .anyRequest().denyAll())
            .oauth2ResourceServer(o -> o.jwt(jwt -> {})).build();
    }
}

@RestController
class Tokens {
    private final JwtEncoder encoder;
    private final String editor;
    private final String viewer;

    Tokens(SecretKey key, @Value("${EDITOR_KEY}") String editor, @Value("${VIEWER_KEY}") String viewer) {
        if (editor.length() < 16 || viewer.length() < 16 || editor.equals(viewer))
            throw new IllegalArgumentException("Use distinct client keys of at least 16 characters");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.editor = editor;
        this.viewer = viewer;
    }

    record Token(String accessToken, int expiresIn) {}

    @PostMapping("/token")
    Token issue(@RequestHeader(value = "X-Client-Key", defaultValue = "") String key) {
        boolean write = matches(editor, key);
        if (!write && !matches(viewer, key)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("directory").subject(write ? "editor" : "viewer")
            .issuedAt(now).expiresAt(now.plusSeconds(900)).claim("scope", write ? "read write" : "read").build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return new Token(encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(), 900);
    }

    private boolean matches(String expected, String supplied) {
        return java.security.MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
            supplied.getBytes(StandardCharsets.UTF_8));
    }
}

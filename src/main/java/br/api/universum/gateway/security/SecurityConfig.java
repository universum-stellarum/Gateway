package br.api.universum.gateway.security;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.util.matcher.OrServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import static org.springframework.security.config.Customizer.withDefaults;

/**
 * Segurança do gateway, o único ponto de entrada da API. Valida o access token de cada requisição
 * antes de repassá-la aos serviços e cuida do CORS.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    private static final String[] PUBLIC_POSTS = {
            "/identity/api/v1/auth/login",
            "/identity/api/v1/auth/refresh",
            "/identity/api/v1/auth/logout"
    };

    private static final String[] PUBLIC_GETS = {
            "/.well-known/jwks.json",
            "/identity/amiworking",
            "/actuator/health/**"
    };

    private static final String[] BLOCKED_PATHS = {
            "/actuator/**",
            "/identity/actuator/**"
    };

    /**
     * Rotas públicas (login, refresh, logout, JWKS): passam sem validar token nenhum.
     */
    @Bean
    @Order(1)
    public SecurityWebFilterChain publicSecurityWebFilterChain(ServerHttpSecurity http) {
        return statelessApi(http)
                .securityMatcher(new OrServerWebExchangeMatcher(
                        ServerWebExchangeMatchers.pathMatchers(
                                HttpMethod.POST,
                                PUBLIC_POSTS
                        ),
                        ServerWebExchangeMatchers.pathMatchers(
                                HttpMethod.GET,
                                PUBLIC_GETS
                        )
                ))
                .authorizeExchange(exchange -> exchange.anyExchange().permitAll())
                .build();
    }


    /**
     * Todo o resto exige um access token válido; o actuator, fora o health, fica fechado.
     * O token é validado pelo decodificador do Spring Boot, montado a partir de
     * spring.security.oauth2.resourceserver.jwt.*: assinatura pela chave do JWKS do identity,
     * validade, emissor (issuer-uri) e público (audiences).
     */
    @Bean
    @Order(2)
    public SecurityWebFilterChain privateSecurityWebFilterChain(ServerHttpSecurity http) {
        return statelessApi(http)
                .authorizeExchange(exchange -> exchange
                        .pathMatchers(BLOCKED_PATHS).denyAll()
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(withDefaults()))
                .build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${gateway.cors.allowed-origins}") String[] allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(allowedOrigins));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    private ServerHttpSecurity statelessApi(ServerHttpSecurity http) {
        return http
                // Credentials are sent explicitly in headers/body, never authenticated by cookie.
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .cors(withDefaults())
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .requestCache(ServerHttpSecurity.RequestCacheSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance());
    }
}

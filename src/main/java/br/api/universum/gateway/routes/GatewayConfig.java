package br.api.universum.gateway.routes;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GatewayConfig {

    @Bean
    public RouteLocator routes(
            RouteLocatorBuilder builder,
            @Value("${gateway.routes.identity}") String identityUrl,
            @Value("${gateway.routes.storage}") String storageUrl,
            @Value("${gateway.routes.notification}") String notificationUrl,
            @Value("${gateway.routes.finance}") String financeUrl) {
        return builder.routes()
                .route("jwks", route -> route
                        .path("/.well-known/jwks.json")
                        .uri(identityUrl)
                )
                .route("identity", route -> route
                        .path("/identity/**")
                        .filters(filters -> filters.stripPrefix(1))
                        .uri(identityUrl)
                )
                .route("checking-account", route -> route
                        .path("/checking-account/**")
                        .filters(filters -> filters.stripPrefix(1))
                        .uri(storageUrl)
                )
                .build();
    }
}

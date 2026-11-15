package com.px100.api;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            Environment environment,
            @Value("${api.base-path}") String apiBasePath
    ) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        var inventory = paths.matcher(
                HttpMethod.GET, apiBasePath + "/inventory");
        var buy = paths.matcher(
                HttpMethod.POST, apiBasePath + "/buy");

        return http
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.ignoringRequestMatchers(buy))
                .authorizeHttpRequests(auth -> {
                    auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                            .requestMatchers(inventory, buy).permitAll()
                            .requestMatchers(HttpMethod.GET,
                                    "/actuator/health",
                                    "/actuator/health/liveness",
                                    "/actuator/health/readiness").permitAll();

                    if (environment.matchesProfiles("local")) {
                        auth.requestMatchers(HttpMethod.GET,
                                "/swagger-ui.html", "/swagger-ui/**",
                                "/v3/api-docs", "/v3/api-docs/**",
                                "/v3/api-docs.yaml").permitAll();
                    }

                    auth.anyRequest().denyAll();
                })
                .build();
    }
}
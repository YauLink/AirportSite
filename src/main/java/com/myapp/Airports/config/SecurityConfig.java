package com.myapp.Airports.config;

import com.myapp.Airports.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.Customizer;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.access.RequestMatcherDelegatingAccessDeniedHandler;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.http.HttpStatus;

import java.util.LinkedHashMap;


@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter) {

        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        RequestMatcher hiddenAdminEndpoints = new OrRequestMatcher(
                PathPatternRequestMatcher.withDefaults().matcher("/admin"),
                PathPatternRequestMatcher.withDefaults().matcher("/admin/**"),
                PathPatternRequestMatcher.withDefaults().matcher("/api/admin"),
                PathPatternRequestMatcher.withDefaults().matcher("/api/admin/**"));

        AccessDeniedHandler defaultAccessDeniedHandler = new AccessDeniedHandlerImpl();
        LinkedHashMap<RequestMatcher, AccessDeniedHandler> accessDeniedHandlers = new LinkedHashMap<>();
        accessDeniedHandlers.put(hiddenAdminEndpoints,
                (request, response, exception) -> response.sendError(HttpStatus.NOT_FOUND.value()));
        AccessDeniedHandler accessDeniedHandler = new RequestMatcherDelegatingAccessDeniedHandler(
                accessDeniedHandlers, defaultAccessDeniedHandler);

        http
                .csrf(csrf -> csrf
                        .ignoringRequestMatchers("/api/auth/login", "/api/user/login"))

                .headers(headers -> {
                    headers.contentTypeOptions(Customizer.withDefaults());
                    headers.frameOptions(frame -> frame.deny());
                    headers.addHeaderWriter(new StaticHeadersWriter(
                            "Strict-Transport-Security",
                            "max-age=31536000; includeSubDomains"));
                })

                .formLogin(form -> form
                        .failureUrl("/login?error=true")
                        .defaultSuccessUrl("/admin/dashboard", true)
                        .usernameParameter("login")
                        .passwordParameter("password"))

                .logout(logout -> logout.logoutUrl("/logout").logoutSuccessUrl("/login?logout=true"))

                .sessionManagement(session -> session
                        .sessionFixation(sessionFixation -> sessionFixation.migrateSession()))

                .exceptionHandling(ex -> ex
                        // Do not disclose that an admin endpoint exists to either
                        // anonymous users or authenticated non-admin users.
                        // Keep the standard 403 response for all other denied
                        // requests, including CSRF failures.
                        .accessDeniedHandler(accessDeniedHandler)
                        .defaultAuthenticationEntryPointFor(
                                new HttpStatusEntryPoint(HttpStatus.NOT_FOUND),
                                hiddenAdminEndpoints))

                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/error", "/css/**",
                                "/login/**", "/user/login", "/api/user/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/airports", "/flights",
                                "/filters", "/api/flights/**", "/api/filters").permitAll()
                        .requestMatchers(HttpMethod.POST, "/filters").permitAll()
                        // Flight inventory is public to read, but must be admin-only to mutate.
                        // Without this rule, POST/PUT/DELETE /api/flights/** fall through to
                        // anyRequest().authenticated(), allowing ordinary users to modify flights.
                        .requestMatchers("/api/flights/**").hasAuthority("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/bookings/**")
                        .hasAnyAuthority("USER", "ADMIN")
                        .requestMatchers("/api/user/**", "/user/**")
                        .hasAuthority("USER")
                        .requestMatchers("/api/admin/**", "/admin/**")
                        .hasAuthority("ADMIN")
                        .requestMatchers("/api/bookings/**", "/bookings/**", "/api/tickets/**", "/tickets/**",
                                "/flights/new/**", "/flights/edit/**", "/flights/delete/**")
                        .hasAuthority("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/airports").hasAuthority("ADMIN")
                        .anyRequest().authenticated())

                .addFilterBefore(
                        jwtAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}

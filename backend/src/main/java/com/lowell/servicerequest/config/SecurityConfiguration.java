package com.lowell.servicerequest.config;

import com.lowell.servicerequest.service.DatabaseGuard;
import com.lowell.servicerequest.service.D12WriterDatabaseGuard;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_ADMINISTRATOR;
import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_REQUESTER;
import static org.springframework.security.config.Customizer.withDefaults;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfiguration {

    private static final PathPatternRequestMatcher.Builder PATHS = PathPatternRequestMatcher.withDefaults();
    private static final RequestMatcher API = PATHS.matcher("/api/**");

    @Bean
    @Profile(DatabaseGuard.LOCAL_PROFILE)
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    @Profile(DatabaseGuard.LOCAL_PROFILE)
    SecurityFilterChain demoSecurity(HttpSecurity http, Environment environment) throws Exception {
        boolean writer = environment.matchesProfiles(D12WriterDatabaseGuard.PROFILE);
        boolean packaged = new ClassPathResource("ui/frontend/index.html").exists();
        return http
                .csrf(withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .requestCache(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED), API))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(PATHS.matcher(HttpMethod.POST, "/api/tickets")).hasAuthority(ROLE_REQUESTER)
                        .requestMatchers(PATHS.matcher(HttpMethod.PATCH, "/api/tickets/{id}/status"))
                        .hasAuthority(ROLE_ADMINISTRATOR)
                        .requestMatchers(PATHS.matcher(HttpMethod.GET, "/api/session"),
                                PATHS.matcher(HttpMethod.GET, "/api/tickets"),
                                PATHS.matcher(HttpMethod.GET, "/api/tickets/{id}"),
                                PATHS.matcher(HttpMethod.GET, "/api/tickets/{id}/history"))
                        .hasAnyAuthority(ROLE_REQUESTER, ROLE_ADMINISTRATOR)
                        .requestMatchers(request -> writer && PATHS.matcher(HttpMethod.GET, "/api/categories").matches(request))
                        .hasAnyAuthority(ROLE_REQUESTER, ROLE_ADMINISTRATOR)
                        .requestMatchers(API).denyAll()
                        .requestMatchers(HttpMethod.GET, "/assets/**", "/signin.css").permitAll()
                        .requestMatchers(HttpMethod.GET, "/tickets/**", "/logout").authenticated()
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/").authenticated()
                        .anyRequest().denyAll())
                .formLogin(form -> {
                    if (packaged) {
                        form.loginPage("/login").loginProcessingUrl("/login").defaultSuccessUrl("/");
                    }
                    form.permitAll();
                })
                .logout(logout -> logout.invalidateHttpSession(true).permitAll())
                .build();
    }

    @Bean
    @Profile("!(" + DatabaseGuard.LOCAL_PROFILE + ")")
    SecurityFilterChain nonDemoSecurity(HttpSecurity http) throws Exception {
        return http
                .csrf(withDefaults())
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(API).denyAll()
                        .anyRequest().permitAll())
                .build();
    }
}

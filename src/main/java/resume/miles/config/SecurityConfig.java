package resume.miles.config;


import java.util.Arrays;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import lombok.RequiredArgsConstructor;
import resume.miles.systemsetting.service.SystemSettingService;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthFilter;
    private final SystemSettingService systemSettingService;
    // Remove UserDetailsService dependency - not needed!

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/user/register/set-user-tester").hasRole("ADMIN")
                        .requestMatchers(
                            "/api/auth/register",
                            "/api/auth/login",
                            "/api/goodmood/superadmin/**",
                            "/api/auth/test",
                            "/api/health-check",
                            "/error",
                            "/api/admin/login",
                            "/api/user/register",
                            "/api/user/register/**",
                            "/api/support-categories/**",
                            "/api/doctors/**",
                            "/api/awareness/**",
                            "/api/awareness-qa/**",
                            "/api/blogs/**",
                            "/api/blog/**",
                            "/api/equalizer/**",
                            "/public/**",                   
                            "/static/**",   
                            "/uploads/**",                
                            "/public/uploads/**" ,
                            "/api/resume/parse",
                            "/actuator/**",
                            "/api/videocall/**",
                            "/api/user/posts/**"

                        ).permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json");
                            response.getWriter().write("{\"status\":false,\"statusCode\":401,\"code\":\"SESSION_EXPIRED\",\"message\":\"Session expired. Please login again.\"}");
                        })
                )
                // Remove authenticationProvider - not needed for JWT-only validation
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(new MaintenanceFilter(systemSettingService), JwtAuthenticationFilter.class);

        return http.build();
    }

    // Remove authenticationProvider() bean
    // Remove authenticationManager() bean

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(List.of("*"));
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH","DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);
        
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
    @Bean("loginTaskExecutor")
    public ThreadPoolTaskExecutor loginTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(10);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("otp-email-");
        executor.initialize();
        return executor;
    }

}

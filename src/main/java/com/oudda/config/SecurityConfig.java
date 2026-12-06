package com.oudda.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import com.oudda.api.ApiRateLimitFilter;

/**
 * أمان التطبيق — NFR-008…NFR-019:
 * - كلمات مرور BCrypt (NFR-009).
 * - تحقق الصلاحيات على مستوى الخادم (NFR-011) — لا بإخفاء الأزرار فقط.
 * - حماية CSRF مفعّلة افتراضياً؛ صفحات الخطأ بلا معلومات حساسة (NFR-017).
 * - الدخول: /login فقط بلا مصادقة؛ كل شيء آخر يتطلب مصادقة،
 *   والمسارات الإدارية (/admin/**) محكومة بصلاحياتها على مستوى المتحكم
 *   (@PreAuthorize في AdminUserController/AdminRoleController) لا بقاعدة
 *   واحدة هنا — لأن إدارة المستخدمين تتطلب رموز ACCOUNT_ وإدارة الأدوار
 *   تتطلب رموز ROLE_ و PERMISSION_ (رموز مختلفة لكل عملية).
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** مرشح حد الطلبات — حبة تُضاف إلى سلسلة الـAPI فقط (انظر ApiRateLimitFilter). */
    @Bean
    ApiRateLimitFilter apiRateLimitFilter() {
        return new ApiRateLimitFilter();
    }

    /**
     * سلسلة الـAPI (الدفعة 7 — DR-077…083): {@code /api/**} بلا جلسات،
     * مصادقة Basic بحساب المستخدم نفسه، CSRF معطّل (لا كوكيز جلسة هنا
     * أصلاً)، حد طلبات 100/دقيقة (ApiRateLimitFilter → 429)، والتوثيق
     * العام ({@code /api/v1/docs} و{@code openapi.json}) بلا مصادقة لأنه
     * بلا بيانات. التفويض الدقيق لكل عملية في @PreAuthorize على
     * المتحكمات — نفس رموز الصلاحيات الـ81.
     */
    @Bean
    @Order(1)
    SecurityFilterChain apiSecurityFilterChain(HttpSecurity http,
                                              ApiRateLimitFilter rateLimitFilter) throws Exception {
        http
                .securityMatcher("/api/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/docs", "/api/v1/openapi.json").permitAll()
                        .anyRequest().authenticated()
                )
                .httpBasic(basic -> {
                })
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .csrf(csrf -> csrf.disable())
                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/css/**", "/js/**", "/images/**", "/login", "/error").permitAll()
                        .requestMatchers("/admin/**").authenticated()
                        .anyRequest().authenticated()
                )
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .defaultSuccessUrl("/dashboard", true)
                        .failureUrl("/login?error")
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                )
                .sessionManagement(session -> session
                        .maximumSessions(3)
                        .maxSessionsPreventsLogin(false)
                );
        return http.build();
    }
}

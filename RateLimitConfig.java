package com.yunus.config.cache;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Rate limit interceptor'ı ve MVC konfigürasyonunu bir arada tutar.
 *
 * İki iç sınıf içerir:
 * 1. RateLimitInterceptor → her isteği yakalayıp limit kontrolü yapar
 * 2. WebConfig            → interceptor'ı hangi endpoint'lere uygulayacağını belirler
 *
 * Identifier seçimi (userId vs IP):
 * - Authenticated endpoint'lerde userId tercih edilir (daha güvenilir)
 * - Public endpoint'lerde IP adresi kullanılır
 *
 * Yeni projeye taşırken değiştirilecekler:
 * - extractIdentifier()  → JWT'den userId çekme mantığını projeye göre güncelle
 * - addPathPatterns()    → rate limit uygulanacak path'leri güncelle
 * - excludePathPatterns() → muaf tutulacak path'leri güncelle
 */
public class RateLimitConfig {

    /**
     * Her HTTP isteğinde çalışır.
     * Rate limit aşılmışsa 429 Too Many Requests döner ve isteği keser.
     * Kalan istek hakkı response header'larına eklenir.
     */
    @Slf4j
    @Component
    @RequiredArgsConstructor
    public static class RateLimitInterceptor implements HandlerInterceptor {

        private final RateLimiterService rateLimiterService;

        @Override
        public boolean preHandle(
                @NonNull HttpServletRequest request,
                @NonNull HttpServletResponse response,
                @NonNull Object handler) throws Exception {

            String identifier = extractIdentifier(request);

            if (!rateLimiterService.isAllowed(identifier)) {
                log.warn("Rate limit exceeded for identifier: {}", identifier);

                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setContentType("application/json");
                response.getWriter().write(
                        "{\"error\":\"Too many requests\",\"message\":\"Rate limit exceeded. Please try again later.\"}"
                );
                return false;
            }

            // Rate limit bilgilerini response header'larına ekle
            // Frontend veya API client'lar bu bilgiyi kullanabilir
            long remaining = rateLimiterService.getRemainingRequests(identifier);
            response.addHeader("X-RateLimit-Limit",
                    String.valueOf(CacheConstants.RATE_LIMIT_MAX_REQUESTS));
            response.addHeader("X-RateLimit-Remaining",
                    String.valueOf(remaining));
            response.addHeader("X-RateLimit-Window",
                    CacheConstants.RATE_LIMIT_WINDOW.toSeconds() + "s");

            return true;
        }

        /**
         * İstek sahibini tanımlamak için kullanılan identifier'ı çıkarır.
         *
         * Önce X-User-Id header'ına bakar (JWT filter tarafından set edilmiş olmalı).
         * Yoksa IP adresine düşer.
         *
         * Projeye göre bu metot güncellenmeli:
         * - JWT kullanıyorsan SecurityContext'ten userId çek
         * - API key kullanıyorsan header'dan API key oku
         */
        private String extractIdentifier(HttpServletRequest request) {
            String userId = request.getHeader("X-User-Id");
            if (userId != null && !userId.isBlank()) {
                return userId;
            }
            // Proxy arkasındaysa gerçek IP X-Forwarded-For header'ında gelir
            String forwardedFor = request.getHeader("X-Forwarded-For");
            if (forwardedFor != null && !forwardedFor.isBlank()) {
                return forwardedFor.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        }
    }

    /**
     * Interceptor'ı Spring MVC'ye kaydeder ve hangi path'lere uygulanacağını belirler.
     */
    @Configuration
    @RequiredArgsConstructor
    public static class WebConfig implements WebMvcConfigurer {

        private final RateLimitInterceptor rateLimitInterceptor;

        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(rateLimitInterceptor)
                    // Rate limit uygulanacak path'ler
                    .addPathPatterns("/api/**")
                    // Muaf tutulacak path'ler — login ve register limit dışında tutulur
                    // Projeye göre burası güncellenir
                    .excludePathPatterns(
                            "/api/auth/login",
                            "/api/auth/register",
                            "/api/auth/refresh",
                            "/actuator/**"
                    );
        }
    }
}

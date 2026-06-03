package com.yunus.config.cache;

import java.time.Duration;

/**
 * Uygulama genelinde kullanılan cache isimlerini ve TTL sürelerini merkezi olarak tutar.
 *
 * Kullanım amacı:
 * - Cache isimlerini string literal olarak dağınık yazmak yerine buradan referans alırız.
 * - TTL sürelerini tek yerden yönetiriz.
 * - @Cacheable, @CacheEvict, @CachePut ve RedisCacheManager bu sabitleri kullanır.
 *
 * Yeni projeye taşırken:
 * - CACHE_PREFIX → proje adını güncelle
 * - Cache isimlerini ve TTL'leri projeye göre düzenle
 */
public final class CacheConstants {

    private CacheConstants() {}

    // -------------------------------------------------------------------------
    // Prefix — aynı Redis instance'ı birden fazla uygulama paylaşıyorsa
    // key çakışmasını önler. RedisCacheManager'da kullanılır.
    // -------------------------------------------------------------------------
    public static final String CACHE_PREFIX = "appointment-api:";

    // -------------------------------------------------------------------------
    // Cache isimleri — @Cacheable(cacheNames = CacheConstants.BUSINESSES) şeklinde kullanılır.
    // String literal yazmak yerine buradan referans alınır; typo riskini ortadan kaldırır.
    // -------------------------------------------------------------------------
    public static final String BUSINESSES   = "businesses";
    public static final String CATEGORIES   = "categories";
    public static final String APPOINTMENTS = "appointments";
    public static final String USER_PROFILES = "userProfiles";

    // Projeye göre buraya yeni cache isimleri eklenebilir.
    // public static final String SERVICES = "services";

    // -------------------------------------------------------------------------
    // TTL süreleri — RedisCacheManager'daki perCacheConfigs map'inde kullanılır.
    //
    // Süre seçim rehberi:
    // - Sık değişen veri      → kısa TTL (dakikalar)
    // - Seyrek değişen veri   → uzun TTL (saatler)
    // - Güvenlik hassas veri  → kısa TTL (dakikalar)
    // -------------------------------------------------------------------------
    public static final Duration TTL_BUSINESSES    = Duration.ofMinutes(30);
    public static final Duration TTL_CATEGORIES    = Duration.ofHours(6);
    public static final Duration TTL_APPOINTMENTS  = Duration.ofMinutes(15);
    public static final Duration TTL_USER_PROFILES = Duration.ofMinutes(15);
    public static final Duration TTL_DEFAULT       = Duration.ofMinutes(30);

    // -------------------------------------------------------------------------
    // Rate limiting sabitleri — RateLimiterService tarafından kullanılır.
    // -------------------------------------------------------------------------
    public static final String  RATE_LIMIT_KEY_PREFIX = "rate:limit:";
    public static final int     RATE_LIMIT_MAX_REQUESTS = 100;
    public static final Duration RATE_LIMIT_WINDOW      = Duration.ofMinutes(1);

    // -------------------------------------------------------------------------
    // Jitter oranı — CacheService tarafından kullanılır.
    // TTL'e eklenecek rastgele sapmanın oranını belirler.
    // Örneğin 0.1 → TTL'in ±%10'u kadar rastgele sapma eklenir.
    // -------------------------------------------------------------------------
    public static final double JITTER_FACTOR = 0.1;
}

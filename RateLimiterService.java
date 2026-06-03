package com.yunus.config.cache;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Redis sayaç tabanlı rate limiter.
 *
 * Sliding window yerine fixed window yaklaşımı kullanır.
 * Yani her zaman penceresi sonunda sayaç sıfırlanır.
 *
 * Bu, çoğu proje için yeterlidir ve anlaşılması kolaydır.
 * Çok hassas rate limiting gerekiyorsa Redis Sorted Set ile
 * sliding window implementasyonuna geçilebilir.
 *
 * Limit ve pencere ayarları CacheConstants üzerinden yönetilir:
 *   RATE_LIMIT_MAX_REQUESTS → penceredeki maksimum istek sayısı
 *   RATE_LIMIT_WINDOW       → pencere süresi
 *
 * Redis'te key formatı: "rate:limit:{identifier}"
 * Identifier genellikle userId veya IP adresidir.
 */
@Service
@RequiredArgsConstructor
public class RateLimiterService {

    private final RedisTemplate<String, Object> redisTemplate;

    /**
     * Verilen identifier için isteğe izin verilip verilmeyeceğini kontrol eder.
     * Her çağrıda sayacı 1 artırır.
     *
     * İlk istek geldiğinde TTL başlar.
     * Pencere dolmadan limit aşılırsa false döner.
     *
     * @param identifier userId veya IP adresi
     * @return true → istek kabul edildi, false → limit aşıldı
     */
    public boolean isAllowed(String identifier) {
        String key = CacheConstants.RATE_LIMIT_KEY_PREFIX + identifier;

        // INCR atomik işlemdir — race condition olmaz
        Long requestCount = redisTemplate.opsForValue().increment(key);

        if (requestCount == null) return false;

        if (requestCount == 1L) {
            // İlk istek — pencereyi başlat
            redisTemplate.expire(key, CacheConstants.RATE_LIMIT_WINDOW);
        }

        return requestCount <= CacheConstants.RATE_LIMIT_MAX_REQUESTS;
    }

    /**
     * Mevcut pencerede kalan istek hakkını döndürür.
     * Response header'larına eklemek için kullanılır (X-RateLimit-Remaining).
     *
     * @param identifier userId veya IP adresi
     * @return Kalan istek hakkı (0 ile MAX_REQUESTS arasında)
     */
    public long getRemainingRequests(String identifier) {
        String key = CacheConstants.RATE_LIMIT_KEY_PREFIX + identifier;
        Object count = redisTemplate.opsForValue().get(key);
        if (count == null) return CacheConstants.RATE_LIMIT_MAX_REQUESTS;
        long current = ((Number) count).longValue();
        return Math.max(0, CacheConstants.RATE_LIMIT_MAX_REQUESTS - current);
    }

    /**
     * Belirli bir identifier'ın rate limit sayacını manuel sıfırlar.
     * Test ortamları veya admin işlemleri için kullanılabilir.
     *
     * @param identifier userId veya IP adresi
     */
    public void resetLimit(String identifier) {
        redisTemplate.delete(CacheConstants.RATE_LIMIT_KEY_PREFIX + identifier);
    }
}

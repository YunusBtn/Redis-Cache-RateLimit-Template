package com.yunus.config.cache;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * Manuel Redis cache işlemleri için yardımcı servis.
 *
 * @Cacheable yeterli olmadığı durumlarda kullanılır:
 * - TTL'e jitter ekleyerek cache stampede riskini azaltma
 * - Dinamik TTL ile yazma
 * - Mevcut key'in TTL'ini sıfırlama (session yenileme)
 * - Kalan TTL sorgulama
 *
 * Bu servis domain logic içermez; sadece Redis işlemlerini soyutlar.
 * İhtiyaç duymadığın metotları kullanmak zorunda değilsin.
 */
@Service
@RequiredArgsConstructor
public class CacheService {

    private final RedisTemplate<String, Object> redisTemplate;
    private final Random random = new Random();

    /**
     * Veriyi TTL jitter ile Redis'e yazar.
     *
     * Cache stampede problemini önlemek için basit ve etkili bir yöntemdir.
     * Birden fazla key'in tamamen aynı anda expire olmasını engeller;
     * TTL'leri zaman içine yayar.
     *
     * Örnek:
     * baseTtl = 30 dakika, jitterFactor = 0.1 (CacheConstants.JITTER_FACTOR)
     * → Gerçek TTL: 27–33 dakika arasında rastgele
     *
     * @param key         Redis key
     * @param value       Saklanacak değer
     * @param baseTtl     Hedef TTL süresi
     */
    public void setWithJitter(String key, Object value, Duration baseTtl) {
        long jitterSeconds = (long) (baseTtl.toSeconds() * CacheConstants.JITTER_FACTOR);
        long actualTtl = baseTtl.toSeconds() + (long) ((random.nextDouble() * 2 - 1) * jitterSeconds);
        redisTemplate.opsForValue().set(key, value, Duration.ofSeconds(Math.max(1, actualTtl)));
    }

    /**
     * Veriyi sabit TTL ile Redis'e yazar (jitter olmadan).
     *
     * OTP, token gibi kesin süreli verilerde kullanılır.
     *
     * @param key   Redis key
     * @param value Saklanacak değer
     * @param ttl   Kesin TTL süresi
     */
    public void set(String key, Object value, Duration ttl) {
        redisTemplate.opsForValue().set(key, value, ttl);
    }

    /**
     * Redis'ten değer okur.
     * Dönüş tipi Object'tir; caller tarafında cast yapılması gerekir.
     *
     * @param key Redis key
     * @return Değer varsa Object, yoksa null
     */
    public Object get(String key) {
        return redisTemplate.opsForValue().get(key);
    }

    /**
     * Redis'ten key siler.
     *
     * @param key Silinecek key
     * @return true → silindi, false → key zaten yoktu
     */
    public boolean delete(String key) {
        return Boolean.TRUE.equals(redisTemplate.delete(key));
    }

    /**
     * Key'in Redis'te var olup olmadığını kontrol eder.
     *
     * @param key Kontrol edilecek key
     * @return true → key var, false → key yok
     */
    public boolean exists(String key) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }

    /**
     * Mevcut bir key'in TTL'ini yeniler — veriyi silip yeniden yazmaz.
     *
     * Session yenileme gibi senaryolarda kullanılır:
     * kullanıcı her istekte session süresi uzatılır.
     *
     * @param key Redis key
     * @param ttl Yeni TTL süresi
     * @return true → TTL güncellendi, false → key bulunamadı
     */
    public boolean refreshTtl(String key, Duration ttl) {
        return Boolean.TRUE.equals(redisTemplate.expire(key, ttl));
    }

    /**
     * Key'in kalan TTL süresini döndürür.
     *
     * Dönüş değerleri:
     *  > 0       → kalan saniye
     *  0         → key yok veya süresi dolmuş
     * -1         → key var ama TTL tanımsız (sonsuza kadar yaşar)
     *
     * @param key Redis key
     * @return Kalan TTL (saniye cinsinden Duration)
     */
    public Duration getRemainingTtl(String key) {
        Long seconds = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        if (seconds == null || seconds == -2) return Duration.ZERO;
        if (seconds == -1) return Duration.ofSeconds(-1);
        return Duration.ofSeconds(seconds);
    }
}

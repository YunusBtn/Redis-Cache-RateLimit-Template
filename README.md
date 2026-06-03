# Redis Cache Şablonu — Kullanım Kılavuzu

## Dosya Yapısı

```
config/cache/
├── CacheConstants.java      ← cache isimleri, TTL süreleri, rate limit ayarları
├── RedisConfig.java         ← bağlantı, RedisTemplate, RedisCacheManager
├── CacheService.java        ← manuel cache işlemleri (jitter, TTL, delete)
├── RateLimiterService.java  ← Redis sayaç tabanlı rate limiting
└── RateLimitConfig.java     ← interceptor + WebMvcConfigurer
```

---

## Yeni Projeye Taşırken Yapılacaklar

### 1. CacheConstants.java
```java
// Prefix → proje adını güncelle
public static final String CACHE_PREFIX = "yeni-proje-adı:";

// Cache isimlerini projeye göre güncelle
public static final String PRODUCTS = "products";

// TTL sürelerini projeye göre ayarla
public static final Duration TTL_PRODUCTS = Duration.ofMinutes(30);

// Rate limit ayarlarını projeye göre düzenle
public static final int RATE_LIMIT_MAX_REQUESTS = 100;
public static final Duration RATE_LIMIT_WINDOW = Duration.ofMinutes(1);
```

### 2. RedisConfig.java
```java
// perCacheConfigs map'ini güncelle
Map<String, RedisCacheConfiguration> perCacheConfigs = Map.of(
    CacheConstants.PRODUCTS, defaultCacheConfig.entryTtl(CacheConstants.TTL_PRODUCTS)
);
```

### 3. RateLimitConfig.java
```java
// extractIdentifier() → JWT entegrasyonuna göre güncelle
// addPathPatterns()   → rate limit uygulanacak path'leri güncelle
// excludePathPatterns() → muaf tutulacak path'leri güncelle
```

### 4. application.properties
```properties
spring.data.redis.host=localhost
spring.data.redis.port=6379
spring.data.redis.password=
spring.data.redis.timeout=2000ms
spring.data.redis.lettuce.pool.max-active=10
spring.data.redis.lettuce.pool.max-idle=5
spring.data.redis.lettuce.pool.min-idle=2
spring.data.redis.lettuce.pool.max-wait=1000ms
```

---

## Kullanım Örnekleri

### @Cacheable ile standart cache
```java
@Cacheable(cacheNames = CacheConstants.BUSINESSES, key = "#id")
public BusinessCacheDto getBusiness(Long id) { ... }

@CachePut(cacheNames = CacheConstants.BUSINESSES, key = "#result.id")
public BusinessCacheDto updateBusiness(BusinessUpdateDto dto) { ... }

@CacheEvict(cacheNames = CacheConstants.BUSINESSES, key = "#id")
public void deleteBusiness(Long id) { ... }
```

### CacheService ile manuel cache (jitter'lı)
```java
// Stampede korumalı yazma
cacheService.setWithJitter("product:detail:1", productDto, CacheConstants.TTL_DEFAULT);

// Session TTL yenileme
cacheService.refreshTtl("user:session:" + sessionId, Duration.ofMinutes(30));

// OTP gibi kesin süreli veri
cacheService.set("otp:" + phone, otpCode, Duration.ofMinutes(3));
```

### Cache DTO pattern (önerilen)
```java
// Domain entity'yi direkt cache'leme.
// Paket taşıma/refactor riskine karşı ayrı cache DTO kullan:
public class BusinessCacheDto {
    private Long id;
    private String name;
    // Sadece cache için gereken field'lar
    
    public static BusinessCacheDto from(Business business) { ... }
}
```

---

## Notlar

- `@class` tuzağı: Cache DTO'larını taşıma, paket adı değişirse eski cache kayıtları deserialize edilemez.
- Rate limiter fixed window kullanır. Çok hassas ihtiyaç için Sorted Set tabanlı sliding window'a geçilebilir.
- Redis Cluster veya Sentinel gerekirse RedisConfig'deki RedisStandaloneConfiguration değiştirilmeli.

package com.yunus.config.cache;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.util.Map;

/**
 * Redis bağlantısını, serileştirme ayarlarını ve Spring Cache sistemini yapılandırır.
 *
 * Bu sınıf üç temel bean sağlar:
 * 1. LettuceConnectionFactory → Redis'e fiziksel bağlantı
 * 2. RedisTemplate           → Manuel Redis işlemleri (opsForValue, opsForHash vb.)
 * 3. RedisCacheManager       → @Cacheable, @CacheEvict, @CachePut anotasyonları
 *
 * Yeni projeye taşırken değiştirilecekler:
 * - CacheConstants.CACHE_PREFIX → proje adı
 * - perCacheConfigs             → projeye özel cache isimleri ve TTL'ler
 * - application.properties      → Redis bağlantı bilgileri
 */
@Configuration
@EnableCaching
@RequiredArgsConstructor
public class RedisConfig {

    /**
     * application.properties içindeki spring.data.redis.* ayarlarını inject eder.
     * Host, port, password ve timeout gibi değerleri hardcoded yazmaktan kaçınmak için kullanılır.
     *
     * Gerekli properties:
     *   spring.data.redis.host=localhost
     *   spring.data.redis.port=6379
     *   spring.data.redis.password=        # local'de boş bırakılabilir
     *   spring.data.redis.timeout=2000ms
     */
    private final RedisProperties redisProperties;

    /**
     * Redis'e bağlantıyı kuran factory bean'idir.
     *
     * Standalone yapı kullanılıyor (tek Redis instance).
     * Cluster veya Sentinel gerekirse RedisClusterConfiguration
     * ya da RedisSentinelConfiguration ile değiştirilmeli.
     */
    @Bean
    public LettuceConnectionFactory redisConnectionFactory() {
        RedisStandaloneConfiguration serverConfig = new RedisStandaloneConfiguration();
        serverConfig.setHostName(redisProperties.getHost());
        serverConfig.setPort(redisProperties.getPort());

        if (redisProperties.getPassword() != null && !redisProperties.getPassword().isEmpty()) {
            serverConfig.setPassword(redisProperties.getPassword());
        }

        LettuceClientConfiguration clientConfig = LettuceClientConfiguration.builder()
                .commandTimeout(redisProperties.getTimeout())
                .build();

        return new LettuceConnectionFactory(serverConfig, clientConfig);
    }

    /**
     * Manuel Redis işlemleri için kullanılan template bean'idir.
     *
     * Kullanım örnekleri:
     *   redisTemplate.opsForValue().set(key, value, ttl);
     *   redisTemplate.opsForValue().get(key);
     *   redisTemplate.opsForHash().put(key, field, value);
     *   redisTemplate.delete(key);
     *
     * @Cacheable gibi anotasyonlardan bağımsızdır.
     * CacheService ve RateLimiterService bu template'i kullanır.
     */
    @Bean
    public RedisTemplate<String, Object> redisTemplate(
            LettuceConnectionFactory connectionFactory,
            ObjectMapper objectMapper) {

        StringRedisSerializer stringSerializer = new StringRedisSerializer();
        GenericJackson2JsonRedisSerializer jsonSerializer = buildJsonSerializer(objectMapper);

        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);

        template.setKeySerializer(stringSerializer);
        template.setHashKeySerializer(stringSerializer);
        template.setValueSerializer(jsonSerializer);
        template.setHashValueSerializer(jsonSerializer);

        template.afterPropertiesSet();
        return template;
    }

    /**
     * Spring Cache anotasyonlarının Redis üzerinde çalışmasını sağlayan CacheManager bean'idir.
     *
     * Per-cache TTL ayarları CacheConstants üzerinden yönetilir.
     * Cache prefix ile aynı Redis'i kullanan farklı uygulamalar arasında key izolasyonu sağlanır.
     */
    @Bean
    public RedisCacheManager redisCacheManager(
            LettuceConnectionFactory connectionFactory,
            ObjectMapper objectMapper) {

        StringRedisSerializer stringSerializer = new StringRedisSerializer();
        GenericJackson2JsonRedisSerializer jsonSerializer = buildJsonSerializer(objectMapper);

        RedisCacheConfiguration defaultCacheConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(CacheConstants.TTL_DEFAULT)
                .disableCachingNullValues()
                .serializeKeysWith(
                        RedisSerializationContext.SerializationPair.fromSerializer(stringSerializer))
                .serializeValuesWith(
                        RedisSerializationContext.SerializationPair.fromSerializer(jsonSerializer))
                .prefixCacheNameWith(CacheConstants.CACHE_PREFIX);

        // Her cache için özel TTL — CacheConstants'tan yönetilir.
        // Yeni cache eklendiğinde buraya ve CacheConstants'a eklenir.
        Map<String, RedisCacheConfiguration> perCacheConfigs = Map.of(
                CacheConstants.BUSINESSES,    defaultCacheConfig.entryTtl(CacheConstants.TTL_BUSINESSES),
                CacheConstants.CATEGORIES,    defaultCacheConfig.entryTtl(CacheConstants.TTL_CATEGORIES),
                CacheConstants.APPOINTMENTS,  defaultCacheConfig.entryTtl(CacheConstants.TTL_APPOINTMENTS),
                CacheConstants.USER_PROFILES, defaultCacheConfig.entryTtl(CacheConstants.TTL_USER_PROFILES)
        );

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaultCacheConfig)
                .withInitialCacheConfigurations(perCacheConfigs)
                .build();
    }

    /**
     * RedisTemplate ve RedisCacheManager için ortak JSON serializer üretir.
     *
     * Ana ObjectMapper kopyalanır — global Jackson davranışı bozulmaz.
     * activateDefaultTyping ile @class bilgisi JSON'a eklenir;
     * bu sayede Redis'ten okurken doğru Java sınıfına deserialize edilir.
     */
    private GenericJackson2JsonRedisSerializer buildJsonSerializer(ObjectMapper objectMapper) {
        ObjectMapper redisObjectMapper = objectMapper.copy();
        redisObjectMapper.activateDefaultTyping(
                LaissezFaireSubTypeValidator.instance,
                ObjectMapper.DefaultTyping.NON_FINAL,
                JsonTypeInfo.As.PROPERTY
        );
        return new GenericJackson2JsonRedisSerializer(redisObjectMapper);
    }
}

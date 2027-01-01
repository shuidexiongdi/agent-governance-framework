package com.bank.agent.app.demo;

import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.listener.Topic;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * demo 模式下的内存 Redis 替代：让治理层 Starter 无需外部 Redis 即可启动。
 * 只实现 Starter 实际用到的操作：Value get/set、Hash putAll/entries、List push/range、
 * delete/expire、Pub/Sub。生产模式使用真实 Redis（删除 demo profile 即可）。
 */
public class InMemoryRedisConfig {

    /** 内存存储 + 监听器注册表，供 RedisTemplate 与 Pub/Sub 容器共享。 */
    public static class Store {
        final Map<String, String> values = new ConcurrentHashMap<>();
        final Map<String, Map<Object, Object>> hashes = new ConcurrentHashMap<>();
        final Map<String, List<String>> lists = new ConcurrentHashMap<>();
        final Map<String, List<MessageListener>> listeners = new ConcurrentHashMap<>();

        public Map<String, String> valuesByPrefix(String prefix) {
            Map<String, String> out = new LinkedHashMap<>();
            values.forEach((k, v) -> {
                if (k.startsWith(prefix)) out.put(k, v);
            });
            return out;
        }

        public Map<String, List<String>> listsByPrefix(String prefix) {
            Map<String, List<String>> out = new LinkedHashMap<>();
            lists.forEach((k, v) -> {
                if (k.startsWith(prefix)) out.put(k, List.copyOf(v));
            });
            return out;
        }

        public Map<String, Map<Object, Object>> hashesByPrefix(String prefix) {
            Map<String, Map<Object, Object>> out = new LinkedHashMap<>();
            hashes.forEach((k, v) -> {
                if (k.startsWith(prefix)) out.put(k, new LinkedHashMap<>(v));
            });
            return out;
        }
    }

    public static class InMemoryStringRedisTemplate extends StringRedisTemplate {
        private final Store store;
        private final ValueOperations<String, String> valueOps;
        private final HashOperations<String, Object, Object> hashOps;
        private final ListOperations<String, String> listOps;

        @SuppressWarnings("unchecked")
        public InMemoryStringRedisTemplate(Store store) {
            super(new NoOpConnectionFactory());
            this.store = store;
            this.valueOps = (ValueOperations<String, String>) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class[]{ValueOperations.class},
                    (proxy, method, args) -> {
                        String key = String.valueOf(args[0]);
                        return switch (method.getName()) {
                            case "get" -> store.values.get(key);
                            case "set" -> {
                                store.values.put(key, String.valueOf(args[1]));
                                yield null;
                            }
                            case "delete" -> store.values.remove(key);
                            default -> defaultValue(method.getReturnType());
                        };
                    });
            this.hashOps = (HashOperations<String, Object, Object>) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class[]{HashOperations.class},
                    (proxy, method, args) -> {
                        String key = String.valueOf(args[0]);
                        return switch (method.getName()) {
                            case "putAll" -> {
                                @SuppressWarnings("unchecked")
                                Map<Object, Object> map = (Map<Object, Object>) args[1];
                                store.hashes.computeIfAbsent(key, k -> new LinkedHashMap<>()).putAll(map);
                                yield null;
                            }
                            case "entries" -> new LinkedHashMap<>(store.hashes.getOrDefault(key, Map.of()));
                            case "delete" -> store.hashes.remove(key);
                            default -> defaultValue(method.getReturnType());
                        };
                    });
            this.listOps = (ListOperations<String, String>) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class[]{ListOperations.class},
                    (proxy, method, args) -> {
                        String key = String.valueOf(args[0]);
                        List<String> list = store.lists.computeIfAbsent(key,
                                k -> new CopyOnWriteArrayList<>());
                        return switch (method.getName()) {
                            case "rightPush" -> {
                                list.add(String.valueOf(args[1]));
                                yield (long) list.size();
                            }
                            case "leftPush" -> {
                                list.add(0, String.valueOf(args[1]));
                                yield (long) list.size();
                            }
                            case "size" -> (long) list.size();
                            case "range" -> {
                                long from = (Long) args[1];
                                long to = (Long) args[2];
                                int lo = (int) Math.max(0, from);
                                int hi = (int) Math.min(list.size() - 1, to);
                                yield lo > hi ? List.of() : List.copyOf(list.subList(lo, hi + 1));
                            }
                            case "delete" -> {
                                store.lists.remove(key);
                                yield null;
                            }
                            default -> defaultValue(method.getReturnType());
                        };
                    });
        }

        @Override
        public ListOperations<String, String> opsForList() { return listOps; }

        @Override
        public ValueOperations<String, String> opsForValue() { return valueOps; }

        @Override
        public HashOperations<String, Object, Object> opsForHash() { return hashOps; }

        @Override
        public Boolean expire(String key, long timeout, java.util.concurrent.TimeUnit unit) {
            return true;
        }

        @Override
        public Boolean expire(String key, Duration timeout) { return true; }

        @Override
        public Long convertAndSend(String channel, Object message) {
            List<MessageListener> listeners = store.listeners.getOrDefault(channel, List.of());
            byte[] body = String.valueOf(message).getBytes(StandardCharsets.UTF_8);
            for (MessageListener listener : listeners) {
                listener.onMessage(new org.springframework.data.redis.connection.DefaultMessage(
                        channel.getBytes(StandardCharsets.UTF_8), body),
                        channel.getBytes(StandardCharsets.UTF_8));
            }
            return (long) listeners.size();
        }

        @Override
        public Boolean delete(String key) {
            boolean removed = store.values.remove(key) != null
                    || store.hashes.remove(key) != null
                    || store.lists.remove(key) != null;
            return removed;
        }

        @Override
        public Long delete(Collection<String> keys) {
            long count = 0;
            for (String key : keys) {
                if (Boolean.TRUE.equals(delete(key))) count++;
            }
            return count;
        }

        @Override
        public Boolean hasKey(String key) {
            return store.values.containsKey(key) || store.hashes.containsKey(key);
        }

        private static Object defaultValue(Class<?> type) {
            if (type == boolean.class) return false;
            if (type == int.class) return 0;
            if (type == long.class) return 0L;
            return null;
        }
    }

    public static class InMemoryMessageListenerContainer extends RedisMessageListenerContainer {
        private final Store store;

        public InMemoryMessageListenerContainer(Store store) {
            this.store = store;
        }

        @Override
        public void afterPropertiesSet() {
            // 演示环境不连接真实 Redis
        }

        @Override
        public void addMessageListener(MessageListener listener, Topic topic) {
            if (topic instanceof ChannelTopic channelTopic) {
                store.listeners.computeIfAbsent(channelTopic.getTopic(), k ->
                        new CopyOnWriteArrayList<>()).add(listener);
            }
        }

        @Override
        public void addMessageListener(MessageListener listener, Collection<? extends Topic> topics) {
            topics.forEach(topic -> addMessageListener(listener, topic));
        }

        @Override
        public void removeMessageListener(MessageListener listener, Topic topic) {
            if (topic instanceof ChannelTopic channelTopic) {
                List<MessageListener> list = store.listeners.get(channelTopic.getTopic());
                if (list != null) list.remove(listener);
            }
        }

        @Override
        public void removeMessageListener(MessageListener listener, Collection<? extends Topic> topics) {
            topics.forEach(topic -> removeMessageListener(listener, topic));
        }

        @Override
        public void start() {}

        @Override
        public void stop() {}

        @Override
        public void destroy() {}
    }
}

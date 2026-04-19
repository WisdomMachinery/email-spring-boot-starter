package com.email.starter.core;

import com.email.starter.properties.EmailProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * SMTP 服务器健康检查器，实现高可用架构中的故障发现与自动切换能力。
 *
 * <p><strong>核心职责：</strong></p>
 * <ol>
 *   <li><strong>健康探测：</strong>定期向配置的每台 SMTP 服务器发起连接探测，
 *       验证其网络连通性和服务可用性。</li>
 *   <li><strong>状态维护：</strong>维护每台服务器的 UP/DOWN 状态，
 *       只有状态为 UP 的服务器才会被用于发送邮件。</li>
 *   <li><strong>故障自动切换：</strong>当主服务器故障时，自动将流量切换到可用的备用服务器，
 *       整个过程对上层调用方透明。</li>
 *   <li><strong>故障恢复：</strong>对 DOWN 的服务器持续探测，一旦恢复即重新标记为 UP，
 *       实现故障自愈。</li>
 * </ol>
 *
 * <p><strong>高可用架构设计：</strong></p>
 * 采用 <strong>主备 + 故障自动转移</strong> 模式：
 * <ul>
 *   <li>正常情况下，所有邮件通过主服务器（primary）发送。</li>
 *   <li>主服务器不可用时，按顺序尝试备用服务器（fallback list）。</li>
 *   <li>所有服务器都不可用时，邮件进入死信队列或返回失败。</li>
 *   <li>每台服务器独立维护健康状态，互不影响。</li>
 * </ul>
 */
@Component
public class EmailHealthChecker {

    private static final Logger logger = LoggerFactory.getLogger(EmailHealthChecker.class);

    /** 邮件配置属性 */
    private final EmailProperties properties;

    /**
     * 服务器健康状态映射表。
     * Key 为服务器标识（host:port），Value 为当前是否可用。
     * 使用 ConcurrentHashMap 保证并发安全。
     */
    private final Map<String, AtomicBoolean> serverHealth = new ConcurrentHashMap<>();

    /**
     * 服务器连续失败次数计数器。
     * 用于避免偶发网络抖动导致的误判，只有连续失败超过阈值才标记为 DOWN。
     */
    private final Map<String, AtomicInteger> failureCounts = new ConcurrentHashMap<>();

    /** 健康检查定时任务的执行器 */
    private final ScheduledExecutorService healthCheckExecutor;

    /** 探测时的连续失败阈值，达到此值才标记为 DOWN */
    private static final int FAILURE_THRESHOLD = 2;

    /** 恢复时的连续成功阈值，达到此值才标记为 UP */
    private static final int RECOVERY_THRESHOLD = 2;

    /**
     * 构造方法，初始化所有服务器的健康状态并启动定期检查任务。
     *
     * @param properties 邮件配置属性
     */
    public EmailHealthChecker(EmailProperties properties) {
        this.properties = properties;

        // 初始化主服务器的健康状态为 UP（乐观假设）
        if (properties.getPrimary() != null && properties.getPrimary().getHost() != null) {
            String key = buildKey(properties.getPrimary());
            serverHealth.put(key, new AtomicBoolean(true));
            failureCounts.put(key, new AtomicInteger(0));
        }

        // 初始化所有备用服务器的健康状态
        if (properties.getFallback() != null) {
            for (EmailProperties.SmtpServer server : properties.getFallback()) {
                if (server.getHost() != null) {
                    String key = buildKey(server);
                    serverHealth.put(key, new AtomicBoolean(true));
                    failureCounts.put(key, new AtomicInteger(0));
                }
            }
        }

        // 创建健康检查调度线程池
        EmailProperties.HealthCheck hc = properties.getHealthCheck();
        this.healthCheckExecutor = Executors.newScheduledThreadPool(1, r -> {
            Thread t = new Thread(r, "email-health-checker");
            t.setDaemon(true);
            return t;
        });

        // 如果启用了健康检查，启动定时任务
        if (hc.isEnabled()) {
            startHealthCheckTask();
        }
    }

    /**
     * 获取当前可用于发送邮件的服务器列表。
     * <p>
     * 返回顺序：主服务器（如果 UP）→ 所有 UP 状态的备用服务器。
     * 调用方（如 EmailSender）按此顺序尝试发送，直到成功或列表耗尽。
     * </p>
     *
     * @return 可用服务器列表（可能为空）
     */
    public List<EmailProperties.SmtpServer> getAvailableServers() {
        List<EmailProperties.SmtpServer> available = new ArrayList<>();

        EmailProperties.SmtpServer primary = properties.getPrimary();
        if (primary != null && primary.getHost() != null && isHealthy(primary)) {
            available.add(primary);
        }

        if (properties.getFallback() != null) {
            for (EmailProperties.SmtpServer fallback : properties.getFallback()) {
                if (fallback.getHost() != null && isHealthy(fallback)) {
                    available.add(fallback);
                }
            }
        }

        return available;
    }

    /**
     * 获取优先级最高的可用服务器（通常为主服务器，主故障时返回第一个可用备用服务器）。
     *
     * @return 优先级最高的可用服务器，如果没有可用服务器则返回 null
     */
    public EmailProperties.SmtpServer getPrimaryAvailable() {
        List<EmailProperties.SmtpServer> available = getAvailableServers();
        return available.isEmpty() ? null : available.get(0);
    }

    /**
     * 检查指定服务器是否健康（状态为 UP）。
     *
     * @param server SMTP 服务器配置
     * @return true 表示该服务器当前被标记为可用
     */
    public boolean isHealthy(EmailProperties.SmtpServer server) {
        AtomicBoolean health = serverHealth.get(buildKey(server));
        return health != null && health.get();
    }

    /**
     * 报告某台服务器发送成功。
     * <p>
     * 发送成功时，将连续失败计数器清零。如果该服务器之前被标记为 DOWN，
     * 本次成功会将其计入恢复计数，连续成功达到阈值后重新标记为 UP。
     * </p>
     *
     * @param server 发送成功的服务器
     */
    public void reportSuccess(EmailProperties.SmtpServer server) {
        String key = buildKey(server);
        AtomicInteger failures = failureCounts.get(key);
        if (failures != null) {
            int previous = failures.getAndSet(0);
            if (previous < 0) {
                // 负数表示恢复计数
                int recoveryCount = Math.abs(previous) + 1;
                if (recoveryCount >= RECOVERY_THRESHOLD) {
                    AtomicBoolean health = serverHealth.get(key);
                    if (health != null && !health.get()) {
                        health.set(true);
                        logger.info("SMTP 服务器已恢复可用: {}", key);
                    }
                } else {
                    failureCounts.get(key).set(-recoveryCount);
                }
            }
        }
    }

    /**
     * 报告某台服务器发送失败。
     * <p>
     * 发送失败时，增加连续失败计数。只有连续失败达到阈值后，才会将服务器标记为 DOWN，
     * 避免因单次网络抖动导致的服务器误判。
     * </p>
     *
     * @param server 发送失败的服务器
     */
    public void reportFailure(EmailProperties.SmtpServer server) {
        String key = buildKey(server);
        AtomicInteger failures = failureCounts.get(key);
        if (failures != null) {
            int count = failures.incrementAndGet();
            if (count >= FAILURE_THRESHOLD) {
                AtomicBoolean health = serverHealth.get(key);
                if (health != null && health.get()) {
                    health.set(false);
                    logger.warn("SMTP 服务器连续失败 {} 次，标记为不可用: {}", count, key);
                }
            }
        }
    }

    /**
     * 获取所有服务器的健康状态快照，用于监控端点展示。
     *
     * @return 服务器标识 → 是否健康的映射
     */
    public Map<String, Boolean> getAllHealthStatus() {
        Map<String, Boolean> snapshot = new LinkedHashMap<>();
        for (Map.Entry<String, AtomicBoolean> entry : serverHealth.entrySet()) {
            snapshot.put(entry.getKey(), entry.getValue().get());
        }
        return snapshot;
    }

    /**
     * 启动健康检查定时任务。
     * <p>
     * 每隔配置的间隔时间，向所有已标记为 DOWN 的服务器发起一次连接探测。
     * 探测方式：尝试建立 SMTP 连接并执行登录验证，成功后立即断开。
     * 探测成功则增加恢复计数，探测失败则保持 DOWN 状态。
     * </p>
     */
    private void startHealthCheckTask() {
        healthCheckExecutor.scheduleAtFixedRate(() -> {
            try {
                checkServer(properties.getPrimary());
                if (properties.getFallback() != null) {
                    for (EmailProperties.SmtpServer server : properties.getFallback()) {
                        checkServer(server);
                    }
                }
            } catch (Exception e) {
                logger.error("健康检查任务执行异常", e);
            }
        }, properties.getHealthCheck().getInterval().getSeconds(),
           properties.getHealthCheck().getInterval().getSeconds(),
           TimeUnit.SECONDS);
    }

    /**
     * 对单台服务器执行一次连接探测。
     *
     * @param server 待探测的服务器
     */
    private void checkServer(EmailProperties.SmtpServer server) {
        if (server == null || server.getHost() == null) {
            return;
        }
        String key = buildKey(server);
        AtomicBoolean health = serverHealth.get(key);
        if (health == null || health.get()) {
            // 只检查 DOWN 的服务器，UP 的服务器由实际发送结果驱动状态变化
            return;
        }

        try {
            // 创建邮件会话并尝试连接
            Properties props = buildSessionProperties(server);
            Session session = Session.getInstance(props);
            Transport transport = session.getTransport("smtp");
            transport.connect(server.getHost(), server.getPort(), server.getUsername(), server.getPassword());
            transport.close();

            // 连接成功，增加恢复计数
            AtomicInteger failures = failureCounts.get(key);
            if (failures != null) {
                int current = failures.get();
                if (current < 0) {
                    int recoveryCount = Math.abs(current) + 1;
                    if (recoveryCount >= RECOVERY_THRESHOLD) {
                        health.set(true);
                        failures.set(0);
                        logger.info("健康检查探测成功，SMTP 服务器已恢复: {}", key);
                    } else {
                        failures.set(-recoveryCount);
                        logger.debug("健康检查探测成功，恢复计数: {}/{} - {}", recoveryCount, RECOVERY_THRESHOLD, key);
                    }
                } else {
                    // 之前是正的失败计数，从0开始恢复计数
                    failures.set(-1);
                }
            }
        } catch (MessagingException e) {
            logger.debug("健康检查探测失败: {} - {}", key, e.getMessage());
        }
    }

    /**
     * 为指定服务器构建邮件会话属性。
     *
     * @param server SMTP 服务器配置
     * @return Properties 邮件会话属性
     */
    private Properties buildSessionProperties(EmailProperties.SmtpServer server) {
        Properties props = new Properties();
        props.put("mail.smtp.host", server.getHost());
        props.put("mail.smtp.port", String.valueOf(server.getPort()));
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.connectiontimeout", (int) server.getConnectionTimeout().toMillis());
        props.put("mail.smtp.timeout", (int) server.getSendTimeout().toMillis());
        if (server.isStarttls()) {
            props.put("mail.smtp.starttls.enable", "true");
        }
        if (server.isSsl()) {
            props.put("mail.smtp.socketFactory.port", String.valueOf(server.getPort()));
            props.put("mail.smtp.socketFactory.class", "javax.net.ssl.SSLSocketFactory");
        }
        if (server.getProps() != null) {
            props.putAll(server.getProps());
        }
        return props;
    }

    /**
     * 构建服务器的唯一标识 Key。
     *
     * @param server SMTP 服务器配置
     * @return host:port 格式的字符串
     */
    private String buildKey(EmailProperties.SmtpServer server) {
        return server.getHost() + ":" + server.getPort();
    }
}

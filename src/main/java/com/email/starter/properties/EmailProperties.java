package com.email.starter.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 邮件发送模块的配置属性类，通过 {@code @ConfigurationProperties} 与 application.yml 绑定。
 *
 * <p>前缀为 {@code email.starter}，所有邮件相关的配置项均以此开头。</p>
 *
 * <p>配置示例：</p>
 * <pre>
 * email:
 *   starter:
 *     enabled: true
 *     default-from: no-reply@example.com
 *     primary:
 *       host: smtp.qq.com
 *       port: 587
 *       username: xxx@qq.com
 *       password: xxxxxx
 * </pre>
 */
@ConfigurationProperties(prefix = "email.starter")
public class EmailProperties {

    /**
     * 邮件模块总开关，默认开启。
     * 设为 false 时，整个邮件系统将不可用，所有发送请求直接抛异常。
     */
    private boolean enabled = true;

    /**
     * 默认发件人地址。当发送邮件时未指定 from，将使用此地址。
     * 建议设置为企业的官方邮箱，如 no-reply@company.com。
     */
    private String defaultFrom;

    /**
     * 默认邮件编码，通常为 UTF-8。
     * 决定了邮件主题和正文的字符集，影响中文等非 ASCII 字符的显示。
     */
    private String defaultEncoding = "UTF-8";

    /**
     * 主 SMTP 服务器配置。邮件优先通过此服务器发送。
     */
    private SmtpServer primary = new SmtpServer();

    /**
     * 备用 SMTP 服务器列表，实现高可用的故障转移。
     * 当主服务器连接失败或发送异常时，系统会按顺序尝试备用服务器。
     */
    private List<SmtpServer> fallback = new ArrayList<>();

    /**
     * 线程池配置，控制邮件发送的并发度。
     */
    private ThreadPool threadPool = new ThreadPool();

    /**
     * 重试策略配置，提高发送成功率。
     */
    private Retry retry = new Retry();

    /**
     * 定时任务调度配置，控制定时邮件的线程资源。
     */
    private Scheduler scheduler = new Scheduler();

    /**
     * 健康检查配置，用于检测 SMTP 服务器可用性，实现故障自动切换。
     */
    private HealthCheck healthCheck = new HealthCheck();

    /**
     * 模板引擎配置，定义模板存放路径和默认扩展名。
     */
    private Template template = new Template();

    /**
     * 死信队列（Dead Letter Queue）配置。
     * 发送失败超过重试次数的邮件会被暂存，供后续人工干预或补偿重发。
     */
    private DeadLetterQueue deadLetterQueue = new DeadLetterQueue();

    // ==================== Getter / Setter ====================

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getDefaultFrom() { return defaultFrom; }
    public void setDefaultFrom(String defaultFrom) { this.defaultFrom = defaultFrom; }

    public String getDefaultEncoding() { return defaultEncoding; }
    public void setDefaultEncoding(String defaultEncoding) { this.defaultEncoding = defaultEncoding; }

    public SmtpServer getPrimary() { return primary; }
    public void setPrimary(SmtpServer primary) { this.primary = primary; }

    public List<SmtpServer> getFallback() { return fallback; }
    public void setFallback(List<SmtpServer> fallback) { this.fallback = fallback; }

    public ThreadPool getThreadPool() { return threadPool; }
    public void setThreadPool(ThreadPool threadPool) { this.threadPool = threadPool; }

    public Retry getRetry() { return retry; }
    public void setRetry(Retry retry) { this.retry = retry; }

    public Scheduler getScheduler() { return scheduler; }
    public void setScheduler(Scheduler scheduler) { this.scheduler = scheduler; }

    public HealthCheck getHealthCheck() { return healthCheck; }
    public void setHealthCheck(HealthCheck healthCheck) { this.healthCheck = healthCheck; }

    public Template getTemplate() { return template; }
    public void setTemplate(Template template) { this.template = template; }

    public DeadLetterQueue getDeadLetterQueue() { return deadLetterQueue; }
    public void setDeadLetterQueue(DeadLetterQueue deadLetterQueue) { this.deadLetterQueue = deadLetterQueue; }

    /**
     * SMTP 服务器配置子类。
     * 支持常见的邮箱服务商（QQ邮箱、163邮箱、Gmail、Outlook、企业邮箱等）。
     */
    public static class SmtpServer {
        /** SMTP 服务器主机地址，如 smtp.qq.com、smtp.163.com、smtp.gmail.com */
        private String host;
        /** SMTP 服务器端口，如 25、465（SSL）、587（STARTTLS） */
        private int port = 587;
        /** 登录用户名，通常为完整的邮箱地址 */
        private String username;
        /** 登录密码或授权码（注意：QQ邮箱、163邮箱等需要使用授权码而非登录密码） */
        private String password;
        /** 是否启用 STARTTLS 加密传输，默认 true。端口 587 通常需要开启 */
        private boolean starttls = true;
        /** 是否启用 SSL 加密传输，默认 false。端口 465 需要开启 */
        private boolean ssl = false;
        /** 连接超时时间，默认 10 秒 */
        private Duration connectionTimeout = Duration.ofSeconds(10);
        /** 发送超时时间，默认 30 秒 */
        private Duration sendTimeout = Duration.ofSeconds(30);
        /** 该服务器的权重，用于负载均衡（值越大优先级越高），默认 1 */
        private int weight = 1;
        /** 自定义属性，用于扩展邮件会话属性，如认证机制、调试模式等 */
        private Map<String, String> props = new HashMap<>();

        public String getHost() { return host; }
        public void setHost(String host) { this.host = host; }
        public int getPort() { return port; }
        public void setPort(int port) { this.port = port; }
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public boolean isStarttls() { return starttls; }
        public void setStarttls(boolean starttls) { this.starttls = starttls; }
        public boolean isSsl() { return ssl; }
        public void setSsl(boolean ssl) { this.ssl = ssl; }
        public Duration getConnectionTimeout() { return connectionTimeout; }
        public void setConnectionTimeout(Duration connectionTimeout) { this.connectionTimeout = connectionTimeout; }
        public Duration getSendTimeout() { return sendTimeout; }
        public void setSendTimeout(Duration sendTimeout) { this.sendTimeout = sendTimeout; }
        public int getWeight() { return weight; }
        public void setWeight(int weight) { this.weight = weight; }
        public Map<String, String> getProps() { return props; }
        public void setProps(Map<String, String> props) { this.props = props; }
    }

    /**
     * 线程池配置子类。
     * 邮件发送属于 IO 密集型操作，线程池配置直接影响发送吞吐量和系统稳定性。
     */
    public static class ThreadPool {
        /** 核心线程数，默认 4。即使空闲也会保留的线程数 */
        private int coreSize = 4;
        /** 最大线程数，默认 16。线程池能创建的最大线程数 */
        private int maxSize = 16;
        /** 非核心线程的空闲存活时间，默认 60 秒 */
        private Duration keepAlive = Duration.ofSeconds(60);
        /** 任务队列容量，默认 1000。超过此容量的任务将被拒绝或进入死信队列 */
        private int queueCapacity = 1000;
        /** 线程名称前缀，默认 "email-sender-" */
        private String threadNamePrefix = "email-sender-";
        /** 是否使用异步发送模式，默认 true。为 false 时所有发送都在调用线程同步执行 */
        private boolean async = true;

        public int getCoreSize() { return coreSize; }
        public void setCoreSize(int coreSize) { this.coreSize = coreSize; }
        public int getMaxSize() { return maxSize; }
        public void setMaxSize(int maxSize) { this.maxSize = maxSize; }
        public Duration getKeepAlive() { return keepAlive; }
        public void setKeepAlive(Duration keepAlive) { this.keepAlive = keepAlive; }
        public int getQueueCapacity() { return queueCapacity; }
        public void setQueueCapacity(int queueCapacity) { this.queueCapacity = queueCapacity; }
        public String getThreadNamePrefix() { return threadNamePrefix; }
        public void setThreadNamePrefix(String threadNamePrefix) { this.threadNamePrefix = threadNamePrefix; }
        public boolean isAsync() { return async; }
        public void setAsync(boolean async) { this.async = async; }
    }

    /**
     * 重试策略配置子类。
     * 采用指数退避（Exponential Backoff）算法，避免在服务器短暂故障时集中重试造成雪崩。
     */
    public static class Retry {
        /** 是否启用重试，默认 true */
        private boolean enabled = true;
        /** 最大重试次数（不包括首次尝试），默认 3 次 */
        private int maxAttempts = 3;
        /** 初始重试间隔，默认 2 秒 */
        private Duration initialInterval = Duration.ofSeconds(2);
        /** 重试间隔的倍数（指数退避），默认 2.0。即第2次等4秒，第3次等8秒 */
        private double multiplier = 2.0;
        /** 最大重试间隔上限，默认 60 秒。防止指数增长过大 */
        private Duration maxInterval = Duration.ofSeconds(60);

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getMaxAttempts() { return maxAttempts; }
        public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
        public Duration getInitialInterval() { return initialInterval; }
        public void setInitialInterval(Duration initialInterval) { this.initialInterval = initialInterval; }
        public double getMultiplier() { return multiplier; }
        public void setMultiplier(double multiplier) { this.multiplier = multiplier; }
        public Duration getMaxInterval() { return maxInterval; }
        public void setMaxInterval(Duration maxInterval) { this.maxInterval = maxInterval; }
    }

    /**
     * 定时调度配置子类。
     */
    public static class Scheduler {
        /** 调度线程池大小，默认 2 */
        private int poolSize = 2;
        /** 调度线程名称前缀，默认 "email-scheduler-" */
        private String threadNamePrefix = "email-scheduler-";

        public int getPoolSize() { return poolSize; }
        public void setPoolSize(int poolSize) { this.poolSize = poolSize; }
        public String getThreadNamePrefix() { return threadNamePrefix; }
        public void setThreadNamePrefix(String threadNamePrefix) { this.threadNamePrefix = threadNamePrefix; }
    }

    /**
     * 健康检查配置子类。
     * 定期检查 SMTP 服务器的可用性，实现故障的自动发现与切换。
     */
    public static class HealthCheck {
        /** 是否启用健康检查，默认 true */
        private boolean enabled = true;
        /** 检查间隔，默认 30 秒 */
        private Duration interval = Duration.ofSeconds(30);
        /** 检查超时时间，默认 5 秒 */
        private Duration timeout = Duration.ofSeconds(5);

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public Duration getInterval() { return interval; }
        public void setInterval(Duration interval) { this.interval = interval; }
        public Duration getTimeout() { return timeout; }
        public void setTimeout(Duration timeout) { this.timeout = timeout; }
    }

    /**
     * 模板引擎配置子类。
     */
    public static class Template {
        /** 模板文件存放路径，默认 "classpath:/templates/email/" */
        private String location = "classpath:/templates/email/";
        /** 默认模板文件扩展名，默认 ".ftl"（Freemarker 格式） */
        private String suffix = ".ftl";
        /** 缓存模板，默认 true。生产环境开启可提高性能，开发环境可关闭便于热更新 */
        private boolean cache = true;

        public String getLocation() { return location; }
        public void setLocation(String location) { this.location = location; }
        public String getSuffix() { return suffix; }
        public void setSuffix(String suffix) { this.suffix = suffix; }
        public boolean isCache() { return cache; }
        public void setCache(boolean cache) { this.cache = cache; }
    }

    /**
     * 死信队列配置子类。
     * 用于暂存多次重试后仍发送失败的邮件，支持内存和日志两种模式。
     */
    public static class DeadLetterQueue {
        /** 是否启用死信队列，默认 true */
        private boolean enabled = true;
        /** 最大容量，默认 10000 条 */
        private int maxSize = 10000;
        /** 是否将死信记录到日志，默认 true */
        private boolean logEnabled = true;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getMaxSize() { return maxSize; }
        public void setMaxSize(int maxSize) { this.maxSize = maxSize; }
        public boolean isLogEnabled() { return logEnabled; }
        public void setLogEnabled(boolean logEnabled) { this.logEnabled = logEnabled; }
    }
}

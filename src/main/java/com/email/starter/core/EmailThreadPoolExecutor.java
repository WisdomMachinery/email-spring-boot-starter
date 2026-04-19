package com.email.starter.core;

import com.email.starter.properties.EmailProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.*;

/**
 * 邮件发送线程池管理器，负责创建和管理邮件发送任务的执行线程池。
 *
 * <p><strong>设计考虑：</strong></p>
 * 邮件发送是典型的 <strong>IO 密集型</strong> 操作（涉及网络连接、SMTP 协议交互、数据传输），
 * 线程在等待 SMTP 服务器响应时会处于阻塞状态。因此线程池的核心参数应适当放大，
 * 以充分利用等待时间并发处理更多邮件。
 *
 * <p><strong>拒绝策略：</strong></p>
 * 采用 {@link ThreadPoolExecutor.CallerRunsPolicy}，当线程池和队列都满时，
 * 由提交任务的调用线程自己执行发送。这种策略提供了一种自然的背压（Backpressure）机制：
 * 当系统负载过高时，调用方会因执行邮件发送而自然放慢提交速度，避免任务无限堆积导致内存溢出。
 *
 * <p><strong>与 Spring @Async 的区别：</strong></p>
 * 本线程池是专门为邮件发送设计的独立线程池，与 Spring 的全局 @Async 线程池隔离。
 * 这样做的好处是：邮件发送的高延迟不会影响其他异步任务的执行，同时邮件任务的拒绝、
 * 监控、调优都可以独立进行。
 */
@Component
public class EmailThreadPoolExecutor {

    private static final Logger logger = LoggerFactory.getLogger(EmailThreadPoolExecutor.class);

    /** 邮件配置属性 */
    private final EmailProperties properties;

    /** 邮件发送专用的线程池实例 */
    private final ThreadPoolExecutor executor;

    /**
     * 构造方法，根据配置创建线程池。
     *
     * @param properties 邮件配置属性
     */
    public EmailThreadPoolExecutor(EmailProperties properties) {
        this.properties = properties;
        EmailProperties.ThreadPool poolConfig = properties.getThreadPool();

        // 创建有界阻塞队列，防止任务无限堆积导致内存溢出。
        // 队列满后，新任务将触发拒绝策略。
        BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>(poolConfig.getQueueCapacity());

        // 创建线程工厂，为每个线程设置有意义的名称，便于日志排查和监控。
        ThreadFactory threadFactory = new ThreadFactory() {
            private final java.util.concurrent.atomic.AtomicInteger counter = new java.util.concurrent.atomic.AtomicInteger(0);
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, poolConfig.getThreadNamePrefix() + counter.incrementAndGet());
                t.setDaemon(false); // 非守护线程，确保邮件发送任务不会被强制中断
                return t;
            }
        };

        // 初始化线程池。
        this.executor = new ThreadPoolExecutor(
            poolConfig.getCoreSize(),           // 核心线程数
            poolConfig.getMaxSize(),            // 最大线程数
            poolConfig.getKeepAlive().getSeconds(), // 非核心线程空闲存活时间（秒）
            TimeUnit.SECONDS,
            queue,
            threadFactory,
            new ThreadPoolExecutor.CallerRunsPolicy() // 拒绝策略：调用方线程自己执行
        );

        // 允许核心线程在空闲时也被回收，避免长期占用资源。
        this.executor.allowCoreThreadTimeOut(true);

        logger.info("邮件发送线程池已初始化 - 核心线程数: {}, 最大线程数: {}, 队列容量: {}, 异步模式: {}",
            poolConfig.getCoreSize(), poolConfig.getMaxSize(), poolConfig.getQueueCapacity(), poolConfig.isAsync());
    }

    /**
     * 提交一个邮件发送任务到线程池。
     *
     * @param task 发送任务（Runnable）
     * @return Future 对象，可用于跟踪任务执行状态
     */
    public Future<?> submit(Runnable task) {
        return executor.submit(task);
    }

    /**
     * 提交一个带返回值的邮件发送任务到线程池。
     *
     * @param task 发送任务（Callable）
     * @param <T>  返回类型
     * @return Future 对象
     */
    public <T> Future<T> submit(Callable<T> task) {
        return executor.submit(task);
    }

    /**
     * 执行一个无返回值的邮件发送任务。
     *
     * @param task 发送任务
     */
    public void execute(Runnable task) {
        executor.execute(task);
    }

    /**
     * 判断当前是否启用了异步发送模式。
     *
     * @return true 表示异步模式，任务提交到线程池执行；
     *         false 表示同步模式，任务在调用线程直接执行
     */
    public boolean isAsync() {
        return properties.getThreadPool().isAsync();
    }

    /**
     * 获取线程池的当前活跃线程数。
     *
     * @return 正在执行任务的线程数量
     */
    public int getActiveCount() {
        return executor.getActiveCount();
    }

    /**
     * 获取线程池的当前队列大小。
     *
     * @return 等待执行的任务数量
     */
    public int getQueueSize() {
        return executor.getQueue().size();
    }

    /**
     * 获取线程池已执行的任务总数。
     *
     * @return 历史任务总数
     */
    public long getCompletedTaskCount() {
        return executor.getCompletedTaskCount();
    }

    /**
     * 关闭线程池，优雅地等待所有已提交任务完成。
     */
    public void shutdown() {
        logger.info("正在关闭邮件发送线程池...");
        executor.shutdown();
        try {
            if (!executor.awaitTermination(60, TimeUnit.SECONDS)) {
                logger.warn("线程池未能在60秒内完成所有任务，强制关闭");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}

package com.email.starter.core;

import com.email.starter.model.EmailMessage;
import com.email.starter.properties.EmailProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.*;

/**
 * 邮件定时发送调度器，负责将计划在未来某个时间点发送的邮件排入调度队列，
 * 并在到达预定时间时触发实际发送。
 *
 * <p><strong>核心工作机制：</strong></p>
 * 内部维护一个优先级阻塞队列（按 scheduledTime 排序），由一个独立的调度线程不断扫描队列头部。
 * 当队列头部邮件的 scheduledTime 到达或已过时，取出该邮件并提交到发送线程池执行。
 * 这种设计兼顾了低延迟（精确到秒级）和低资源占用（避免轮询）。
 *
 * <p><strong>与 Java ScheduledExecutorService 的区别：</strong></p>
 * 使用独立的优先级队列而非 ScheduledExecutorService，原因如下：
 * <ul>
 *   <li>支持按时间排序的批量取件，便于批量合并发送。</li>
 *   <li>可以灵活查看和取消待发送的邮件。</li>
 *   <li>避免为每封定时邮件创建一个独立的 ScheduledFuture，降低内存开销。</li>
 * </ul>
 */
@Component
public class EmailTaskScheduler {

    private static final Logger logger = LoggerFactory.getLogger(EmailTaskScheduler.class);

    /** 邮件配置属性 */
    private final EmailProperties properties;

    /** 实际执行邮件发送的核心发送器 */
    private final EmailSender emailSender;

    /**
     * 定时邮件的优先级队列，按 scheduledTime 升序排列。
     * 队首永远是最近要发送的邮件。
     */
    private final PriorityBlockingQueue<ScheduledEmail> scheduledQueue =
        new PriorityBlockingQueue<>(100, Comparator.comparing(se -> se.scheduledTime));

    /** 调度线程的执行器 */
    private final ScheduledExecutorService schedulerExecutor;

    /** 调度线程的运行标志 */
    private volatile boolean running = true;

    /**
     * 构造方法，初始化调度线程。
     *
     * @param properties  邮件配置属性
     * @param emailSender 邮件发送器
     */
    public EmailTaskScheduler(EmailProperties properties, EmailSender emailSender) {
        this.properties = properties;
        this.emailSender = emailSender;

        this.schedulerExecutor = Executors.newScheduledThreadPool(
            properties.getScheduler().getPoolSize(),
            r -> {
                Thread t = new Thread(r, properties.getScheduler().getThreadNamePrefix() + "dispatcher");
                t.setDaemon(true);
                return t;
            }
        );

        // 启动调度分发线程
        startDispatcher();
    }

    /**
     * 将一封邮件加入定时发送队列。
     *
     * <p>调用方设置 {@link EmailMessage#setScheduledTime(LocalDateTime)} 后，
     * 通过 {@link EmailSender#send(EmailMessage)} 发送时，系统检测到 scheduledTime 不为 null，
     * 会自动调用此方法将邮件加入队列，而不会立即发送。</p>
     *
     * @param message 要定时发送的邮件
     * @return 调度任务ID，可用于后续查询或取消
     */
    public String schedule(EmailMessage message) {
        if (message.getScheduledTime() == null) {
            throw new IllegalArgumentException("定时邮件必须设置 scheduledTime");
        }
        ScheduledEmail se = new ScheduledEmail(message.getMessageId(), message);
        scheduledQueue.offer(se);
        logger.info("邮件已加入定时队列 - messageId: {}, 计划发送时间: {}",
            message.getMessageId(), message.getScheduledTime());
        return se.taskId;
    }

    /**
     * 取消一个已排队的定时邮件。
     *
     * @param taskId 调度任务ID
     * @return true 表示成功取消，false 表示该任务已发送或不存在
     */
    public boolean cancel(String taskId) {
        for (ScheduledEmail se : scheduledQueue) {
            if (se.taskId.equals(taskId)) {
                scheduledQueue.remove(se);
                logger.info("定时邮件已取消 - taskId: {}", taskId);
                return true;
            }
        }
        return false;
    }

    /**
     * 获取当前定时队列中的待发送邮件数量。
     *
     * @return 待发送邮件数
     */
    public int getPendingCount() {
        return scheduledQueue.size();
    }

    /**
     * 获取当前定时队列中的邮件列表（快照）。
     *
     * @return 待发送邮件列表
     */
    public Map<String, LocalDateTime> getPendingEmails() {
        Map<String, LocalDateTime> result = new LinkedHashMap<>();
        for (ScheduledEmail se : scheduledQueue) {
            result.put(se.taskId, se.scheduledTime);
        }
        return result;
    }

    /**
     * 启动调度分发线程。
     * <p>
     * 该线程每秒扫描一次队列头部：
     * <ol>
     *   <li>如果队列为空，等待下一秒。</li>
     *   <li>如果队首邮件的 scheduledTime 已到达或已过时，取出并提交发送。</li>
     *   <li>如果队首邮件的 scheduledTime 还未到，等待下一秒再检查。</li>
     * </ol>
     * </p>
     */
    private void startDispatcher() {
        schedulerExecutor.scheduleAtFixedRate(() -> {
            if (!running) {
                return;
            }
            try {
                LocalDateTime now = LocalDateTime.now();
                while (!scheduledQueue.isEmpty()) {
                    ScheduledEmail se = scheduledQueue.peek();
                    if (se == null) {
                        break;
                    }
                    // 检查队首邮件是否已到发送时间
                    if (!se.scheduledTime.isAfter(now)) {
                        se = scheduledQueue.poll();
                        if (se != null) {
                            logger.info("定时邮件触发发送 - taskId: {}, messageId: {}",
                                se.taskId, se.message.getMessageId());
                            // 提交到发送线程池异步执行
                            emailSender.sendAsync(se.message);
                        }
                    } else {
                        // 队首邮件还未到时间，后面的邮件时间更晚，无需继续检查
                        break;
                    }
                }
            } catch (Exception e) {
                logger.error("定时调度分发异常", e);
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    /**
     * 关闭调度器。
     */
    public void shutdown() {
        running = false;
        schedulerExecutor.shutdown();
    }

    /**
     * 内部类，封装定时邮件的任务信息。
     */
    private static class ScheduledEmail {
        /** 调度任务唯一标识 */
        final String taskId;
        /** 关联的邮件消息 */
        final EmailMessage message;
        /** 计划发送时间 */
        final LocalDateTime scheduledTime;

        ScheduledEmail(String taskId, EmailMessage message) {
            this.taskId = taskId;
            this.message = message;
            this.scheduledTime = message.getScheduledTime();
        }
    }
}

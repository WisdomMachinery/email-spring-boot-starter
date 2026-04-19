package com.email.starter.core;

import com.email.starter.exception.EmailException;
import com.email.starter.model.EmailAttachment;
import com.email.starter.model.EmailMessage;
import com.email.starter.properties.EmailProperties;
import jakarta.activation.DataHandler;
import jakarta.activation.DataSource;
import jakarta.activation.FileDataSource;
import jakarta.mail.*;
import jakarta.mail.internet.*;
import jakarta.mail.util.ByteArrayDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

/**
 * 邮件发送核心类，是整个邮件系统的<strong>核心引擎</strong>。
 *
 * <p><strong>职责范围：</strong></p>
 * <ol>
 *   <li><strong>邮件内容构建：</strong>将 {@link EmailMessage} 转换为符合 MIME 标准的
 *       {@link jakarta.mail.internet.MimeMessage}，处理 HTML/纯文本、附件、抄送/密送等。</li>
 *   <li><strong>模板渲染：</strong>如果邮件指定了模板，调用 {@link EmailTemplateEngine} 渲染正文内容。</li>
 *   <li><strong>服务器选择：</strong>通过 {@link EmailHealthChecker} 获取可用的 SMTP 服务器列表，
 *       实现主备故障自动转移。</li>
 *   <li><strong>重试机制：</strong>通过 {@link EmailRetryPolicy} 对可重试的异常执行指数退避重试。</li>
 *   <li><strong>同步/异步发送：</strong>支持调用线程同步发送和线程池异步发送两种模式。</li>
 *   <li><strong>批量发送：</strong>支持一次提交多封邮件，自动分批并发处理。</li>
 *   <li><strong>死信处理：</strong>多次重试后仍失败的邮件进入死信队列，供后续排查和补偿重发。</li>
 * </ol>
 *
 * <p><strong>高可用发送流程：</strong></p>
 * <pre>
 * 1. 获取可用服务器列表（主服务器 + 可用备用服务器）
 * 2. FOR each 服务器:
 *      a. 尝试发送
 *      b. IF 成功 → 返回成功结果，报告服务器健康
 *      c. IF 失败且可重试 → 等待退避时间，继续下一服务器
 *      d. IF 失败且不可重试 → 直接进入死信队列
 * 3. 所有服务器均失败 → 进入死信队列
 * </pre>
 */
@Component
public class EmailSender {

    private static final Logger logger = LoggerFactory.getLogger(EmailSender.class);

    /** 邮件配置属性 */
    private final EmailProperties properties;
    /** 模板引擎，用于渲染模板邮件 */
    private final EmailTemplateEngine templateEngine;
    /** 线程池管理器，控制发送任务的并发执行 */
    private final EmailThreadPoolExecutor threadPoolExecutor;
    /** 重试策略，判断是否重试及计算退避时间 */
    private final EmailRetryPolicy retryPolicy;
    /** 健康检查器，提供可用服务器列表和故障报告 */
    private final EmailHealthChecker healthChecker;
    /** 定时调度器，处理计划发送的邮件 */
    private final EmailTaskScheduler taskScheduler;

    /** 死信队列，内存级存储发送最终失败的邮件 */
    private final List<EmailMessage> deadLetterQueue = Collections.synchronizedList(new ArrayList<>());

    public EmailSender(EmailProperties properties,
                       EmailTemplateEngine templateEngine,
                       EmailThreadPoolExecutor threadPoolExecutor,
                       EmailRetryPolicy retryPolicy,
                       EmailHealthChecker healthChecker,
                       EmailTaskScheduler taskScheduler) {
        this.properties = properties;
        this.templateEngine = templateEngine;
        this.threadPoolExecutor = threadPoolExecutor;
        this.retryPolicy = retryPolicy;
        this.healthChecker = healthChecker;
        this.taskScheduler = taskScheduler;
    }

    // ===================== 单封邮件发送 =====================

    /**
     * 发送单封邮件。
     *
     * <p>如果邮件的 {@code scheduledTime} 已设置，邮件会被加入定时队列而非立即发送。
     * 如果配置了异步模式且非定时邮件，则提交到线程池执行。</p>
     *
     * @param message 邮件消息
     * @return 发送结果
     */
    public EmailResult send(EmailMessage message) {
        // 检查模块是否启用
        if (!properties.isEnabled()) {
            throw new EmailException("EMAIL_001", "邮件模块已禁用，请在配置中设置 email.starter.enabled=true");
        }

        // 如果设置了计划发送时间，加入定时队列
        if (message.getScheduledTime() != null && message.getScheduledTime().isAfter(LocalDateTime.now())) {
            taskScheduler.schedule(message);
            return EmailResult.success(message, "SCHEDULED", 0, 0);
        }

        // 异步模式：提交到线程池
        if (threadPoolExecutor.isAsync()) {
            threadPoolExecutor.execute(() -> doSend(message));
            // 异步模式下立即返回一个占位结果，实际结果需要后续查询
            return EmailResult.success(message, "ASYNC_QUEUED", 0, 0);
        }

        // 同步模式：在当前线程直接执行
        return doSend(message);
    }

    /**
     * 异步发送单封邮件，返回 Future 以便跟踪执行状态。
     *
     * @param message 邮件消息
     * @return Future 对象，可通过 get() 获取最终结果
     */
    public Future<EmailResult> sendAsync(EmailMessage message) {
        if (!properties.isEnabled()) {
            CompletableFuture<EmailResult> future = new CompletableFuture<>();
            future.completeExceptionally(
                new EmailException("EMAIL_001", "邮件模块已禁用"));
            return future;
        }

        return threadPoolExecutor.submit(() -> doSend(message));
    }

    /**
     * 发送单封邮件并返回 CompletableFuture，支持链式异步操作。
     *
     * @param message 邮件消息
     * @return CompletableFuture 对象
     */
    public CompletableFuture<EmailResult> sendFuture(EmailMessage message) {
        return CompletableFuture.supplyAsync(() -> send(message), threadPoolExecutor::execute);
    }

    // ===================== 批量邮件发送 =====================

    /**
     * 批量发送邮件。
     *
     * <p>批量发送会逐封调用 {@link #doSend(EmailMessage)}，每封邮件独立进行
     * 服务器选择、重试和结果记录。所有邮件并发提交到线程池执行（异步模式下），
     * 调用方会收到每封邮件对应的结果列表。</p>
     *
     * @param messages 邮件列表
     * @return 每封邮件的发送结果列表
     */
    public List<EmailResult> sendBatch(List<EmailMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return Collections.emptyList();
        }

        List<EmailResult> results = Collections.synchronizedList(new ArrayList<>());

        if (threadPoolExecutor.isAsync()) {
            // 异步模式：并发提交所有邮件
            List<Future<?>> futures = new ArrayList<>();
            for (EmailMessage message : messages) {
                futures.add(threadPoolExecutor.submit(() -> {
                    EmailResult result = doSend(message);
                    results.add(result);
                }));
            }
            // 等待所有任务完成
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (Exception e) {
                    logger.error("批量发送任务等待异常", e);
                }
            }
        } else {
            // 同步模式：串行发送
            for (EmailMessage message : messages) {
                results.add(doSend(message));
            }
        }

        return results;
    }

    /**
     * 批量发送邮件并返回 Future，适用于需要异步获取批量结果的场景。
     *
     * @param messages 邮件列表
     * @return Future 对象，包含所有邮件的发送结果
     */
    public Future<List<EmailResult>> sendBatchAsync(List<EmailMessage> messages) {
        return threadPoolExecutor.submit(() -> sendBatch(messages));
    }

    // ===================== 核心发送逻辑 =====================

    /**
     * 执行实际的邮件发送操作。
     *
     * <p>这是整个邮件发送的核心方法，包含了完整的邮件构建、服务器选择、
     * 发送执行、重试、健康报告和死信处理逻辑。</p>
     *
     * @param message 邮件消息
     * @return 发送结果
     */
    private EmailResult doSend(EmailMessage message) {
        long startTime = System.currentTimeMillis();
        int retryCount = 0;

        try {
            // 步骤1：构建 MIME 邮件
            MimeMessage mimeMessage = buildMimeMessage(message);

            // 步骤2：获取可用服务器列表
            List<EmailProperties.SmtpServer> servers = healthChecker.getAvailableServers();
            if (servers.isEmpty()) {
                throw new EmailException("EMAIL_008", "所有 SMTP 服务器均不可用，请检查网络连接和服务器配置")
                    .setMessageId(message.getMessageId());
            }

            // 步骤3：尝试使用每台服务器发送
            Exception lastException = null;
            for (EmailProperties.SmtpServer server : servers) {
                try {
                    long serverStart = System.currentTimeMillis();
                    sendWithServer(mimeMessage, server);
                    long elapsed = System.currentTimeMillis() - startTime;

                    // 发送成功，报告服务器健康
                    healthChecker.reportSuccess(server);
                    logger.info("邮件发送成功 - messageId: {}, server: {}, elapsed: {}ms, retries: {}",
                        message.getMessageId(), server.getHost() + ":" + server.getPort(), elapsed, retryCount);

                    return EmailResult.success(message,
                        server.getHost() + ":" + server.getPort(), elapsed, retryCount);

                } catch (Exception e) {
                    lastException = e;
                    healthChecker.reportFailure(server);
                    logger.warn("邮件发送失败 - messageId: {}, server: {}, error: {}",
                        message.getMessageId(), server.getHost() + ":" + server.getPort(), e.getMessage());

                    // 判断是否值得重试
                    if (retryPolicy.isRetryable(e) && retryCount < retryPolicy.getMaxAttempts()) {
                        retryCount++;
                        long delay = retryPolicy.getRetryDelayMillis(retryCount);
                        logger.info("将在 {}ms 后进行第 {} 次重试 - messageId: {}",
                            delay, retryCount, message.getMessageId());
                        Thread.sleep(delay);
                        // 重试前重新构建 MIME 消息（某些邮件实现不支持复用）
                        mimeMessage = buildMimeMessage(message);
                    } else {
                        // 不可重试或重试次数已用尽，跳出循环
                        break;
                    }
                }
            }

            // 所有服务器均失败，进入死信队列
            enterDeadLetter(message, "EMAIL_010",
                "所有服务器均发送失败: " + (lastException != null ? lastException.getMessage() : "未知错误"),
                lastException, retryCount);

            long elapsed = System.currentTimeMillis() - startTime;
            return EmailResult.failure(message, "EMAIL_010",
                "所有服务器均发送失败", lastException, retryCount);

        } catch (EmailException e) {
            enterDeadLetter(message, e.getCode(), e.getMessage(), e, retryCount);
            return EmailResult.failure(message, e.getCode(), e.getMessage(), e, retryCount);
        } catch (Exception e) {
            enterDeadLetter(message, "EMAIL_010", "邮件发送异常: " + e.getMessage(), e, retryCount);
            return EmailResult.failure(message, "EMAIL_010", "邮件发送异常: " + e.getMessage(), e, retryCount);
        }
    }

    /**
     * 使用指定的 SMTP 服务器发送一封 MIME 邮件。
     *
     * @param mimeMessage MIME 邮件对象
     * @param server      SMTP 服务器配置
     * @throws MessagingException 当连接、认证或发送过程中发生错误时抛出
     */
    private void sendWithServer(MimeMessage mimeMessage, EmailProperties.SmtpServer server)
            throws MessagingException {

        Properties props = buildSessionProperties(server);
        Session session = Session.getInstance(props);
        // 可选：开启调试模式查看 SMTP 交互详情
        // session.setDebug(true);

        Transport transport = null;
        try {
            transport = session.getTransport("smtp");
            transport.connect(server.getHost(), server.getPort(),
                server.getUsername(), server.getPassword());
            transport.sendMessage(mimeMessage, mimeMessage.getAllRecipients());
        } finally {
            if (transport != null) {
                try {
                    transport.close();
                } catch (MessagingException ignored) {
                }
            }
        }
    }

    /**
     * 构建 MIME 邮件对象。
     *
     * <p>该方法将 {@link EmailMessage} 转换为标准的 {@link MimeMessage}，处理以下内容：
     * <ol>
     *   <li>发件人、收件人、抄送、密送地址解析</li>
     *   <li>主题编码（防止中文乱码）</li>
     *   <li>HTML/纯文本正文构建</li>
     *   <li>模板渲染（如果指定了模板）</li>
     *   <li>附件添加</li>
     *   <li>自定义邮件头</li>
     *   <li>邮件优先级</li>
     * </ol>
     * </p>
     *
     * @param message 邮件消息实体
     * @return 构建好的 MIME 邮件对象
     * @throws EmailException 当地址格式错误或构建失败时抛出
     */
    private MimeMessage buildMimeMessage(EmailMessage message) {
        try {
            // 创建一个临时的 Session（仅用于构建消息，不用于发送）
            Session session = Session.getInstance(new Properties());
            MimeMessage mimeMessage = new MimeMessage(session);

            // 设置编码
            String encoding = message.getEncoding() != null
                ? message.getEncoding() : properties.getDefaultEncoding();

            // 发件人
            String from = message.getFrom() != null ? message.getFrom() : properties.getDefaultFrom();
            if (from == null || from.isEmpty()) {
                throw new EmailException("EMAIL_004", "发件人地址未设置");
            }
            mimeMessage.setFrom(new InternetAddress(from));

            // 收件人
            for (String to : message.getTo()) {
                mimeMessage.addRecipient(Message.RecipientType.TO, new InternetAddress(to));
            }

            // 抄送
            for (String cc : message.getCc()) {
                mimeMessage.addRecipient(Message.RecipientType.CC, new InternetAddress(cc));
            }

            // 密送
            for (String bcc : message.getBcc()) {
                mimeMessage.addRecipient(Message.RecipientType.BCC, new InternetAddress(bcc));
            }

            // 主题（编码处理）
            mimeMessage.setSubject(message.getSubject(), encoding);

            // 优先级
            mimeMessage.setHeader("X-Priority", String.valueOf(message.getPriority()));

            // 自定义邮件头
            for (Map.Entry<String, String> header : message.getHeaders().entrySet()) {
                mimeMessage.setHeader(header.getKey(), header.getValue());
            }

            // 构建正文内容
            String content = resolveContent(message);

            // 如果有附件，使用 multipart/mixed
            if (message.getAttachments() != null && !message.getAttachments().isEmpty()) {
                Multipart multipart = new MimeMultipart("mixed");

                // 正文部分
                MimeBodyPart textPart = new MimeBodyPart();
                if (message.isHtml()) {
                    textPart.setContent(content, "text/html; charset=" + encoding);
                } else {
                    textPart.setText(content, encoding);
                }
                multipart.addBodyPart(textPart);

                // 附件部分
                for (EmailAttachment attachment : message.getAttachments()) {
                    MimeBodyPart attachmentPart = buildAttachmentPart(attachment, encoding);
                    multipart.addBodyPart(attachmentPart);
                }

                mimeMessage.setContent(multipart);
            } else {
                // 无附件，直接设置内容
                if (message.isHtml()) {
                    mimeMessage.setContent(content, "text/html; charset=" + encoding);
                } else {
                    mimeMessage.setText(content, encoding);
                }
            }

            mimeMessage.saveChanges();
            return mimeMessage;

        } catch (AddressException e) {
            throw new EmailException("EMAIL_004", "邮件地址格式错误: " + e.getMessage(), e)
                .setMessageId(message.getMessageId());
        } catch (MessagingException e) {
            throw new EmailException("EMAIL_010", "构建邮件消息失败: " + e.getMessage(), e)
                .setMessageId(message.getMessageId());
        }
    }

    /**
     * 解析邮件正文内容。
     *
     * <p>优先级：模板 > HTML内容 > 纯文本内容</p>
     *
     * @param message 邮件消息
     * @return 解析后的正文字符串
     */
    private String resolveContent(EmailMessage message) {
        // 如果指定了模板，优先使用模板渲染
        if (message.getTemplate() != null && !message.getTemplate().isEmpty()) {
            return templateEngine.render(message.getTemplate(), message.getTemplateParams());
        }

        // 其次使用 HTML 内容
        if (message.getHtmlContent() != null && !message.getHtmlContent().isEmpty()) {
            return message.getHtmlContent();
        }

        // 最后使用纯文本内容
        if (message.getTextContent() != null) {
            return message.getTextContent();
        }

        // 如果所有内容都为空，返回空字符串
        return "";
    }

    /**
     * 构建附件的 MIME BodyPart。
     *
     * @param attachment 附件实体
     * @param encoding   邮件编码
     * @return MIME BodyPart
     * @throws EmailException 当附件读取失败时抛出
     */
    private MimeBodyPart buildAttachmentPart(EmailAttachment attachment, String encoding) {
        try {
            MimeBodyPart part = new MimeBodyPart();
            DataSource dataSource;

            switch (attachment.getAttachmentType()) {
                case BYTES:
                    if (attachment.getContent() == null) {
                        throw new EmailException("EMAIL_006", "附件字节内容为空: " + attachment.getFileName());
                    }
                    String mimeType = attachment.getContentType() != null
                        ? attachment.getContentType() : "application/octet-stream";
                    dataSource = new ByteArrayDataSource(attachment.getContent(), mimeType);
                    break;

                case FILE:
                    if (attachment.getFilePath() == null) {
                        throw new EmailException("EMAIL_006", "附件文件路径为空: " + attachment.getFileName());
                    }
                    File file = new File(attachment.getFilePath());
                    if (!file.exists()) {
                        throw new EmailException("EMAIL_006", "附件文件不存在: " + attachment.getFilePath());
                    }
                    dataSource = new FileDataSource(file);
                    break;

                case CLASSPATH:
                    if (attachment.getFilePath() == null) {
                        throw new EmailException("EMAIL_006", "附件 classpath 路径为空: " + attachment.getFileName());
                    }
                    ClassPathResource resource = new ClassPathResource(attachment.getFilePath());
                    if (!resource.exists()) {
                        throw new EmailException("EMAIL_006", "附件 classpath 资源不存在: " + attachment.getFilePath());
                    }
                    dataSource = new ByteArrayDataSource(resource.getInputStream(),
                        attachment.getContentType() != null ? attachment.getContentType() : "application/octet-stream");
                    break;

                default:
                    throw new EmailException("EMAIL_006", "未知的附件类型: " + attachment.getAttachmentType());
            }

            part.setDataHandler(new DataHandler(dataSource));
            // 对文件名进行编码，防止中文文件名乱码
            part.setFileName(MimeUtility.encodeText(attachment.getFileName(), encoding, "B"));
            return part;

        } catch (EmailException e) {
            throw e;
        } catch (Exception e) {
            throw new EmailException("EMAIL_006", "附件处理失败: " + attachment.getFileName(), e);
        }
    }

    /**
     * 构建 SMTP 会话属性。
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
     * 将发送最终失败的邮件加入死信队列。
     *
     * @param message      失败的邮件
     * @param errorCode    错误码
     * @param errorMessage 错误描述
     * @param cause        根本原因异常
     * @param retryCount   已重试次数
     */
    private void enterDeadLetter(EmailMessage message, String errorCode,
                                  String errorMessage, Throwable cause, int retryCount) {
        if (!properties.getDeadLetterQueue().isEnabled()) {
            return;
        }

        // 控制死信队列大小，防止内存溢出
        if (deadLetterQueue.size() >= properties.getDeadLetterQueue().getMaxSize()) {
            deadLetterQueue.remove(0); // 移除最早的一条
        }
        deadLetterQueue.add(message);

        if (properties.getDeadLetterQueue().isLogEnabled()) {
            logger.error("邮件进入死信队列 - messageId: {}, errorCode: {}, error: {}, retries: {}",
                message.getMessageId(), errorCode, errorMessage, retryCount, cause);
        }
    }

    /**
     * 获取当前死信队列中的所有邮件（用于监控和补偿重发）。
     *
     * @return 死信邮件列表
     */
    public List<EmailMessage> getDeadLetterQueue() {
        return new ArrayList<>(deadLetterQueue);
    }

    /**
     * 清空死信队列。
     */
    public void clearDeadLetterQueue() {
        deadLetterQueue.clear();
        logger.info("死信队列已清空");
    }

    /**
     * 重新发送死信队列中的所有邮件。
     *
     * @return 重发结果列表
     */
    public List<EmailResult> retryDeadLetters() {
        List<EmailMessage> toRetry = new ArrayList<>(deadLetterQueue);
        deadLetterQueue.clear();
        logger.info("开始重发死信队列中的 {} 封邮件", toRetry.size());
        return sendBatch(toRetry);
    }
}

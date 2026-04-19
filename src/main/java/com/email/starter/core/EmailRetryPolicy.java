package com.email.starter.core;

import com.email.starter.properties.EmailProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 邮件发送重试策略，采用指数退避（Exponential Backoff）算法。
 *
 * <p><strong>核心设计思想：</strong></p>
 * 当 SMTP 服务器因网络抖动、临时过载或维护等原因短暂不可用时，立即重试可能会加剧服务器负担。
 * 指数退避算法通过逐渐增加重试间隔，给服务器留出恢复时间，同时避免所有客户端在同一时刻集中重试造成“重试风暴”。
 *
 * <p><strong>重试间隔计算公式：</strong></p>
 * <pre>
 * delay = min(initialInterval * (multiplier ^ attempt), maxInterval)
 * </pre>
 * 例如，初始间隔 2 秒、倍数 2、最大间隔 60 秒：
 * <ul>
 *   <li>第 1 次重试：等待 2 秒</li>
 *   <li>第 2 次重试：等待 4 秒</li>
 *   <li>第 3 次重试：等待 8 秒</li>
 *   <li>第 N 次重试：最多等待 60 秒</li>
 * </ul>
 *
 * <p><strong>可重试的异常判断：</strong></p>
 * 并非所有异常都适合重试。网络连接类异常（ConnectException、SocketTimeoutException）和
 * 服务端临时不可用异常通常是可重试的；而认证失败（AuthenticationFailedException）、
 * 地址格式错误等则不应重试，因为重试不会改善结果。
 */
@Component
public class EmailRetryPolicy {

    private static final Logger logger = LoggerFactory.getLogger(EmailRetryPolicy.class);

    /** 邮件配置属性 */
    private final EmailProperties properties;

    public EmailRetryPolicy(EmailProperties properties) {
        this.properties = properties;
    }

    /**
     * 计算第 N 次重试前应等待的时间（毫秒）。
     *
     * @param attempt 当前重试次数（从 1 开始）
     * @return 应等待的毫秒数
     */
    public long getRetryDelayMillis(int attempt) {
        EmailProperties.Retry retry = properties.getRetry();
        if (!retry.isEnabled()) {
            return 0;
        }
        // 指数退避计算：初始间隔 * (倍数 ^ (attempt - 1))
        double delay = retry.getInitialInterval().toMillis()
            * Math.pow(retry.getMultiplier(), attempt - 1);
        // 不能超过最大间隔上限
        long result = (long) Math.min(delay, retry.getMaxInterval().toMillis());
        logger.debug("第 {} 次重试，计算退避间隔: {}ms", attempt, result);
        return result;
    }

    /**
     * 判断当前异常是否值得重试。
     *
     * @param throwable 捕获的异常
     * @return true 表示该异常适合重试
     */
    public boolean isRetryable(Throwable throwable) {
        if (throwable == null) {
            return false;
        }
        String message = throwable.getMessage();
        if (message == null) {
            message = "";
        }
        String className = throwable.getClass().getName();

        // 以下异常通常表示临时性问题，适合重试
        if (className.contains("ConnectException")
            || className.contains("SocketTimeoutException")
            || className.contains("SocketException")
            || className.contains("UnknownHostException")
            || message.contains("Connection refused")
            || message.contains("Connection timed out")
            || message.contains("Read timed out")
            || message.contains("Service unavailable")
            || message.contains("Temporary failure")) {
            return true;
        }

        // 以下异常通常表示配置或数据问题，不应重试
        if (className.contains("AuthenticationFailedException")
            || className.contains("SendFailedException")
            || message.contains("550")
            || message.contains("Invalid Address")
            || message.contains("Authentication")
            || message.contains("bad sequence")) {
            logger.warn("异常类型表明不应重试: {}", message);
            return false;
        }

        // 对于其他未明确分类的异常，保守地允许重试一次
        return true;
    }

    /**
     * 获取配置的最大重试次数。
     *
     * @return 最大重试次数
     */
    public int getMaxAttempts() {
        return properties.getRetry().isEnabled() ? properties.getRetry().getMaxAttempts() : 0;
    }
}

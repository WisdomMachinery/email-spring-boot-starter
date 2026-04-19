package com.email.starter.core;

import com.email.starter.model.EmailMessage;

import java.time.LocalDateTime;

/**
 * 邮件发送结果封装类，用于统一返回发送操作的结果状态。
 *
 * <p>无论邮件发送成功还是失败，调用方都会收到一个 EmailResult 实例。
 * 通过检查 {@link #isSuccess()} 可以判断发送是否成功，
 * 通过 {@link #getErrorCode()} 和 {@link #getErrorMessage()} 可以获取失败详情，
 * 通过 {@link #getSmtpServer()} 可以确认邮件实际通过哪台服务器发出。</p>
 *
 * <p>在批量发送场景中，每个邮件都会对应一个独立的 EmailResult，
 * 调用方可以通过遍历结果列表来了解每封邮件的发送情况。</p>
 */
public class EmailResult {

    /** 发送是否成功 */
    private boolean success;

    /** 关联的邮件消息对象 */
    private EmailMessage emailMessage;

    /** 邮件实际通过哪台 SMTP 服务器发送 */
    private String smtpServer;

    /** 发送完成时间 */
    private LocalDateTime sendTime;

    /** 发送耗时（毫秒） */
    private long elapsedMillis;

    /** 异常码。发送成功时为 null */
    private String errorCode;

    /** 异常描述信息。发送成功时为 null */
    private String errorMessage;

    /** 导致发送失败的根本原因异常。发送成功时为 null */
    private Throwable cause;

    /** 重试次数。如果一次成功则为 0 */
    private int retryCount;

    // ==================== 工厂方法 ====================

    /**
     * 构造发送成功的结果。
     *
     * @param message    邮件消息
     * @param smtpServer 使用的SMTP服务器
     * @param elapsed    发送耗时（毫秒）
     * @param retryCount 重试次数
     * @return 成功结果实例
     */
    public static EmailResult success(EmailMessage message, String smtpServer, long elapsed, int retryCount) {
        EmailResult result = new EmailResult();
        result.success = true;
        result.emailMessage = message;
        result.smtpServer = smtpServer;
        result.sendTime = LocalDateTime.now();
        result.elapsedMillis = elapsed;
        result.retryCount = retryCount;
        return result;
    }

    /**
     * 构造发送失败的结果。
     *
     * @param message      邮件消息
     * @param errorCode    错误码
     * @param errorMessage 错误描述
     * @param cause        根本原因异常
     * @param retryCount   已重试次数
     * @return 失败结果实例
     */
    public static EmailResult failure(EmailMessage message, String errorCode, String errorMessage, Throwable cause, int retryCount) {
        EmailResult result = new EmailResult();
        result.success = false;
        result.emailMessage = message;
        result.errorCode = errorCode;
        result.errorMessage = errorMessage;
        result.cause = cause;
        result.sendTime = LocalDateTime.now();
        result.retryCount = retryCount;
        return result;
    }

    // ==================== Getter / Setter ====================

    public boolean isSuccess() { return success; }
    public void setSuccess(boolean success) { this.success = success; }

    public EmailMessage getEmailMessage() { return emailMessage; }
    public void setEmailMessage(EmailMessage emailMessage) { this.emailMessage = emailMessage; }

    public String getSmtpServer() { return smtpServer; }
    public void setSmtpServer(String smtpServer) { this.smtpServer = smtpServer; }

    public LocalDateTime getSendTime() { return sendTime; }
    public void setSendTime(LocalDateTime sendTime) { this.sendTime = sendTime; }

    public long getElapsedMillis() { return elapsedMillis; }
    public void setElapsedMillis(long elapsedMillis) { this.elapsedMillis = elapsedMillis; }

    public String getErrorCode() { return errorCode; }
    public void setErrorCode(String errorCode) { this.errorCode = errorCode; }

    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    public Throwable getCause() { return cause; }
    public void setCause(Throwable cause) { this.cause = cause; }

    public int getRetryCount() { return retryCount; }
    public void setRetryCount(int retryCount) { this.retryCount = retryCount; }

    @Override
    public String toString() {
        if (success) {
            return "EmailResult{success=true, messageId=" + emailMessage.getMessageId()
                + ", smtpServer=" + smtpServer + ", elapsed=" + elapsedMillis + "ms, retries=" + retryCount + "}";
        } else {
            return "EmailResult{success=false, messageId=" + (emailMessage != null ? emailMessage.getMessageId() : "null")
                + ", errorCode=" + errorCode + ", errorMessage=" + errorMessage + ", retries=" + retryCount + "}";
        }
    }
}

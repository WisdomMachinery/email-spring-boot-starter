package com.email.starter.exception;

/**
 * 邮件发送模块的统一异常类。
 *
 * <p>所有邮件发送过程中发生的异常（SMTP连接失败、认证失败、模板渲染失败、
 * 地址格式错误等）都会封装为此异常抛出。通过该异常可以获取详细的错误信息、
 * 导致异常的根本原因（cause）以及发生异常时的上下文信息（如邮件ID、目标服务器等）。</p>
 *
 * <p>异常码设计（code字段）：</p>
 * <ul>
 *   <li>EMAIL_001 - 模块未启用</li>
 *   <li>EMAIL_002 - SMTP连接失败</li>
 *   <li>EMAIL_003 - SMTP认证失败</li>
 *   <li>EMAIL_004 - 邮件地址格式错误</li>
 *   <li>EMAIL_005 - 模板渲染失败</li>
 *   <li>EMAIL_006 - 附件读取失败</li>
 *   <li>EMAIL_007 - 发送超时</li>
 *   <li>EMAIL_008 - 所有服务器均不可用</li>
 *   <li>EMAIL_009 - 线程池拒绝执行</li>
 *   <li>EMAIL_010 - 未知错误</li>
 * </ul>
 */
public class EmailException extends RuntimeException {

    /** 异常码，用于程序化处理和日志分类 */
    private final String code;

    /** 发生异常时关联的邮件ID，便于追踪 */
    private String messageId;

    /** 发生异常时正在使用的SMTP服务器 */
    private String smtpServer;

    /**
     * 构造方法。
     *
     * @param code    异常码
     * @param message 异常描述信息
     */
    public EmailException(String code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * 构造方法，包含根本原因。
     *
     * @param code    异常码
     * @param message 异常描述信息
     * @param cause   导致此异常的根本原因
     */
    public EmailException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String getCode() { return code; }

    public String getMessageId() { return messageId; }
    public EmailException setMessageId(String messageId) {
        this.messageId = messageId;
        return this;
    }

    public String getSmtpServer() { return smtpServer; }
    public EmailException setSmtpServer(String smtpServer) {
        this.smtpServer = smtpServer;
        return this;
    }

    @Override
    public String toString() {
        return "EmailException{" +
            "code='" + code + '\'' +
            ", messageId='" + messageId + '\'' +
            ", smtpServer='" + smtpServer + '\'' +
            ", message='" + getMessage() + '\'' +
            '}';
    }
}

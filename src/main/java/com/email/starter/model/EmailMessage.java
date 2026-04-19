package com.email.starter.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 邮件消息实体类，封装了一封邮件的所有信息。
 *
 * <p>这是整个邮件系统的核心数据载体，包含了收件人、主题、正文、附件、抄送/密送、
 * 模板参数等所有邮件相关的属性。开发者通过构建此对象来定义要发送的邮件内容。</p>
 *
 * <p>使用示例：</p>
 * <pre>
 * EmailMessage message = EmailMessage.builder()
 *     .to("user@example.com")
 *     .subject("欢迎使用")
 *     .template("welcome")
 *     .templateParam("username", "张三")
 *     .build();
 * </pre>
 */
public class EmailMessage {

    /** 邮件唯一标识，由系统自动生成，用于追踪和日志记录 */
    private String messageId;

    /** 发件人地址。如果未设置，将使用配置中的 default-from */
    private String from;

    /** 主收件人地址列表 */
    private List<String> to = new ArrayList<>();

    /** 抄送（CC）地址列表 */
    private List<String> cc = new ArrayList<>();

    /** 密送（BCC）地址列表 */
    private List<String> bcc = new ArrayList<>();

    /** 邮件主题 */
    private String subject;

    /** 纯文本正文内容。如果同时设置了 template，则 template 优先 */
    private String textContent;

    /** HTML 正文内容。如果同时设置了 template，则 template 优先 */
    private String htmlContent;

    /** 模板名称（不含后缀）。系统会根据配置的后缀自动查找模板文件 */
    private String template;

    /** 模板参数映射表。模板中通过 ${key} 或 Freemarker 语法引用这些参数 */
    private Map<String, Object> templateParams = new HashMap<>();

    /** 附件列表 */
    private List<EmailAttachment> attachments = new ArrayList<>();

    /** 是否使用 HTML 格式发送。为 true 时按 HTML 邮件处理，false 时按纯文本处理 */
    private boolean html = true;

    /** 邮件编码，默认从配置中读取 */
    private String encoding;

    /** 计划发送时间。如果设置了此字段，邮件将被加入定时队列，在指定时间发送 */
    private LocalDateTime scheduledTime;

    /** 邮件优先级，1-5，1为最高优先级，3为普通，5为最低 */
    private int priority = 3;

    /** 自定义邮件头，用于扩展邮件属性 */
    private Map<String, String> headers = new HashMap<>();

    /** 创建时间 */
    private LocalDateTime createTime = LocalDateTime.now();

    // ==================== 构造方法与 Builder ====================

    public EmailMessage() {
        this.messageId = java.util.UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 获取 Builder 实例，用于链式构建 EmailMessage。
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * 邮件消息的 Builder 模式实现类。
     * 通过链式调用设置各个属性，最后调用 build() 生成 EmailMessage 实例。
     */
    public static class Builder {
        private final EmailMessage message = new EmailMessage();

        public Builder from(String from) { message.setFrom(from); return this; }
        public Builder to(String... to) { for (String t : to) message.getTo().add(t); return this; }
        public Builder to(List<String> to) { message.getTo().addAll(to); return this; }
        public Builder cc(String... cc) { for (String c : cc) message.getCc().add(c); return this; }
        public Builder bcc(String... bcc) { for (String b : bcc) message.getBcc().add(b); return this; }
        public Builder subject(String subject) { message.setSubject(subject); return this; }
        public Builder textContent(String text) { message.setTextContent(text); return this; }
        public Builder htmlContent(String html) { message.setHtmlContent(html); return this; }
        public Builder template(String template) { message.setTemplate(template); return this; }
        public Builder templateParam(String key, Object value) { message.getTemplateParams().put(key, value); return this; }
        public Builder templateParams(Map<String, Object> params) { message.getTemplateParams().putAll(params); return this; }
        public Builder attachment(EmailAttachment att) { message.getAttachments().add(att); return this; }
        public Builder attachments(List<EmailAttachment> atts) { message.getAttachments().addAll(atts); return this; }
        public Builder html(boolean html) { message.setHtml(html); return this; }
        public Builder encoding(String encoding) { message.setEncoding(encoding); return this; }
        public Builder scheduledTime(LocalDateTime time) { message.setScheduledTime(time); return this; }
        public Builder priority(int priority) { message.setPriority(priority); return this; }
        public Builder header(String key, String value) { message.getHeaders().put(key, value); return this; }

        public EmailMessage build() { return message; }
    }

    // ==================== Getter / Setter ====================

    public String getMessageId() { return messageId; }
    public void setMessageId(String messageId) { this.messageId = messageId; }

    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }

    public List<String> getTo() { return to; }
    public void setTo(List<String> to) { this.to = to; }

    public List<String> getCc() { return cc; }
    public void setCc(List<String> cc) { this.cc = cc; }

    public List<String> getBcc() { return bcc; }
    public void setBcc(List<String> bcc) { this.bcc = bcc; }

    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }

    public String getTextContent() { return textContent; }
    public void setTextContent(String textContent) { this.textContent = textContent; }

    public String getHtmlContent() { return htmlContent; }
    public void setHtmlContent(String htmlContent) { this.htmlContent = htmlContent; }

    public String getTemplate() { return template; }
    public void setTemplate(String template) { this.template = template; }

    public Map<String, Object> getTemplateParams() { return templateParams; }
    public void setTemplateParams(Map<String, Object> templateParams) { this.templateParams = templateParams; }

    public List<EmailAttachment> getAttachments() { return attachments; }
    public void setAttachments(List<EmailAttachment> attachments) { this.attachments = attachments; }

    public boolean isHtml() { return html; }
    public void setHtml(boolean html) { this.html = html; }

    public String getEncoding() { return encoding; }
    public void setEncoding(String encoding) { this.encoding = encoding; }

    public LocalDateTime getScheduledTime() { return scheduledTime; }
    public void setScheduledTime(LocalDateTime scheduledTime) { this.scheduledTime = scheduledTime; }

    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }

    public Map<String, String> getHeaders() { return headers; }
    public void setHeaders(Map<String, String> headers) { this.headers = headers; }

    public LocalDateTime getCreateTime() { return createTime; }
    public void setCreateTime(LocalDateTime createTime) { this.createTime = createTime; }
}

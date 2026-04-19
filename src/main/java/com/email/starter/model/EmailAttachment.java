package com.email.starter.model;

/**
 * 邮件附件实体类，封装了发送邮件时所需的附件信息。
 *
 * <p>支持通过文件路径、字节数组或输入流三种方式指定附件内容。
 * 在实际发送时，{@link com.email.starter.core.EmailSender} 会根据 attachmentType
 * 选择对应的加载方式，将附件添加到 {@link jakarta.mail.internet.MimeMessage} 中。</p>
 *
 * <p>使用示例（文件路径方式）：</p>
 * <pre>
 * EmailAttachment attachment = EmailAttachment.ofFile("/path/to/report.pdf", "report.pdf");
 * </pre>
 */
public class EmailAttachment {

    /**
     * 附件在邮件中显示的文件名。
     * 收件人看到的附件名称即为此值，可以不同于原始文件名。
     */
    private String fileName;

    /**
     * 附件的内容类型（MIME Type）。
     * 例如：application/pdf、image/png、text/plain 等。
     * 如果未指定，系统会尝试根据文件扩展名自动推断。
     */
    private String contentType;

    /**
     * 附件的数据内容（字节数组形式）。
     * 适用于附件数据已在内存中的场景，如动态生成的报表、图片等。
     */
    private byte[] content;

    /**
     * 附件的本地文件路径。
     * 适用于发送本地磁盘上的文件，发送时由系统读取文件内容。
     */
    private String filePath;

    /**
     * 附件类型枚举，决定系统如何加载附件内容。
     */
    private AttachmentType attachmentType;

    /**
     * 附件类型枚举。
     */
    public enum AttachmentType {
        /** 通过字节数组提供附件内容 */
        BYTES,
        /** 通过本地文件路径提供附件内容 */
        FILE,
        /** 通过 classpath 资源路径提供附件内容 */
        CLASSPATH
    }

    // ==================== 构造方法与工厂方法 ====================

    public EmailAttachment() {}

    /**
     * 通过字节数组创建附件。
     *
     * @param fileName 附件显示名称
     * @param content  附件字节内容
     * @return 附件实体
     */
    public static EmailAttachment ofBytes(String fileName, byte[] content) {
        EmailAttachment att = new EmailAttachment();
        att.fileName = fileName;
        att.content = content;
        att.attachmentType = AttachmentType.BYTES;
        return att;
    }

    /**
     * 通过本地文件路径创建附件。
     *
     * @param filePath 本地文件的绝对路径或相对路径
     * @param fileName 附件在邮件中的显示名称
     * @return 附件实体
     */
    public static EmailAttachment ofFile(String filePath, String fileName) {
        EmailAttachment att = new EmailAttachment();
        att.filePath = filePath;
        att.fileName = fileName;
        att.attachmentType = AttachmentType.FILE;
        return att;
    }

    /**
     * 通过 classpath 资源路径创建附件。
     *
     * @param resourcePath classpath 中的资源路径，如 "templates/attachment.pdf"
     * @param fileName     附件在邮件中的显示名称
     * @return 附件实体
     */
    public static EmailAttachment ofClasspath(String resourcePath, String fileName) {
        EmailAttachment att = new EmailAttachment();
        att.filePath = resourcePath;
        att.fileName = fileName;
        att.attachmentType = AttachmentType.CLASSPATH;
        return att;
    }

    // ==================== Getter / Setter ====================

    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }

    public byte[] getContent() { return content; }
    public void setContent(byte[] content) { this.content = content; }

    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }

    public AttachmentType getAttachmentType() { return attachmentType; }
    public void setAttachmentType(AttachmentType attachmentType) { this.attachmentType = attachmentType; }
}

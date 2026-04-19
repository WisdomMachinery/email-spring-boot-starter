# Email Spring Boot Starter - 邮件发送 Starter

## 一、项目概述

**Email Spring Boot Starter** 是一个面向企业级应用的邮件发送自动配置 Starter，基于 Jakarta Mail（原 JavaMail）和 Freemarker 模板引擎构建。它在 Spring Boot 的 `spring-boot-starter-mail` 基础上进行了大幅增强，提供了一站式的邮件发送解决方案。

### 1.1 核心特性

| 特性 | 说明 |
|---|---|
| **同步/异步发送** | 支持调用线程同步发送，也支持提交到独立线程池异步发送 |
| **定时发送** | 支持设置计划发送时间，精确到秒级调度 |
| **批量发送** | 支持一次提交多封邮件，自动并发处理 |
| **模板引擎** | 基于 Freemarker 的模板渲染，支持文件模板和内联模板 |
| **高可用架构** | 主备 SMTP 服务器 + 健康检查 + 故障自动切换 |
| **指数退避重试** | 对网络抖动类异常自动重试，避免重试风暴 |
| **死信队列** | 多次重试后仍失败的邮件进入死信队列，支持补偿重发 |
| **多种附件来源** | 支持字节数组、本地文件、classpath 资源三种附件形式 |
| **详细异常体系** | 统一异常码，包含邮件ID和SMTP服务器信息，便于排查 |
| **线程池隔离** | 独立的邮件发送线程池，与 Spring @Async 线程池隔离 |
| **监控能力** | 暴露 Actuator 端点（可选），实时查看线程池、队列、服务器健康状态 |

---

## 二、快速开始

### 2.1 引入依赖

```xml
<dependency>
    <groupId>com.email.starter</groupId>
    <artifactId>email-spring-boot-starter</artifactId>
    <version>1.0.0</version>
</dependency>
```

### 2.2 配置 SMTP

在 `application.yml` 中添加：

```yaml
email:
  starter:
    enabled: true
    default-from: no-reply@yourcompany.com
    primary:
      host: smtp.qq.com
      port: 587
      username: your-email@qq.com
      password: your-auth-code      # QQ邮箱需要使用授权码，非登录密码
      starttls: true
      ssl: false
```

### 2.3 发送第一封邮件

```java
@Service
public class UserService {

    @Autowired
    private EmailSender emailSender;

    public void sendWelcomeEmail(String userEmail, String username) {
        EmailMessage message = EmailMessage.builder()
            .to(userEmail)
            .subject("欢迎注册")
            .htmlContent("<h1>您好，" + username + "！</h1><p>欢迎加入我们的平台。</p>")
            .build();

        EmailResult result = emailSender.send(message);
        if (result.isSuccess()) {
            System.out.println("发送成功！耗时：" + result.getElapsedMillis() + "ms");
        } else {
            System.err.println("发送失败：" + result.getErrorMessage());
        }
    }
}
```

---

## 三、配置项详解

### 3.1 全局配置

| 属性 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `email.starter.enabled` | boolean | true | 模块总开关 |
| `email.starter.default-from` | String | null | 默认发件人地址 |
| `email.starter.default-encoding` | String | UTF-8 | 邮件编码 |

### 3.2 SMTP 服务器配置

#### primary（主服务器）

| 属性 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `host` | String | null | SMTP 服务器主机 |
| `port` | int | 587 | SMTP 端口（25/465/587/994 等） |
| `username` | String | null | 登录用户名 |
| `password` | String | null | 登录密码或授权码 |
| `starttls` | boolean | true | 是否启用 STARTTLS（端口587通常需要） |
| `ssl` | boolean | false | 是否启用 SSL（端口465需要） |
| `connection-timeout` | Duration | 10s | 连接超时 |
| `send-timeout` | Duration | 30s | 发送超时 |
| `weight` | int | 1 | 权重（用于负载均衡） |
| `props` | Map | {} | 额外的 Jakarta Mail 属性 |

#### fallback（备用服务器列表）

```yaml
email:
  starter:
    fallback:
      - host: smtp.163.com
        port: 465
        username: backup@163.com
        password: xxxxxx
        ssl: true
      - host: smtp.gmail.com
        port: 587
        username: backup@gmail.com
        password: xxxxxx
        starttls: true
```

### 3.3 常见邮箱配置参考

**QQ 邮箱**：
```yaml
host: smtp.qq.com
port: 587
starttls: true
ssl: false
# 密码处填写 QQ 邮箱的 16 位授权码，非 QQ 登录密码
```

**163 邮箱**：
```yaml
host: smtp.163.com
port: 465
starttls: false
ssl: true
# 密码处填写 163 邮箱的授权码
```

**Gmail**：
```yaml
host: smtp.gmail.com
port: 587
starttls: true
ssl: false
# 需要开启 "Less secure app access" 或使用应用专用密码
```

**Outlook / Hotmail**：
```yaml
host: smtp-mail.outlook.com
port: 587
starttls: true
ssl: false
```

**企业邮箱（腾讯企业邮）**：
```yaml
host: smtp.exmail.qq.com
port: 465
starttls: false
ssl: true
```

### 3.4 线程池配置

```yaml
email:
  starter:
    thread-pool:
      core-size: 4          # 核心线程数
      max-size: 16          # 最大线程数
      keep-alive: 60s       # 非核心线程空闲存活时间
      queue-capacity: 1000  # 任务队列容量
      async: true           # 是否启用异步发送模式
```

### 3.5 重试策略配置

```yaml
email:
  starter:
    retry:
      enabled: true
      max-attempts: 3           # 最大重试次数
      initial-interval: 2s      # 首次重试等待间隔
      multiplier: 2.0           # 退避倍数
      max-interval: 60s         # 最大重试间隔上限
```

### 3.6 健康检查配置

```yaml
email:
  starter:
    health-check:
      enabled: true
      interval: 30s   # 检查间隔
      timeout: 5s     # 单次探测超时
```

### 3.7 模板配置

```yaml
email:
  starter:
    template:
      location: "classpath:/templates/email/"  # 模板存放路径
      suffix: ".ftl"                           # 模板文件后缀
      cache: true                              # 是否缓存模板
```

---

## 四、功能使用详解

### 4.1 发送纯文本邮件

```java
EmailMessage message = EmailMessage.builder()
    .to("user@example.com")
    .subject("纯文本邮件测试")
    .textContent("这是一封纯文本邮件，不含 HTML 标签。")
    .html(false)  // 明确指定为纯文本
    .build();

EmailResult result = emailSender.send(message);
```

### 4.2 发送 HTML 邮件

```java
EmailMessage message = EmailMessage.builder()
    .to("user@example.com")
    .subject("HTML 邮件测试")
    .htmlContent("<h1 style='color:blue'>您好！</h1><p>这是一封 <b>HTML</b> 邮件。</p>")
    .html(true)  // 默认就是 true，可省略
    .build();

emailSender.send(message);
```

### 4.3 使用模板发送邮件

**Step 1**：在 `src/main/resources/templates/email/` 下创建模板文件 `welcome.ftl`：

```html
<!DOCTYPE html>
<html>
<head>
    <meta charset="UTF-8">
    <title>欢迎</title>
</head>
<body>
    <h1>您好，${username}！</h1>
    <p>欢迎加入 ${companyName}。</p>
    <#if vip>
    <p style="color:gold">作为 VIP 用户，您享有专属客服通道。</p>
    </#if>
    <p>您的验证码是：<strong>${code}</strong>，有效期 ${expireMinutes} 分钟。</p>
</body>
</html>
```

**Step 2**：代码中使用模板：

```java
EmailMessage message = EmailMessage.builder()
    .to("user@example.com")
    .subject("欢迎注册")
    .template("welcome")  // 模板名称（不含后缀）
    .templateParam("username", "张三")
    .templateParam("companyName", "XX科技")
    .templateParam("vip", true)
    .templateParam("code", "123456")
    .templateParam("expireMinutes", 30)
    .build();

EmailResult result = emailSender.send(message);
```

### 4.4 内联模板（动态模板）

适用于模板内容存储在数据库或从外部服务获取的场景：

```java
String templateContent = loadTemplateFromDatabase(templateId);
String html = emailTemplateEngine.renderInline(templateContent, params);

EmailMessage message = EmailMessage.builder()
    .to("user@example.com")
    .subject("动态模板邮件")
    .htmlContent(html)
    .build();

emailSender.send(message);
```

### 4.5 发送带附件的邮件

**方式一：字节数组附件（适合动态生成）**

```java
byte[] pdfBytes = generateReportPdf();
EmailAttachment attachment = EmailAttachment.ofBytes("月度报表.pdf", pdfBytes);
attachment.setContentType("application/pdf");

EmailMessage message = EmailMessage.builder()
    .to("manager@example.com")
    .subject("月度报表")
    .htmlContent("<p>请查收附件中的月度报表。</p>")
    .attachment(attachment)
    .build();

emailSender.send(message);
```

**方式二：本地文件附件**

```java
EmailAttachment attachment = EmailAttachment.ofFile(
    "/data/reports/2024-04.pdf",  // 本地文件路径
    "月度报表.pdf"                   // 邮件中显示的文件名
);

EmailMessage message = EmailMessage.builder()
    .to("manager@example.com")
    .subject("月度报表")
    .htmlContent("<p>请查收附件。</p>")
    .attachment(attachment)
    .build();
```

**方式三：Classpath 资源附件**

```java
EmailAttachment attachment = EmailAttachment.ofClasspath(
    "templates/attachment/logo.png",  // classpath 路径
    "公司Logo.png"
);
attachment.setContentType("image/png");

EmailMessage message = EmailMessage.builder()
    .to("partner@example.com")
    .subject("合作协议")
    .htmlContent("<p>请查收附件。</p>")
    .attachment(attachment)
    .build();
```

**多个附件**：

```java
EmailMessage message = EmailMessage.builder()
    .to("user@example.com")
    .subject("多附件测试")
    .htmlContent("<p>附件1：报表，附件2：图片</p>")
    .attachment(EmailAttachment.ofFile("/data/report.pdf", "报表.pdf"))
    .attachment(EmailAttachment.ofClasspath("static/image.png", "示意图.png"))
    .build();
```

### 4.6 抄送（CC）和密送（BCC）

```java
EmailMessage message = EmailMessage.builder()
    .to("primary@example.com")
    .cc("cc1@example.com", "cc2@example.com")      // 抄送
    .bcc("secret@example.com")                      // 密送
    .subject("会议通知")
    .htmlContent("<p>本周五下午3点开会。</p>")
    .build();
```

### 4.7 定时发送邮件

```java
EmailMessage message = EmailMessage.builder()
    .to("user@example.com")
    .subject("生日祝福")
    .template("birthday")
    .templateParam("username", "张三")
    .scheduledTime(LocalDateTime.now().plusHours(2))  // 2小时后发送
    .build();

EmailResult result = emailSender.send(message);
// result 会返回 SCHEDULED 状态，表示已加入定时队列
```

**取消定时邮件**：

```java
// schedule() 方法返回 taskId
String taskId = taskScheduler.schedule(message);

// 取消该定时任务
boolean cancelled = taskScheduler.cancel(taskId);
```

### 4.8 异步发送邮件

```java
// 方式一：提交到线程池，立即返回占位结果
EmailResult result = emailSender.send(message);
// result.isSuccess() 为 true，但 smtpServer 为 "ASYNC_QUEUED"

// 方式二：返回 Future，后续可获取实际结果
Future<EmailResult> future = emailSender.sendAsync(message);
EmailResult result = future.get();  // 阻塞等待结果

// 方式三：返回 CompletableFuture，支持链式操作
CompletableFuture<EmailResult> cf = emailSender.sendFuture(message);
cf.thenAccept(result -> {
    if (result.isSuccess()) {
        log.info("异步发送成功：{}ms", result.getElapsedMillis());
    }
});
```

### 4.9 批量发送邮件

```java
List<EmailMessage> messages = new ArrayList<>();
for (User user : users) {
    messages.add(EmailMessage.builder()
        .to(user.getEmail())
        .subject("系统通知")
        .template("notification")
        .templateParam("username", user.getName())
        .build());
}

// 同步批量发送（异步模式下内部并发执行）
List<EmailResult> results = emailSender.sendBatch(messages);

// 统计结果
long successCount = results.stream().filter(EmailResult::isSuccess).count();
long failCount = results.size() - successCount;
System.out.println("成功：" + successCount + "，失败：" + failCount);

// 异步批量发送
Future<List<EmailResult>> future = emailSender.sendBatchAsync(messages);
List<EmailResult> results = future.get();
```

### 4.10 自定义邮件头和优先级

```java
EmailMessage message = EmailMessage.builder()
    .to("user@example.com")
    .subject("紧急通知")
    .htmlContent("<p>系统将于今晚维护。</p>")
    .priority(1)  // 1=最高优先级，3=普通，5=最低
    .header("X-Custom-Header", "custom-value")
    .header("X-Campaign-ID", "spring-sale-2024")
    .build();
```

---

## 五、高可用架构详解

### 5.1 主备故障转移

本 Starter 采用 **主备 + 故障自动转移** 的高可用架构：

```
          ┌─────────────────┐
          │   EmailSender   │
          └────────┬────────┘
                   │
     ┌─────────────┼─────────────┐
     │             │             │
     ▼             ▼             ▼
┌─────────┐  ┌─────────┐  ┌─────────┐
│ Primary │  │Fallback1│  │Fallback2│
│(主服务器)│  │(备用1)  │  │(备用2)  │
└────┬────┘  └────┬────┘  └────┬────┘
     │            │            │
   UP/DOWN      UP/DOWN      UP/DOWN
     │            │            │
     └────────────┴────────────┘
                  │
          ┌───────┴───────┐
          │ EmailHealth   │
          │   Checker     │
          └───────────────┘
```

**工作流程**：
1. 每次发送前，通过 `EmailHealthChecker` 获取当前 UP 状态的服务器列表。
2. 优先尝试主服务器（primary）。
3. 主服务器失败时，自动按顺序尝试备用服务器（fallback list）。
4. 所有服务器都失败时，邮件进入死信队列。
5. 健康检查线程定期探测 DOWN 状态的服务器，一旦恢复即重新标记为 UP。

### 5.2 指数退避重试

当某台服务器因临时原因（网络抖动、短暂过载）发送失败时，系统不会立即换下一台服务器，而是先等待一段退避时间后重试：

| 重试次数 | 等待间隔 | 说明 |
|---|---|---|
| 第 1 次 | 2 秒 | initial-interval |
| 第 2 次 | 4 秒 | 2s × 2 |
| 第 3 次 | 8 秒 | 4s × 2 |
| 第 N 次 | min(2^N, max-interval) | 不超过上限 |

**不可重试的异常**（直接跳过，不重试）：
- 认证失败（AuthenticationFailedException）
- 邮件地址格式错误
- SMTP 返回 550 等永久性错误

### 5.3 死信队列（DLQ）

多次重试后仍失败的邮件会被存入死信队列：

```java
// 查看死信队列
List<EmailMessage> deadLetters = emailSender.getDeadLetterQueue();
System.out.println("死信数量：" + deadLetters.size());

// 手动重发死信
List<EmailResult> results = emailSender.retryDeadLetters();

// 清空死信队列
emailSender.clearDeadLetterQueue();
```

**死信队列特点**：
- 内存级存储（重启后丢失），容量可配置（默认 10000 条）。
- 满时自动移除最早的邮件（FIFO）。
- 每条死信都会记录 ERROR 级别日志，便于事后排查。

---

## 六、异常处理与排查

### 6.1 异常码体系

| 异常码 | 含义 | 建议处理 |
|---|---|---|
| EMAIL_001 | 模块未启用 | 检查 `email.starter.enabled` 配置 |
| EMAIL_002 | SMTP 连接失败 | 检查网络、防火墙、服务器地址和端口 |
| EMAIL_003 | SMTP 认证失败 | 检查用户名和密码/授权码是否正确 |
| EMAIL_004 | 邮件地址格式错误 | 检查收件人地址格式 |
| EMAIL_005 | 模板渲染失败 | 检查模板文件是否存在、语法是否正确 |
| EMAIL_006 | 附件读取失败 | 检查附件路径、文件是否存在、权限 |
| EMAIL_007 | 发送超时 | 增大 send-timeout 配置，检查网络延迟 |
| EMAIL_008 | 所有服务器均不可用 | 检查所有 SMTP 服务器的网络和配置 |
| EMAIL_009 | 线程池拒绝执行 | 增大线程池队列容量或最大线程数 |
| EMAIL_010 | 未知错误 | 查看详细异常堆栈和日志 |

### 6.2 排查示例

```java
try {
    EmailResult result = emailSender.send(message);
    if (!result.isSuccess()) {
        System.err.println("发送失败码：" + result.getErrorCode());
        System.err.println("错误信息：" + result.getErrorMessage());
        if (result.getCause() != null) {
            result.getCause().printStackTrace();
        }
    }
} catch (EmailException e) {
    System.err.println("异常码：" + e.getCode());
    System.err.println("邮件ID：" + e.getMessageId());
    System.err.println("SMTP服务器：" + e.getSmtpServer());
    e.printStackTrace();
}
```

---

## 七、注意事项

### 7.1 授权码 vs 登录密码

大多数国内邮箱（QQ邮箱、163邮箱、126邮箱）出于安全考虑，**不再支持直接使用登录密码通过 SMTP 发送邮件**。你需要：

1. 登录邮箱网页版
2. 进入「设置」→「账户」→「POP3/IMAP/SMTP服务」
3. 开启 SMTP 服务，获取 **16位授权码**
4. 在配置文件的 `password` 字段填入授权码而非登录密码

### 7.2 防火墙与端口

确保服务器能够访问目标 SMTP 服务器的端口：
- 端口 25：通常被云服务商（阿里云、腾讯云）封锁，建议避免使用
- 端口 587：STARTTLS，推荐
- 端口 465：SSL/TLS

### 7.3 邮件被拦截或进入垃圾箱

即使发送成功，邮件也可能被收件方的邮件系统拦截或标记为垃圾邮件。建议：
- 配置 SPF、DKIM、DMARC 等邮件认证记录
- 使用企业邮箱而非个人免费邮箱发送商业邮件
- 控制发送频率，避免短时间内大量发送相似内容
- 提供清晰的退订链接

### 7.4 异步模式的注意事项

异步模式下，`emailSender.send()` 返回的结果中 `smtpServer` 字段为 `"ASYNC_QUEUED"`，
表示邮件已提交到线程池，但尚未实际发送。如果需要确认发送结果，应使用 `sendAsync()` 或 `sendFuture()`。

### 7.5 定时邮件的精度

定时邮件的调度精度为秒级。调度线程每秒扫描一次队列，因此实际发送时间可能与计划时间有 0~1 秒的偏差。
如果服务器在计划时间点高负载，队列中的邮件可能需要等待前面的任务完成后才能发送。

---

## 八、版本与兼容性

- **Java 版本**：17+
- **Spring Boot 版本**：3.2.0+
- **Jakarta Mail 版本**：2.x（Spring Boot 3.x 默认）
- **Freemarker 版本**：2.3.32+

---

## 九、完整配置示例

```yaml
email:
  starter:
    enabled: true
    default-from: noreply@yourcompany.com
    default-encoding: UTF-8

    primary:
      host: smtp.exmail.qq.com
      port: 465
      username: noreply@yourcompany.com
      password: ${EMAIL_PASSWORD}
      starttls: false
      ssl: true
      connection-timeout: 10s
      send-timeout: 30s

    fallback:
      - host: smtp.163.com
        port: 465
        username: backup@163.com
        password: ${BACKUP_EMAIL_PASSWORD}
        ssl: true

    thread-pool:
      core-size: 8
      max-size: 32
      keep-alive: 120s
      queue-capacity: 5000
      async: true

    retry:
      enabled: true
      max-attempts: 3
      initial-interval: 2s
      multiplier: 2.0
      max-interval: 60s

    scheduler:
      pool-size: 2

    health-check:
      enabled: true
      interval: 30s
      timeout: 5s

    template:
      location: "classpath:/templates/email/"
      suffix: ".ftl"
      cache: true

    dead-letter-queue:
      enabled: true
      max-size: 10000
      log-enabled: true
```

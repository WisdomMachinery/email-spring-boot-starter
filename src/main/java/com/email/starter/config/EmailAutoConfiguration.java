package com.email.starter.config;

import com.email.starter.core.*;
import com.email.starter.properties.EmailProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;

/**
 * 邮件发送模块的自动配置类。
 *
 * <p><strong>自动装配条件：</strong></p>
 * <ul>
 *   <li>{@code @ConditionalOnClass(jakarta.mail.Session.class)} - 类路径中存在 Jakarta Mail API</li>
 *   <li>{@code @ConditionalOnProperty(prefix = "email.starter", name = "enabled", matchIfMissing = true)} - 配置中未显式禁用</li>
 * </ul>
 *
 * <p>按照 Spring Boot Starter 的规范，本类通过 {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}
 * 注册到自动装配机制中。用户只需在 {@code pom.xml} 引入依赖并配置 SMTP 参数即可使用。</p>
 */
@AutoConfiguration
@ConditionalOnClass(jakarta.mail.Session.class)
@EnableConfigurationProperties(EmailProperties.class)
@ConditionalOnProperty(prefix = "email.starter", name = "enabled", havingValue = "true", matchIfMissing = true)
public class EmailAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public EmailTemplateEngine emailTemplateEngine(EmailProperties properties) {
        return new EmailTemplateEngine(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public EmailThreadPoolExecutor emailThreadPoolExecutor(EmailProperties properties) {
        return new EmailThreadPoolExecutor(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public EmailRetryPolicy emailRetryPolicy(EmailProperties properties) {
        return new EmailRetryPolicy(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public EmailHealthChecker emailHealthChecker(EmailProperties properties) {
        return new EmailHealthChecker(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public EmailTaskScheduler emailTaskScheduler(EmailProperties properties, @Lazy EmailSender emailSender) {
        return new EmailTaskScheduler(properties, emailSender);
    }

    @Bean
    @ConditionalOnMissingBean
    public EmailSender emailSender(EmailProperties properties,
                                    EmailTemplateEngine templateEngine,
                                    EmailThreadPoolExecutor threadPoolExecutor,
                                    EmailRetryPolicy retryPolicy,
                                    EmailHealthChecker healthChecker,
                                    EmailTaskScheduler taskScheduler) {
        return new EmailSender(properties, templateEngine, threadPoolExecutor, retryPolicy, healthChecker, taskScheduler);
    }
}

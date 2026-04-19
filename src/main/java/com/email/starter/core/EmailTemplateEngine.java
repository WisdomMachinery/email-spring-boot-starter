package com.email.starter.core;

import com.email.starter.exception.EmailException;
import com.email.starter.properties.EmailProperties;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.ui.freemarker.FreeMarkerTemplateUtils;

import java.io.IOException;
import java.io.StringReader;
import java.util.Map;

/**
 * 邮件模板引擎，基于 Freemarker 实现邮件内容的动态渲染。
 *
 * <p><strong>核心功能：</strong></p>
 * <ol>
 *   <li><strong>文件模板渲染：</strong>从配置的模板路径加载 .ftl 模板文件，
 *       将模板参数替换为实际值，生成最终的 HTML 或纯文本内容。</li>
 *   <li><strong>内联模板渲染：</strong>支持直接传入模板字符串进行渲染，
 *       适用于模板内容动态生成的场景（如从数据库读取模板）。</li>
 *   <li><strong>缓存管理：</strong>生产环境下缓存已加载的模板，避免重复 IO 操作；
 *       开发环境下可关闭缓存，实现模板热更新。</li>
 * </ol>
 *
 * <p>Freemarker 模板语法示例：</p>
 * <pre>
 * &lt;html&gt;
 * &lt;body&gt;
 *   &lt;h1&gt;您好，${username}!&lt;/h1&gt;
 *   &lt;p&gt;您的订单 ${orderNo} 已发货。&lt;/p&gt;
 *   &lt;#if vip&gt;
 *     &lt;p&gt;作为VIP用户，您享有优先配送权益。&lt;/p&gt;
 *   &lt;/#if&gt;
 * &lt;/body&gt;
 * &lt;/html&gt;
 * </pre>
 */
@Component
public class EmailTemplateEngine {

    private static final Logger logger = LoggerFactory.getLogger(EmailTemplateEngine.class);

    /** 邮件模块的配置属性 */
    private final EmailProperties properties;

    /** Freemarker 配置实例 */
    private final Configuration freemarkerConfig;

    /**
     * 构造方法，初始化 Freemarker 配置。
     *
     * @param properties 邮件配置属性
     */
    public EmailTemplateEngine(EmailProperties properties) {
        this.properties = properties;
        this.freemarkerConfig = new Configuration(Configuration.VERSION_2_3_32);
        this.freemarkerConfig.setDefaultEncoding(properties.getDefaultEncoding());
        this.freemarkerConfig.setCacheStorage(
            properties.getTemplate().isCache()
                ? new freemarker.cache.MruCacheStorage(20, 100)
                : new freemarker.cache.NullCacheStorage()
        );
        // 设置模板加载器为 Spring 的 ClassTemplateLoader，支持从 classpath 加载模板
        this.freemarkerConfig.setClassLoaderForTemplateLoading(
            Thread.currentThread().getContextClassLoader(),
            extractClasspathPrefix(properties.getTemplate().getLocation())
        );
    }

    /**
     * 从文件模板渲染邮件内容。
     *
     * <p>执行流程：</p>
     * <ol>
     *   <li>根据 templateName 和配置的后缀拼接完整的模板文件名。</li>
     *   <li>从 Freemarker 配置中获取 Template 实例（缓存过的会直接从内存返回）。</li>
     *   <li>将 params 注入模板，执行渲染，返回字符串结果。</li>
     * </ol>
     *
     * @param templateName 模板名称（不含路径和后缀），如 "welcome"
     * @param params       模板参数映射表
     * @return 渲染后的邮件内容字符串
     * @throws EmailException 当模板不存在或渲染失败时抛出
     */
    public String render(String templateName, Map<String, Object> params) {
        try {
            String fullName = templateName + properties.getTemplate().getSuffix();
            logger.debug("正在渲染模板: {}", fullName);
            Template template = freemarkerConfig.getTemplate(fullName);
            return FreeMarkerTemplateUtils.processTemplateIntoString(template, params);
        } catch (IOException e) {
            logger.error("模板文件不存在或无法读取: {}", templateName, e);
            throw new EmailException("EMAIL_005", "模板文件不存在或无法读取: " + templateName, e);
        } catch (TemplateException e) {
            logger.error("模板渲染失败: {}, 参数: {}", templateName, params, e);
            throw new EmailException("EMAIL_005", "模板渲染失败: " + templateName + ", 错误: " + e.getMessageWithoutStackTop(), e);
        }
    }

    /**
     * 从内联模板字符串渲染邮件内容。
     *
     * <p>适用于模板内容存储在数据库或从外部服务动态获取的场景。
     * 每次调用都会创建一个新的临时 Template 实例，不会进入缓存。</p>
     *
     * @param templateContent 模板字符串内容
     * @param params          模板参数映射表
     * @return 渲染后的邮件内容字符串
     * @throws EmailException 当渲染失败时抛出
     */
    public String renderInline(String templateContent, Map<String, Object> params) {
        try {
            Template template = new Template("inline-" + System.currentTimeMillis(),
                new StringReader(templateContent), freemarkerConfig);
            return FreeMarkerTemplateUtils.processTemplateIntoString(template, params);
        } catch (IOException | TemplateException e) {
            logger.error("内联模板渲染失败", e);
            throw new EmailException("EMAIL_005", "内联模板渲染失败: " + e.getMessage(), e);
        }
    }

    /**
     * 从 classpath 路径中提取目录前缀。
     *
     * <p>Freemarker 的 ClassTemplateLoader 需要的是相对于 classpath 根目录的包路径，
     * 而不是完整的 classpath: URL。此方法将 "classpath:/templates/email/" 转换为 "templates/email"。</p>
     *
     * @param location 配置中的模板位置
     * @return 包路径前缀
     */
    private String extractClasspathPrefix(String location) {
        String prefix = location;
        if (prefix.startsWith("classpath:")) {
            prefix = prefix.substring("classpath:".length());
        }
        while (prefix.startsWith("/")) {
            prefix = prefix.substring(1);
        }
        if (prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        return prefix;
    }
}

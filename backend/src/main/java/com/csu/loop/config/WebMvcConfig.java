package com.csu.loop.config;

import com.csu.loop.interceptor.LoginInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Web MVC 公共配置：注册登录拦截器与本地上传静态资源映射。
 *
 * <h2>上传资源映射（{@code /upload/**}）</h2>
 * <p>把 {@code /upload/**} 映射到配置项 {@code app.upload-root} 指向的磁盘目录，
 * 使 {@code FileService} 返回的相对路径（{@code /upload/item/yyyyMM/xxx.jpg}）可被前端直接访问。
 *
 * <p>这里用 {@link Path#toUri()} 而不是字符串拼 {@code "file:" + uploadRoot}：URI 形式会对
 * Windows 路径中的空格与中文做百分号编码，而裸拼字符串会让 Tomcat 报非法字符或找不到文件。
 * 解析方式与 {@code com.csu.loop.service.impl.FileServiceImpl} 完全一致
 * （{@code toAbsolutePath().normalize()}），保证「写盘目录」与「读取目录」恒等。
 *
 * <h2>为什么 {@code /api/**} 与 {@code /upload/**} 不会被 SPA 回退吃掉</h2>
 * <p>两道保险：
 * <ol>
 *   <li>{@code SpaForwardController} 的路径模板显式排除了首段为 {@code api}/{@code upload}/{@code error}
 *       的请求，因此这两个前缀不会命中回退控制器；</li>
 *   <li>本映射注册的是 {@code SimpleUrlHandlerMapping}（资源处理器），只在
 *       {@code RequestMappingHandlerMapping} 未命中时才生效，二者不会互相遮蔽。</li>
 * </ol>
 * <p>于是：命中的上传文件返回真实字节；不存在的 {@code /api/**} 或 {@code /upload/**}
 * 由 {@code NoResourceFoundException} 收口成 JSON 404，而不会被静默换成 {@code index.html}。
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final LoginInterceptor loginInterceptor;

    @Value("${app.upload-root:D:/data/campus-loop/upload}")
    private String uploadRoot;

    public WebMvcConfig(LoginInterceptor loginInterceptor) {
        this.loginInterceptor = loginInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 公开白名单真源在 LoginInterceptor，避免排除清单与其内部判定漂移
        registry.addInterceptor(loginInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(LoginInterceptor.publicApiPathPatterns());
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path path = Paths.get(uploadRoot).toAbsolutePath().normalize();
        String location = path.toUri().toString();
        if (!location.endsWith("/")) {
            location = location + "/";
        }
        registry.addResourceHandler("/upload/**")
                .addResourceLocations(location);
    }
}

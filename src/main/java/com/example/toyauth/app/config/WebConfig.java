package com.example.toyauth.app.config;

import com.example.toyauth.app.common.resolver.CurrentUserIdArgumentResolver;
import java.io.File;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

  private final CurrentUserIdArgumentResolver currentUserIdArgumentResolver;

  @Override
  public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
    resolvers.add(currentUserIdArgumentResolver);
  }

  @Override
  public void addResourceHandlers(ResourceHandlerRegistry registry) {
    String userDir = System.getProperty("user.dir");
    String uploadLocation = "file:" + userDir + File.separator + "uploads" + File.separator;

    registry.addResourceHandler("/uploads/**")
        .addResourceLocations(uploadLocation)
        .setCachePeriod(3600);

    System.out.println("정적 파일 경로 설정: /uploads/** -> " + uploadLocation);
  }
}

package de.brodb.chatfrontend.common;

import java.io.IOException;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Serves the built SPA out of {@code classpath:/static/} and forwards unknown
 * client-side routes to {@code index.html}.
 *
 * <p>Resource handlers run at the lowest precedence, so real controllers always
 * win. Paths under {@code /api} and {@code /actuator} are excluded explicitly so
 * that a missing API route 404s instead of returning the HTML shell — otherwise
 * a typo in a fetch URL surfaces as a JSON parse error, which is a miserable
 * thing to debug.
 */
@Configuration
public class SpaWebConfig implements WebMvcConfigurer {

    private static final ClassPathResource INDEX = new ClassPathResource("static/index.html");

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .resourceChain(true)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String resourcePath, Resource location) throws IOException {
                        Resource requested = location.createRelative(resourcePath);
                        if (requested.exists() && requested.isReadable()) {
                            return requested;
                        }
                        if (resourcePath.startsWith("api/") || resourcePath.startsWith("actuator/")) {
                            return null;
                        }
                        // Absent when the backend was built with -DskipFrontend.
                        return INDEX.exists() ? INDEX : null;
                    }
                });
    }
}

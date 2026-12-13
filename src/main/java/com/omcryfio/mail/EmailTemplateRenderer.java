package com.omcryfio.mail;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class EmailTemplateRenderer {
    private static final String TEMPLATE_LOCATION = "templates/email/";
    private final Map<String, String> templates = new ConcurrentHashMap<>();

    public String render(String templateName, Map<String, String> variables) {
        boolean html = templateName.endsWith(".html");
        String rendered = templates.computeIfAbsent(templateName, this::load);
        for (Map.Entry<String, String> variable : variables.entrySet()) {
            String value = html ? HtmlUtils.htmlEscape(variable.getValue()) : variable.getValue();
            rendered = rendered.replace("{{" + variable.getKey() + "}}", value);
        }
        return rendered;
    }

    private String load(String templateName) {
        ClassPathResource resource = new ClassPathResource(TEMPLATE_LOCATION + templateName);
        try (InputStream inputStream = resource.getInputStream()) {
            String content = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            return templateName.endsWith(".html") ? content.replaceAll("(?m)^[ \\t]+", "") : content;
        } catch (IOException exception) {
            throw new IllegalStateException("Email template not found: " + templateName, exception);
        }
    }
}

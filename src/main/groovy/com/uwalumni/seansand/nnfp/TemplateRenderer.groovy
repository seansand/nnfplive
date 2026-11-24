package com.uwalumni.seansand.nnfp

import groovy.text.SimpleTemplateEngine
import groovy.text.Template
import org.slf4j.Logger
import org.slf4j.LoggerFactory

import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

class TemplateRenderer {

    private static final Logger LOG = LoggerFactory.getLogger(TemplateRenderer)
    private final SimpleTemplateEngine engine = new SimpleTemplateEngine()
    private final ConcurrentHashMap<String, Template> cache = new ConcurrentHashMap<>()

    String render(String templatePath, RequestModel request) {
        String normalized = normalizePath(templatePath)
        Template template = cache.computeIfAbsent(normalized) { String path ->
            InputStream stream = TemplateRenderer.classLoader.getResourceAsStream("templates/${path}")
            if (stream == null) {
                throw new FileNotFoundException("Template not found on classpath: templates/${path}")
            }
            String source = stream.getText(StandardCharsets.UTF_8.name())
            return engine.createTemplate(source)
        }

        StringWriter sw = new StringWriter()
        Map<String, Object> binding = [
                request: request,
                log    : LOG,
                include: { String incPath ->
                    sw.write(render(incPath, request))
                }
        ]
        template.make(binding).writeTo(sw)
        return sw.toString()
    }

    static String normalizePath(String path) {
        String p = path ?: ''
        if (p.startsWith('/WEB-INF/pages/')) {
            p = p.substring('/WEB-INF/pages/'.length())
        } else if (p.startsWith('/WEB-INF/')) {
            p = p.substring('/WEB-INF/'.length())
        } else if (p.startsWith('/templates/')) {
            p = p.substring('/templates/'.length())
        } else if (p.startsWith('/')) {
            p = p.substring(1)
        }
        return p
    }
}

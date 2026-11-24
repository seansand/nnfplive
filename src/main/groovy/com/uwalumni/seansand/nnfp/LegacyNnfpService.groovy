package com.uwalumni.seansand.nnfp

import org.slf4j.Logger
import org.slf4j.LoggerFactory

class LegacyNnfpService {

    private static final Logger LOG = LoggerFactory.getLogger(LegacyNnfpService)
    private final HttpFetcher httpFetcher

    LegacyNnfpService(HttpFetcher httpFetcher = new HttpFetcher()) {
        this.httpFetcher = httpFetcher
    }

    static class LegacyResult {
        String template
        RequestModel request
    }

    LegacyResult runScript(String scriptName, Map<String, String> params = [:]) {
        InputStream stream = LegacyNnfpService.classLoader.getResourceAsStream("legacy/${scriptName}")
        if (stream == null) {
            throw new FileNotFoundException("Legacy script not found: legacy/${scriptName}")
        }
        String scriptText = stream.getText('UTF-8')

        RequestModel request = new RequestModel()
        String forwardedTemplate = null

        Binding binding = new Binding([
                request    : request,
                params     : params,
                log        : LOG,
                httpFetcher: httpFetcher,
                forward    : { String path -> forwardedTemplate = path }
        ])

        GroovyShell shell = new GroovyShell(LegacyNnfpService.classLoader, binding)
        shell.evaluate(scriptText, scriptName)

        return new LegacyResult(
                template: forwardedTemplate ?: scriptName.replace('.groovy', '.gtpl'),
                request: request
        )
    }
}

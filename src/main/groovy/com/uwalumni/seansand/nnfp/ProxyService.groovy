package com.uwalumni.seansand.nnfp

class ProxyService {

    static final String DROPBOX_WWW_BASE = 'https://dl.dropboxusercontent.com/u/14876946/www/'
    static final String DX_WEBMAPPING_URL = 'https://www.dropbox.com/s/1aszza3e0r6a61i/webmapping.txt?dl=1'

    private final HttpFetcher httpFetcher

    ProxyService(HttpFetcher httpFetcher = new HttpFetcher()) {
        this.httpFetcher = httpFetcher
    }

    String fetchWww(String filename) {
        String target = (filename && filename.trim()) ? filename : 'links.html'
        return httpFetcher.getText(DROPBOX_WWW_BASE + target)
    }

    static class DxResult {
        String contentType
        byte[] bytes
    }

    DxResult fetchDx(String filename) {
        if (!filename) {
            return new DxResult(contentType: 'text/plain', bytes: new byte[0])
        }

        String webMappingText = httpFetcher.getText(DX_WEBMAPPING_URL)
        boolean mappingSection = false
        boolean typesSection = false
        Map<String, String> map = [:]
        Map<String, String> types = ['': 'application/octet-stream']

        webMappingText.eachLine { line ->
            String trimmed = line.trim()
            if (trimmed.startsWith('---')) {
                mappingSection = true
                typesSection = false
            } else if (trimmed.startsWith('+++')) {
                mappingSection = false
                typesSection = true
            } else if (trimmed != '') {
                def tokens = line.split(/\s+/)
                if (tokens.length >= 2) {
                    if (mappingSection) {
                        map.put(tokens[0], tokens[1])
                    }
                    if (typesSection) {
                        types.put(tokens[0], tokens[1])
                    }
                }
            }
        }

        String redirectUrl = map.get(filename)
        if (!redirectUrl) {
            return new DxResult(contentType: 'text/plain', bytes: new byte[0])
        }

        if (redirectUrl.endsWith('?dl=1') || redirectUrl.endsWith('?dl=0')) {
            redirectUrl = redirectUrl.substring(0, redirectUrl.length() - 5)
        }

        byte[] content = httpFetcher.getBytes(redirectUrl + '?dl=1')
        String extension = getFileExtension(redirectUrl)
        String contentType = types.get(extension.toLowerCase()) ?: 'application/octet-stream'

        return new DxResult(contentType: contentType, bytes: content)
    }

    static String getFileExtension(String name) {
        int idx = name.lastIndexOf('.')
        return idx >= 0 ? name.substring(idx + 1) : ''
    }
}

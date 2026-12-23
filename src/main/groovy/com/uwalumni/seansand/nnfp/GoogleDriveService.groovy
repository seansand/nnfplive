package com.uwalumni.seansand.nnfp

import com.google.auth.oauth2.GoogleCredentials
import groovy.json.JsonSlurper

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class GoogleDriveService {

    static final String DRIVE_API_BASE = 'https://www.googleapis.com/drive/v3'
    static final String DRIVE_READONLY_SCOPE = 'https://www.googleapis.com/auth/drive.readonly'
    static final String FOLDER_MIME_TYPE = 'application/vnd.google-apps.folder'
    static final String FOLDER_ID_ENV = 'GOOGLE_DRIVE_PUBLIC_FOLDER_ID'

    private final HttpFetcher httpFetcher
    private final String rootFolderId
    private final Closure<String> tokenProvider
    private volatile GoogleCredentials credentials

    GoogleDriveService(
            HttpFetcher httpFetcher = new HttpFetcher(),
            String rootFolderId = System.getenv(FOLDER_ID_ENV) ?: '',
            Closure<String> tokenProvider = null
    ) {
        this.httpFetcher = httpFetcher
        this.rootFolderId = rootFolderId ? rootFolderId.trim() : ''
        this.tokenProvider = tokenProvider ?: this.&fetchAccessToken
    }

    static class DriveFileResult {
        int statusCode
        String contentType
        byte[] bytes
        String errorMessage
    }

    boolean isConfigured() {
        return !rootFolderId.isEmpty()
    }

    DriveFileResult fetchPublicFile(String rawPath) {
        if (!isConfigured()) {
            return new DriveFileResult(
                    statusCode: 503,
                    contentType: 'text/plain',
                    errorMessage: "Google Drive public folder is not configured (${FOLDER_ID_ENV})."
            )
        }

        List<String> segments = parsePathSegments(rawPath)
        if (segments.isEmpty()) {
            return new DriveFileResult(statusCode: 404, contentType: 'text/plain', errorMessage: 'File not found.')
        }

        String token = tokenProvider.call()
        Map<String, String> authHeaders = [Authorization: "Bearer ${token}"]

        String parentId = rootFolderId
        Map<String, Object> targetFile = null

        for (int i = 0; i < segments.size(); i++) {
            String segment = segments[i]
            boolean isLast = (i == segments.size() - 1)
            targetFile = findChild(parentId, segment, !isLast, authHeaders)
            if (targetFile == null) {
                return new DriveFileResult(statusCode: 404, contentType: 'text/plain', errorMessage: 'File not found.')
            }
            parentId = targetFile.id as String
        }

        String mimeType = (targetFile.mimeType ?: 'application/octet-stream') as String
        if (mimeType == FOLDER_MIME_TYPE) {
            return new DriveFileResult(statusCode: 404, contentType: 'text/plain', errorMessage: 'File not found.')
        }
        if (mimeType.startsWith('application/vnd.google-apps.')) {
            return new DriveFileResult(
                    statusCode: 415,
                    contentType: 'text/plain',
                    errorMessage: 'Google Workspace native files (Docs, Sheets, Slides) cannot be served directly.'
            )
        }

        String fileUrl = "${DRIVE_API_BASE}/files/${encodeUrl(targetFile.id as String)}?alt=media"
        byte[] content = httpFetcher.getBytes(fileUrl, authHeaders)

        return new DriveFileResult(
                statusCode: 200,
                contentType: mimeType,
                bytes: content
        )
    }

    private Map<String, Object> findChild(
            String parentId,
            String name,
            boolean mustBeFolder,
            Map<String, String> authHeaders
    ) {
        String q = "'${escapeQueryValue(parentId)}' in parents and name = '${escapeQueryValue(name)}' and trashed = false"
        if (mustBeFolder) {
            q += " and mimeType = '${FOLDER_MIME_TYPE}'"
        }

        String url = "${DRIVE_API_BASE}/files?q=${encodeUrl(q)}&fields=files(id,name,mimeType)&orderBy=modifiedTime%20desc&pageSize=1&supportsAllDrives=true&includeItemsFromAllDrives=true"
        String jsonText = httpFetcher.getText(url, authHeaders)
        def parsed = new JsonSlurper().parseText(jsonText)
        List files = parsed?.files ?: []
        return files.isEmpty() ? null : (files[0] as Map<String, Object>)
    }

    private String fetchAccessToken() {
        GoogleCredentials creds = this.credentials
        if (creds == null) {
            synchronized (this) {
                creds = this.credentials
                if (creds == null) {
                    creds = GoogleCredentials.getApplicationDefault().createScoped([DRIVE_READONLY_SCOPE])
                    this.credentials = creds
                }
            }
        }
        creds.refreshIfExpired()
        return creds.getAccessToken().getTokenValue()
    }

    static List<String> parsePathSegments(String rawPath) {
        if (!rawPath) {
            return []
        }
        List<String> segments = []
        for (String part : rawPath.split('/')) {
            if (!part) {
                continue
            }
            if (part == '.' || part == '..') {
                return []
            }
            segments.add(part)
        }
        return segments
    }

    static String escapeQueryValue(String value) {
        return value.replace('\\', '\\\\').replace("'", "\\'")
    }

    static String encodeUrl(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8)
    }
}

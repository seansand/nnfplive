package com.uwalumni.seansand.nnfp

/**
 * Drop-in model object mimicking Gaelyk's request attribute/property access
 * so existing .gtpl templates work unchanged.
 */
class RequestModel {
    private final Map<String, Object> attrs = [:]

    Object getAttribute(String name) {
        return attrs.get(name)
    }

    void setAttribute(String name, Object value) {
        attrs.put(name, value)
    }

    Object propertyMissing(String name) {
        return attrs.get(name)
    }

    void propertyMissing(String name, Object value) {
        attrs.put(name, value)
    }

    Map<String, Object> asMap() {
        return attrs
    }
}

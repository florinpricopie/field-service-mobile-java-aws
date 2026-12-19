package io.fieldservice.api.workorders.application.port.out;

public interface PhotoStorage extends PhotoLinkSigner {
    void put(String key, byte[] content, String contentType);

    void delete(String key);
}

package io.fieldservice.api.workorders.application.port.out;

@FunctionalInterface
public interface PhotoLinkSigner {
    String presignRead(String key);
}

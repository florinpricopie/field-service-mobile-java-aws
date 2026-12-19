package io.fieldservice.api.workorders.application.port.out;

import java.util.function.Function;

public abstract class StubPhotoStorage implements PhotoStorage {
    public static final PhotoStorage UNUSED = new StubPhotoStorage() {};

    public static PhotoStorage signingWith(Function<String, String> sign) {
        return new StubPhotoStorage() {
            @Override
            public String presignRead(String key) {
                return sign.apply(key);
            }
        };
    }

    @Override
    public void put(String key, byte[] content, String contentType) {
        throw new AssertionError("Unexpected storage upload");
    }

    @Override
    public void delete(String key) {
        throw new AssertionError("Unexpected storage deletion");
    }

    @Override
    public String presignRead(String key) {
        throw new AssertionError("Unexpected storage signing");
    }
}

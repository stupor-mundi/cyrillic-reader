package org.stupormundi.validate;

import com.fasterxml.jackson.databind.JsonNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/** Checks a parsed file against its JSON Schema (the schemas are in `src/main/resources/schemas/`). */
final class Schemas {

    private static final JsonSchemaFactory FACTORY = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
    private static final Map<String, JsonSchema> CACHE = new ConcurrentHashMap<>();

    private Schemas() {}

    static JsonSchema load(String name) {
        return CACHE.computeIfAbsent(name, n -> {
            try (InputStream in = Schemas.class.getResourceAsStream("/schemas/" + n + ".schema.json")) {
                if (in == null) {
                    throw new IllegalStateException("No schema named " + n);
                }
                return FACTORY.getSchema(in);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    /** Reports every place where `document` does not fit the schema `name`; returns whether it fits. */
    static boolean check(String name, String where, JsonNode document, Findings findings) {
        TreeSet<String> messages = new TreeSet<>();
        for (ValidationMessage message : load(name).validate(document)) {
            messages.add(message.getMessage());
        }
        for (String message : messages) {
            findings.error("schema " + name, where, message);
        }
        return messages.isEmpty();
    }
}

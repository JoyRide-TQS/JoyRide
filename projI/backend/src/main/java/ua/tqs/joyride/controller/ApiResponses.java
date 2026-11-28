package ua.tqs.joyride.controller;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Shared HTTP {@code 201 Created} response builders for REST controllers.
 */
public final class ApiResponses {

    private ApiResponses() {
    }

    /** {@code 201 Created} with {@code Location} resolved from the current request path plus {@code /{id}}. */
    public static <T> ResponseEntity<T> created(Object id, T body) {
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(id)
                .toUri();
        return ResponseEntity.created(location).body(body);
    }

    /** {@code 201 Created} with {@code Location} set to {@code <collectionPath>/{id}}. */
    public static <T> ResponseEntity<T> createdAt(String collectionPath, Object id, T body) {
        return ResponseEntity.created(URI.create(collectionPath + "/" + id)).body(body);
    }
}

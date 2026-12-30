package com.shopassist.extract;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/extract")
public class ExtractController {

    private static final int MAX_CHARS = 4_000;

    private final RequestExtractor extractor;

    public ExtractController(RequestExtractor extractor) {
        this.extractor = extractor;
    }

    public record ExtractRequest(String message) {
    }

    @PostMapping
    public Extraction extract(@RequestBody ExtractRequest request) {
        var message = request.message();
        if (message == null || message.isBlank() || message.length() > MAX_CHARS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The message needs 1 to " + MAX_CHARS + " characters");
        }
        try {
            return extractor.extract(message);
        } catch (ExtractionException e) {
            // The model works, but this message gave nothing usable. A person has to read it.
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "No usable details", e);
        } catch (RestClientException | IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The model call failed", e);
        }
    }
}

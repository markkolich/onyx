/*
 * Copyright (c) 2027 Mark S. Kolich
 * https://mark.koli.ch
 *
 * Permission is hereby granted, free of charge, to any person
 * obtaining a copy of this software and associated documentation
 * files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use,
 * copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following
 * conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */

package onyx.mappers.request.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.ValueInstantiationException;
import curacao.mappers.request.types.body.AbstractInputStreamReaderRequestBodyMapper;
import onyx.exceptions.api.ApiBadRequestException;

import java.io.InputStreamReader;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Binds a JSON request body to the API request record a controller argument annotated with
 * {@code @RequestBody} takes. Malformed JSON, or a body the record's compact constructor refuses, is a 400
 * that says why, so a caller can see which field it got wrong. The reason never names a Java class, as
 * Jackson's own message does when it can't bind a value. Controllers never see a null body.
 */
public abstract class AbstractApiRequestBodyMapper<T>
        extends AbstractInputStreamReaderRequestBodyMapper<T> {

    private final Class<T> clazz_;

    private final ObjectMapper objectMapper_;

    protected AbstractApiRequestBodyMapper(
            final Class<T> clazz,
            final ObjectMapper objectMapper) {
        clazz_ = checkNotNull(clazz, "API request body mapper entity class cannot be null.");
        objectMapper_ = checkNotNull(objectMapper, "API request body Jackson object mapper cannot be null.");
    }

    @Override
    public final T resolveWithReader(
            final InputStreamReader reader) throws Exception {
        final T body;
        try {
            body = objectMapper_.readValue(reader, clazz_);
        } catch (final JsonProcessingException e) {
            throw new ApiBadRequestException("Failed to parse request JSON: " + getReason(e), e);
        }

        if (body == null) {
            // The JSON literal null.
            throw new ApiBadRequestException("Request body must be a JSON object.");
        }

        return body;
    }

    /**
     * Why the body was refused: the record's own message if its constructor threw, the field if its value has
     * the wrong type, or else, for malformed JSON, the parser's message.
     */
    private static String getReason(
            final JsonProcessingException e) {
        if (e instanceof ValueInstantiationException && e.getCause() != null) {
            return e.getCause().getMessage();
        } else if (e instanceof JsonMappingException mappingException) {
            final String field = getFieldPath(mappingException);
            return field.isEmpty()
                    ? "Not the expected JSON object."
                    : "Invalid value for field: " + field;
        }

        return e.getOriginalMessage();
    }

    /**
     * The path to the field that couldn't be bound, e.g. {@code parts[0].partNumber}; empty if it's the body itself.
     */
    private static String getFieldPath(
            final JsonMappingException e) {
        final StringBuilder path = new StringBuilder();
        for (final JsonMappingException.Reference reference : e.getPath()) {
            if (reference.getFieldName() == null) {
                path.append('[').append(reference.getIndex()).append(']');
            } else {
                path.append(path.isEmpty() ? "" : ".").append(reference.getFieldName());
            }
        }

        return path.toString();
    }

}

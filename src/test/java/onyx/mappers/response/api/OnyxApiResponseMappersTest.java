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

package onyx.mappers.response.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import curacao.core.servlet.AsyncContext;
import curacao.core.servlet.HttpResponse;
import curacao.entities.ResponseEntity;
import onyx.components.config.OnyxConfig;
import onyx.components.jackson.OnyxJacksonObjectMapper;
import onyx.entities.api.response.v1.ListApiKeysResponse;
import onyx.entities.api.response.v1.UploadFileResponse;
import onyx.exceptions.api.ApiForbiddenException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static com.google.common.net.HttpHeaders.LOCATION;
import static curacao.core.servlet.HttpStatus.SC_CREATED;
import static org.junit.jupiter.api.Assertions.assertEquals;

public final class OnyxApiResponseMappersTest {

    private static final String JSON_UTF_8 = "application/json; charset=utf-8";

    private static final String PRESIGNED_URL = "https://s3.example.com/mark/foo%2520bar.mp4?sig=abc";

    private static final OnyxJacksonObjectMapper ONYX_JACKSON_OBJECT_MAPPER = new OnyxJacksonObjectMapper();

    private static final ObjectMapper OBJECT_MAPPER = ONYX_JACKSON_OBJECT_MAPPER.getObjectMapper();

    @Test
    public void apiResponseIsSentAsA200Test() throws Exception {
        final ListApiKeysResponse keys = new ListApiKeysResponse(List.of());

        final ByteArrayOutputStream os = new ByteArrayOutputStream();
        final HttpResponse response = mockResponse(os);
        new OnyxApiResponseMapper(ONYX_JACKSON_OBJECT_MAPPER).render(Mockito.mock(AsyncContext.class), response, keys);

        Mockito.verify(response).setStatus(200);
        Mockito.verify(response).setContentType(JSON_UTF_8);
        Mockito.verify(response, Mockito.never()).setHeader(Mockito.anyString(), Mockito.anyString());
        assertJsonBody("{\"keys\":[]}", os);
    }

    @Test
    public void responseEntitySendsItsStatusAndHeadersTest() throws Exception {
        final UploadFileResponse body = new UploadFileResponse(PRESIGNED_URL);
        final ResponseEntity<UploadFileResponse> upload = ResponseEntity.status(SC_CREATED)
                .header(LOCATION, PRESIGNED_URL)
                .body(body);

        final ByteArrayOutputStream os = new ByteArrayOutputStream();
        final HttpResponse response = mockResponse(os);
        new ResponseEntityMapper(ONYX_JACKSON_OBJECT_MAPPER).render(Mockito.mock(AsyncContext.class), response, upload);

        Mockito.verify(response).setStatus(SC_CREATED);
        Mockito.verify(response).setHeader(LOCATION, PRESIGNED_URL);
        Mockito.verify(response).setContentType(JSON_UTF_8);
        assertJsonBody("{\"presignedUploadUrl\":\"" + PRESIGNED_URL + "\"}", os);
    }

    @Test
    public void apiExceptionIsSentWithItsStatusTest() throws Exception {
        final OnyxConfig onyxConfig = Mockito.mock(OnyxConfig.class);
        Mockito.when(onyxConfig.isDevMode()).thenReturn(false);

        final ByteArrayOutputStream os = new ByteArrayOutputStream();
        final HttpResponse response = mockResponse(os);
        new OnyxApiExceptionResponseMapper(onyxConfig, ONYX_JACKSON_OBJECT_MAPPER)
                .render(Mockito.mock(AsyncContext.class), response, new ApiForbiddenException("Forbidden."));

        Mockito.verify(response).setStatus(403);
        Mockito.verify(response).setContentType(JSON_UTF_8);
        assertJsonBody("{\"statusCode\":403,\"message\":\"Forbidden.\"}", os);
    }

    private static HttpResponse mockResponse(
            final ByteArrayOutputStream os) throws Exception {
        final HttpResponse response = Mockito.mock(HttpResponse.class);
        Mockito.when(response.getOutputStream()).thenReturn(os);

        return response;
    }

    /**
     * Compares the parsed JSON, since Jackson does not promise the order of an entity's fields.
     */
    private static void assertJsonBody(
            final String expected,
            final ByteArrayOutputStream os) throws Exception {
        final String actual = os.toString(StandardCharsets.UTF_8);

        assertEquals(OBJECT_MAPPER.readTree(expected), OBJECT_MAPPER.readTree(actual));
    }

}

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

import onyx.components.jackson.OnyxJacksonObjectMapper;
import onyx.entities.api.request.v1.UploadFileRequest;
import onyx.entities.storage.aws.dynamodb.Resource;
import onyx.exceptions.api.ApiBadRequestException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class ApiRequestBodyMapperTest {

    private static final OnyxJacksonObjectMapper ONYX_JACKSON_OBJECT_MAPPER = new OnyxJacksonObjectMapper();

    @Test
    public void bodyIsBoundToTheRecordTest() throws Exception {
        final UploadFileRequest upload = resolve("{'size':10,'description':'d','visibility':'PUBLIC'}");

        assertEquals(10L, upload.size());
        assertEquals("d", upload.description());
        assertEquals(Resource.Visibility.PUBLIC, upload.visibility());
    }

    @Test
    public void bodyTheRecordRefusesIsA400WithItsReasonTest() {
        final ApiBadRequestException missing = assertThrows(ApiBadRequestException.class,
                () -> resolve("{'size':10,'visibility':'PUBLIC'}"));
        assertEquals("Failed to parse request JSON: Description cannot be null.", missing.getMessage());

        final ApiBadRequestException negative = assertThrows(ApiBadRequestException.class,
                () -> resolve("{'size':-1,'description':'d','visibility':'PUBLIC'}"));
        assertEquals("Failed to parse request JSON: Size must be >= 0.", negative.getMessage());
    }

    @Test
    public void valueOfTheWrongTypeIsA400NamingItsFieldTest() {
        final ApiBadRequestException visibility = assertThrows(ApiBadRequestException.class,
                () -> resolve("{'size':10,'description':'d','visibility':'NOPE'}"));
        assertEquals("Failed to parse request JSON: Invalid value for field: visibility", visibility.getMessage());

        final CompleteMultipartUploadRequestMapper multipartMapper =
                new CompleteMultipartUploadRequestMapper(ONYX_JACKSON_OBJECT_MAPPER);
        final ApiBadRequestException partNumber = assertThrows(ApiBadRequestException.class,
                () -> resolve(multipartMapper, "{'parts':[{'partNumber':'x','eTag':'e'}]}"));
        assertEquals("Failed to parse request JSON: Invalid value for field: parts[0].partNumber",
                partNumber.getMessage());

        final ApiBadRequestException array = assertThrows(ApiBadRequestException.class, () -> resolve("[]"));
        assertEquals("Failed to parse request JSON: Not the expected JSON object.", array.getMessage());
    }

    @Test
    public void nullOrMalformedBodyIsA400Test() {
        final ApiBadRequestException nullBody = assertThrows(ApiBadRequestException.class, () -> resolve("null"));
        assertEquals("Request body must be a JSON object.", nullBody.getMessage());

        final ApiBadRequestException malformed = assertThrows(ApiBadRequestException.class, () -> resolve("{bad"));
        assertTrue(malformed.getMessage().startsWith("Failed to parse request JSON: Unexpected character"),
                malformed.getMessage());
    }

    private static UploadFileRequest resolve(
            final String singleQuoted) throws Exception {
        return resolve(new UploadFileRequestMapper(ONYX_JACKSON_OBJECT_MAPPER), singleQuoted);
    }

    /**
     * Resolves a body written with single quotes, so it reads in Java without escapes.
     */
    private static <T> T resolve(
            final AbstractApiRequestBodyMapper<T> mapper,
            final String singleQuoted) throws Exception {
        final byte[] bytes = singleQuoted.replace('\'', '"').getBytes(StandardCharsets.UTF_8);
        final InputStreamReader reader = new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8);

        return mapper.resolveWithReader(reader);
    }

}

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

package onyx.entities.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import onyx.components.jackson.OnyxJacksonObjectMapper;
import onyx.entities.api.request.v1.CompleteMultipartUploadRequest;
import onyx.entities.api.request.v1.UpdateFileRequest;
import onyx.entities.api.request.v1.UploadFileRequest;
import onyx.entities.api.request.v1.webauthn.WebAuthnAuthenticationRequest;
import onyx.entities.api.request.v1.webauthn.WebAuthnRegistrationRequest;
import onyx.entities.api.response.v1.ApiErrorResponse;
import onyx.entities.api.response.v1.ApiKeyResponse;
import onyx.entities.api.response.v1.BrowseResponse;
import onyx.entities.api.response.v1.CreateApiKeyResponse;
import onyx.entities.api.response.v1.FavoritesResponse;
import onyx.entities.api.response.v1.InitiateMultipartUploadResponse;
import onyx.entities.api.response.v1.MeResponse;
import onyx.entities.api.response.v1.MetadataResponse;
import onyx.entities.api.response.v1.ResourceMetadataResponse;
import onyx.entities.api.response.v1.ResourceResponse;
import onyx.entities.api.response.v1.webauthn.WebAuthnLoginFinishResponse;
import onyx.entities.authentication.Session;
import onyx.entities.storage.aws.dynamodb.Resource;
import org.junit.jupiter.api.Test;
import org.openapitools.jackson.nullable.JsonNullable;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Pins the JSON field names of the API's records. A record's component names are its JSON field names, so
 * renaming a component renames the field on the wire: one of these fails first.
 */
public final class ApiWireFormatTest {

    private static final OnyxJacksonObjectMapper ONYX_JACKSON_OBJECT_MAPPER = new OnyxJacksonObjectMapper();

    private static final ObjectMapper OBJECT_MAPPER = ONYX_JACKSON_OBJECT_MAPPER.getObjectMapper();

    private static final Instant CREATED_AT = Instant.parse("2026-01-02T03:04:05Z");

    private static final Instant ACCESSED_AT = Instant.parse("2026-06-07T08:09:10.123Z");

    @Test
    public void resourceResponseTest() throws Exception {
        final MetadataResponse metadata = new MetadataResponse(Resource.Type.FILE, Resource.Visibility.PRIVATE, "mark",
                CREATED_AT, JsonNullable.of(ACCESSED_AT), "d", JsonNullable.of(12345L), JsonNullable.of("12.1 KB"),
                JsonNullable.of(true));

        assertJson("{'path':'/mark/a b.txt','parent':'/mark','name':'a b.txt','metadata':{'type':'FILE',"
                + "'visibility':'PRIVATE','owner':'mark','createdAt':'2026-01-02T03:04:05Z',"
                + "'lastAccessedAt':'2026-06-07T08:09:10.123Z','description':'d','size':12345,"
                + "'sizeReadable':'12.1 KB','favorite':true}}",
                new ResourceResponse("/mark/a b.txt", "/mark", "a b.txt", metadata));
    }

    /**
     * A metadata field left undefined is left out of the JSON.
     */
    @Test
    public void browseResponseWithUndefinedMetadataTest() throws Exception {
        final MetadataResponse metadata = new MetadataResponse(Resource.Type.DIRECTORY, Resource.Visibility.PUBLIC,
                "other", CREATED_AT, JsonNullable.undefined(), "d", JsonNullable.undefined(), JsonNullable.undefined(),
                JsonNullable.undefined());

        assertJson("{'path':'/other/pub','parent':'/other','name':'pub','metadata':{'type':'DIRECTORY',"
                + "'visibility':'PUBLIC','owner':'other','createdAt':'2026-01-02T03:04:05Z',"
                + "'description':'d'},'children':[]}",
                new BrowseResponse("/other/pub", "/other", "pub", metadata, List.of()));
        assertJson("{'path':'/mark/favs','children':[]}", new FavoritesResponse("/mark/favs", List.of()));
    }

    @Test
    public void sessionAndApiKeyResponsesTest() throws Exception {
        assertJson("{'username':'mark','type':'USER','expiry':'2026-06-07T08:09:10.123Z'}",
                new MeResponse("mark", Session.Type.USER, ACCESSED_AT));
        assertJson("{'keyHash':'ab','createdAt':'2026-01-02T03:04:05Z'}", new ApiKeyResponse("ab", null, CREATED_AT));
        assertJson("{'apiKey':'key','keyHash':'ab','description':'d','createdAt':'2026-01-02T03:04:05Z'}",
                new CreateApiKeyResponse("key", "ab", "d", CREATED_AT));
        assertJson("{'key':'screencaps/v1.jpg'}", new ResourceMetadataResponse("screencaps/v1.jpg"));
    }

    @Test
    public void uploadAndErrorResponsesTest() throws Exception {
        final InitiateMultipartUploadResponse.Part part = new InitiateMultipartUploadResponse.Part(1, "https://p1");

        assertJson("{'uploadId':'up','partSize':5242880,'parts':[{'partNumber':1,'presignedUrl':'https://p1'}]}",
                new InitiateMultipartUploadResponse("up", 5242880L, List.of(part)));
        assertJson("{'statusCode':409,'message':'Conflict.','stackTrace':'trace'}",
                new ApiErrorResponse(409, "Conflict.", "trace"));
        assertJson("{'statusCode':400}", new ApiErrorResponse(400, null, null));
        assertJson("{'success':true,'redirectUrl':'/browse/mark'}",
                new WebAuthnLoginFinishResponse(true, "/browse/mark"));
    }

    /**
     * A WebAuthn challenge is signed as JSON into the request ID that begin returns, and read back by finish:
     * one begun before a deploy is finished after it, so its JSON must not change.
     */
    @Test
    public void webAuthnChallengesRoundTripTest() throws Exception {
        final String registration = json("{'id':'rid','username':'mark','challenge':'ch','userHandle':'uh',"
                + "'creationOptionsJson':'{}','expiry':'2026-06-07T08:09:10.123Z'}");
        final String authentication = json("{'id':'aid','challenge':'ch','assertionRequestJson':'{}',"
                + "'expiry':'2026-06-07T08:09:10.123Z'}");

        assertJson(registration, new WebAuthnRegistrationRequest("rid", "mark", "ch", "uh", "{}", ACCESSED_AT));
        assertJson(authentication, new WebAuthnAuthenticationRequest("aid", null, "ch", "{}", ACCESSED_AT));
        assertEquals(new WebAuthnRegistrationRequest("rid", "mark", "ch", "uh", "{}", ACCESSED_AT),
                OBJECT_MAPPER.readValue(registration, WebAuthnRegistrationRequest.class));
        assertEquals(new WebAuthnAuthenticationRequest("aid", null, "ch", "{}", ACCESSED_AT),
                OBJECT_MAPPER.readValue(authentication, WebAuthnAuthenticationRequest.class));
    }

    @Test
    public void requestBodiesBindByFieldNameTest() throws Exception {
        final UploadFileRequest upload = OBJECT_MAPPER.readValue(
                json("{'size':10,'description':'d','visibility':'PUBLIC','extra':1}"), UploadFileRequest.class);
        assertEquals(10L, upload.size());
        assertEquals("d", upload.description());
        assertEquals(Resource.Visibility.PUBLIC, upload.visibility());

        final UpdateFileRequest update = OBJECT_MAPPER.readValue(json("{'favorite':true}"), UpdateFileRequest.class);
        assertNull(update.description());
        assertNull(update.visibility());
        assertEquals(Boolean.TRUE, update.favorite());

        final CompleteMultipartUploadRequest complete = OBJECT_MAPPER.readValue(
                json("{'parts':[{'partNumber':1,'eTag':'e1'}]}"), CompleteMultipartUploadRequest.class);
        assertEquals(1, complete.parts().getFirst().partNumber());
        assertEquals("e1", complete.parts().getFirst().eTag());
    }

    private static void assertJson(
            final String expected,
            final Object actual) throws Exception {
        // Both sides parsed from JSON text, so a long and an int with the same value compare equal.
        final JsonNode expectedJson = OBJECT_MAPPER.readTree(json(expected));
        final JsonNode actualJson = OBJECT_MAPPER.readTree(OBJECT_MAPPER.writeValueAsString(actual));

        assertEquals(expectedJson, actualJson);
    }

    /**
     * JSON written with single quotes, so it reads in Java without escapes.
     */
    private static String json(
            final String singleQuoted) {
        return singleQuoted.replace('\'', '"');
    }

}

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

package onyx.controllers.api.v1;

import onyx.entities.api.response.v1.MetadataResponse;
import onyx.entities.api.response.v1.ResourceResponse;
import onyx.entities.authentication.Session;
import onyx.entities.storage.aws.dynamodb.Resource;
import org.junit.jupiter.api.Test;
import org.openapitools.jackson.nullable.JsonNullable;

import java.time.Instant;

import static onyx.controllers.api.v1.ResourceResponseUtils.toMetadataResponse;
import static onyx.controllers.api.v1.ResourceResponseUtils.toResourceResponse;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * What of a resource each caller sees: its owner, or anyone else.
 */
public final class ResourceResponseUtilsTest {

    private static final Instant CREATED_AT = Instant.parse("2026-01-02T03:04:05Z");

    private static final Instant ACCESSED_AT = Instant.parse("2026-06-07T08:09:10.123Z");

    private static final Session OWNER = new Session.Builder()
            .setId("id")
            .setType(Session.Type.USER)
            .setUsername("mark")
            .setExpiry(ACCESSED_AT)
            .setRefreshAfter(CREATED_AT)
            .build();

    @Test
    public void fileForItsOwnerTest() {
        final Resource file = resource("/mark/a b.txt", Resource.Type.FILE);

        final ResourceResponse response = toResourceResponse(file, OWNER);

        assertEquals("/mark/a b.txt", response.path());
        assertEquals("/mark", response.parent());
        assertEquals(file.getHtmlName(), response.name());
        final MetadataResponse expected = new MetadataResponse(Resource.Type.FILE, Resource.Visibility.PUBLIC, "mark",
                CREATED_AT, JsonNullable.of(ACCESSED_AT), "&lt;b&gt;x&lt;/b&gt;", JsonNullable.of(12345L),
                JsonNullable.of(file.getHtmlSize()), JsonNullable.of(true));
        assertEquals(expected, response.metadata());
    }

    @Test
    public void fileForAnyoneElseTest() {
        final Resource file = resource("/mark/a.txt", Resource.Type.FILE);

        final MetadataResponse metadata = toMetadataResponse(file, null);

        assertEquals(JsonNullable.undefined(), metadata.lastAccessedAt());
        assertEquals(JsonNullable.of(12345L), metadata.size());
        assertEquals(JsonNullable.of(file.getHtmlSize()), metadata.sizeReadable());
        assertEquals(JsonNullable.undefined(), metadata.favorite());
    }

    @Test
    public void directoryForItsOwnerTest() {
        final Resource directory = resource("/mark/dir", Resource.Type.DIRECTORY);

        final MetadataResponse metadata = toMetadataResponse(directory, OWNER);

        assertEquals(JsonNullable.undefined(), metadata.lastAccessedAt());
        assertEquals(JsonNullable.of(12345L), metadata.size());
        assertEquals(JsonNullable.of(directory.getHtmlSize()), metadata.sizeReadable());
        assertEquals(JsonNullable.of(true), metadata.favorite());
    }

    @Test
    public void directoryForAnyoneElseTest() {
        final Resource directory = resource("/mark/dir", Resource.Type.DIRECTORY);

        final MetadataResponse metadata = toMetadataResponse(directory, null);

        assertEquals(JsonNullable.undefined(), metadata.lastAccessedAt());
        assertEquals(JsonNullable.undefined(), metadata.size());
        assertEquals(JsonNullable.undefined(), metadata.sizeReadable());
        assertEquals(JsonNullable.undefined(), metadata.favorite());
    }

    private static Resource resource(
            final String path,
            final Resource.Type type) {
        return new Resource()
                .setPath(path)
                .setParent(path.substring(0, path.lastIndexOf('/')))
                .setType(type)
                .setVisibility(Resource.Visibility.PUBLIC)
                .setOwner("mark")
                .setCreatedAt(CREATED_AT)
                .setLastAccessedAt(ACCESSED_AT)
                .setFavorite(true)
                .setDescription("<b>x</b>")
                .setSize(12345L);
    }

}

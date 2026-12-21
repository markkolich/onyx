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
import org.openapitools.jackson.nullable.JsonNullable;

import javax.annotation.Nullable;
import java.time.Instant;

import static com.google.common.base.Preconditions.checkNotNull;
import static onyx.util.UserUtils.userIsOwner;

/**
 * Maps a {@link Resource} to the API's view of it, for the controllers that return one. What the view shows depends
 * on who asks: only a resource's owner sees its favorite flag and a file's last access time, and only its owner sees
 * a directory's size.
 */
public final class ResourceResponseUtils {

    private ResourceResponseUtils() {
    }

    public static ResourceResponse toResourceResponse(
            final Resource resource,
            @Nullable final Session session) {
        checkNotNull(resource, "Resource cannot be null.");

        final MetadataResponse metadata = toMetadataResponse(resource, session);

        return new ResourceResponse(resource.getPath(), resource.getParent(), resource.getHtmlName(), metadata);
    }

    public static MetadataResponse toMetadataResponse(
            final Resource resource,
            @Nullable final Session session) {
        checkNotNull(resource, "Resource cannot be null.");

        final boolean userIsOwner = userIsOwner(resource, session);
        final boolean resourceIsFile = Resource.Type.FILE.equals(resource.getType());

        final JsonNullable<Instant> lastAccessedAt = (userIsOwner && resourceIsFile)
                && resource.getLastAccessedAt() != null
                ? JsonNullable.of(resource.getLastAccessedAt()) : JsonNullable.undefined();
        final JsonNullable<Long> size = userIsOwner || resourceIsFile
                ? JsonNullable.of(resource.getSize()) : JsonNullable.undefined();
        final JsonNullable<String> sizeReadable = userIsOwner || resourceIsFile
                ? JsonNullable.of(resource.getHtmlSize()) : JsonNullable.undefined();
        final JsonNullable<Boolean> favorite = userIsOwner
                ? JsonNullable.of(resource.getFavorite()) : JsonNullable.undefined();

        return new MetadataResponse(resource.getType(), resource.getVisibility(), resource.getOwner(),
                resource.getCreatedAt(), lastAccessedAt, resource.getHtmlDescription(), size, sizeReadable, favorite);
    }

}

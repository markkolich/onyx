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

package onyx.components.aws.dynamodb.queries;

import com.google.common.collect.ImmutableList;
import onyx.entities.storage.aws.dynamodb.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;

import javax.annotation.Nullable;
import java.util.List;

import static com.google.common.base.Preconditions.checkNotNull;

public final class GetResource {

    private static final Logger LOG = LoggerFactory.getLogger(GetResource.class);

    private final String path_;

    public GetResource(
            final String path) {
        path_ = checkNotNull(path, "Resource path cannot be null.");
    }

    @Nullable
    public Resource run(
            final DynamoDbTable<Resource> resourceTable) {
        final QueryConditional queryConditional = QueryConditional.keyEqualTo(
                Key.builder()
                .partitionValue(path_)
                .build());

        final List<Resource> resources = resourceTable.query(queryConditional)
                .items()
                .stream()
                .collect(ImmutableList.toImmutableList());

        if (resources.isEmpty()) {
            LOG.debug("Found no resource at path: {}", path_);
            return null;
        } else if (resources.size() > 1) {
            LOG.error("Found more than one resource at path: {}", path_);
            return null;
        }

        return resources.iterator().next();
    }

}

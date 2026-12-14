/*
 * Copyright (c) 2026 Mark S. Kolich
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

import onyx.components.config.OnyxConfig;
import onyx.components.config.cache.LocalCacheConfig;
import onyx.components.storage.AssetManager;
import onyx.components.storage.CacheManager;
import onyx.components.storage.MetadataManager;
import onyx.components.storage.ResourceManager;
import onyx.components.storage.filter.UploadFilter;
import onyx.components.storage.sizer.cost.CostAnalyzer;
import onyx.controllers.api.AbstractOnyxApiController;
import onyx.entities.api.request.v1.UploadFileRequest;
import onyx.entities.authentication.Session;
import onyx.entities.storage.aws.dynamodb.Resource;
import onyx.exceptions.api.ApiBadRequestException;
import onyx.exceptions.api.ApiConflictException;
import onyx.exceptions.api.ApiForbiddenException;
import onyx.exceptions.api.ApiNotFoundException;
import onyx.exceptions.api.ApiUnprocessableEntityException;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Triple;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static onyx.util.PathUtils.splitNormalizedPathToElements;
import static onyx.util.UserUtils.userIsNotOwner;

public abstract class AbstractOnyxFileApiController extends AbstractOnyxApiController {

    private static final Logger LOG = LoggerFactory.getLogger(AbstractOnyxFileApiController.class);

    protected final AssetManager assetManager_;
    protected final CacheManager cacheManager_;
    protected final ResourceManager resourceManager_;
    protected final MetadataManager metadataManager_;

    protected final CostAnalyzer costAnalyzer_;

    protected final LocalCacheConfig localCacheConfig_;

    protected final UploadFilter uploadFilter_;

    protected AbstractOnyxFileApiController(
            final OnyxConfig onyxConfig,
            final LocalCacheConfig localCacheConfig,
            final AssetManager assetManager,
            final CacheManager cacheManager,
            final ResourceManager resourceManager,
            final MetadataManager metadataManager,
            final CostAnalyzer costAnalyzer,
            final UploadFilter uploadFilter) {
        super(onyxConfig);
        localCacheConfig_ = localCacheConfig;
        assetManager_ = assetManager;
        cacheManager_ = cacheManager;
        resourceManager_ = resourceManager;
        metadataManager_ = metadataManager;
        costAnalyzer_ = costAnalyzer;
        uploadFilter_ = uploadFilter;
    }

    /**
     * Rejects the upload if the normalized path matches any pattern in the configured upload filter
     * list. Throws a 422 Unprocessable Entity exception so the caller knows the filename itself is the problem,
     * not a size or conflict issue.
     */
    protected void checkAndHandleFilteredUpload(
            final String normalizedPath) {
        if (uploadFilter_.test(normalizedPath)) {
            throw new ApiUnprocessableEntityException("Filename matches a blocked/filtered pattern: "
                    + normalizedPath);
        }
    }

    /**
     * Checks for an existing resource at the normalized path. If one exists and overwrite is true,
     * deletes it (and its backing S3 object) to make way for the new upload, and returns it so
     * callers can carry forward fields (e.g., description) from the resource being replaced. If
     * one exists and overwrite is false, throws a 409 Conflict. Returns null if no resource exists
     * at the path.
     */
    @Nullable
    protected Resource fetchAndHandleExistingFile(
            final String normalizedPath,
            final Boolean overwrite) {
        final Resource file = resourceManager_.getResourceAtPath(normalizedPath);
        if (file != null && BooleanUtils.isTrue(overwrite)) {
            LOG.debug("Overwrite is true - skipping existing resource check: {}",
                    file.getPath());
            // Use permanent=false so that on a versioning-enabled S3 bucket a delete marker
            // is created rather than all versions being permanently wiped, preserving
            // recoverability in the event the subsequent upload fails.
            assetManager_.deleteResource(file, false);
            if (localCacheConfig_.localCacheEnabled()) {
                cacheManager_.deleteResourceFromCacheAsync(file);
            }

            // Unlike the asset itself, metadata is always fully purged here regardless - it's
            // disposable/regenerable derived data that would otherwise become
            // stale for whatever new content is about to be uploaded to this same path.
            metadataManager_.deleteAllMetadataForResourceAsync(file);
        } else if (file != null) {
            throw new ApiConflictException("File or other resource at path already exists: "
                    + normalizedPath);
        }

        return file;
    }

    /**
     * Recursively creates any missing parent directories along the given parent path. Directories
     * that already exist are left untouched. Throws a 400 if a path element exists but is not a
     * directory. Callers are responsible for only invoking this when recursive creation is desired.
     */
    protected void createParentDirectoriesIfNeeded(
            final String parentPath,
            final UploadFileRequest request,
            final Session session) {
        final List<Triple<String, String, String>> elements =
                splitNormalizedPathToElements(parentPath);

        for (final Triple<String, String, String> element : elements) {
            final String elementParentPath = element.getLeft();
            final String elementPath = element.getMiddle();

            final Resource elementParent = resourceManager_.getResourceAtPath(elementPath);
            if (elementParent == null) {
                final Resource newDirectory = new Resource.Builder()
                        .setPath(elementPath)
                        .setParent(elementParentPath)
                        .setDescription(StringUtils.EMPTY) // intentional
                        .setType(Resource.Type.DIRECTORY)
                        .setVisibility(request.getVisibility())
                        .setOwner(session.getUsername())
                        .setCreatedAt(Instant.now()) // now
                        .build();

                resourceManager_.createResource(newDirectory);
            } else if (!Resource.Type.DIRECTORY.equals(elementParent.getType())) {
                throw new ApiBadRequestException("Found no parent directory resource at path: "
                        + parentPath);
            }
        }
    }

    /**
     * Validates that the parent directory at the given path exists, is a directory, and is owned
     * by the authenticated user. Returns the parent {@link Resource} on success.
     */
    protected Resource validateAndGetParentDirectory(
            final String parentPath,
            final Session session) {
        final Resource parent = resourceManager_.getResourceAtPath(parentPath);
        if (parent == null) {
            throw new ApiNotFoundException("No parent directory resource at path: "
                    + parentPath);
        } else if (!Resource.Type.DIRECTORY.equals(parent.getType())) {
            throw new ApiBadRequestException("Found no parent directory resource at path: "
                    + parentPath);
        } else if (userIsNotOwner(parent, session)) {
            throw new ApiForbiddenException("Authenticated user is not the owner of parent directory: "
                    + parentPath);
        }

        return parent;
    }

    /**
     * Constructs a new file {@link Resource} from the given upload request, parent directory,
     * and owner session. The creation timestamp and cost are computed internally.
     *
     * <p>If the request does not specify a description and a resource being replaced (via
     * overwrite) is supplied, the description is carried forward from that existing resource
     * rather than being cleared.
     */
    protected Resource buildNewFileResource(
            final String normalizedPath,
            final Resource parent,
            @Nullable final Resource existingFile,
            final UploadFileRequest request,
            final Session session) {
        final Instant now = Instant.now();
        final BigDecimal cost = costAnalyzer_.computeResourceCost(request.getSize(), now);

        // Preserve the existing description on the file resource, if one exists.
        final String existingDescription = (existingFile != null)
                ? existingFile.getDescription() : StringUtils.EMPTY;
        final String description = StringUtils.defaultIfBlank(request.getDescription(),
                existingDescription);

        return new Resource.Builder()
                .setPath(normalizedPath)
                .setParent(parent.getPath())
                .setSize(request.getSize())
                .setDescription(StringUtils.trimToEmpty(description))
                .setType(Resource.Type.FILE)
                .setVisibility(request.getVisibility())
                .setOwner(session.getUsername())
                .setCreatedAt(now)
                .setLastAccessedAt(now)
                .setCost(cost)
                .build();
    }

}

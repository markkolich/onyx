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

package onyx.components.storage.cache;

import curacao.annotations.Component;
import curacao.annotations.Injectable;
import curacao.components.ComponentDestroyable;
import curacao.core.servlet.HttpStatus;
import io.netty.handler.codec.http.HttpHeaders;
import onyx.components.config.OnyxConfig;
import onyx.components.config.cache.LocalCacheConfig;
import onyx.components.storage.AssetManager;
import onyx.components.storage.CacheManager;
import onyx.components.storage.async.AsyncCacheThreadPool;
import onyx.entities.storage.aws.dynamodb.Resource;
import onyx.entities.storage.cache.CachedResourceToken;
import org.apache.commons.codec.digest.DigestUtils;
import org.asynchttpclient.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static com.google.common.base.Preconditions.checkNotNull;
import static onyx.util.FileUtils.humanReadableByteCountBin;
import static org.asynchttpclient.Dsl.asyncHttpClient;

@Component
public final class LocalCacheManager implements CacheManager, ComponentDestroyable {

    private static final Logger LOG = LoggerFactory.getLogger(LocalCacheManager.class);

    private final OnyxConfig onyxConfig_;
    private final LocalCacheConfig localCacheConfig_;

    private final AssetManager assetManager_;

    private final CachedResourceSigner cachedResourceSigner_;

    private final ExecutorService asyncCacheExecutorService_;

    private final AsyncHttpClient asyncHttpClient_;

    @Injectable
    public LocalCacheManager(
            final OnyxConfig onyxConfig,
            final LocalCacheConfig localCacheConfig,
            final AssetManager assetManager,
            final CachedResourceSigner cachedResourceSigner,
            final AsyncCacheThreadPool asyncCacheThreadPool) throws Exception {
        onyxConfig_ = onyxConfig;
        localCacheConfig_ = localCacheConfig;
        assetManager_ = assetManager;
        cachedResourceSigner_ = cachedResourceSigner;
        asyncCacheExecutorService_ = asyncCacheThreadPool.getExecutorService();

        // Create the local cache directory if it does not exist - but only if caching is
        // actually enabled; nothing reads from or writes to this directory otherwise.
        if (localCacheConfig_.localCacheEnabled()) {
            createCacheDirectoryIfDoesNotExist();
        }

        final long readTimeoutMs =
                localCacheConfig_.getLocalCacheDownloaderReadTimeout(TimeUnit.MILLISECONDS);
        final DefaultAsyncHttpClientConfig clientConfig = new DefaultAsyncHttpClientConfig.Builder()
                // Very long read timeout; intentional. This one is an inactivity timeout,
                // armed against the response future's last touch, so it only fires when bytes
                // genuinely stop arriving and a slow but healthy transfer keeps resetting it.
                .setReadTimeout(Duration.ofMillis(readTimeoutMs))
                // No request timeout, intentional. Unlike the read timeout this is a single
                // wall-clock deadline for the whole exchange, computed once when the request
                // starts and never refreshed, so it kills a download that is streaming
                // perfectly well the moment it elapses. The value has to be negative to
                // disable it: the client arms the timer for anything greater than -1, so
                // zero arms a deadline already in the past.
                .setRequestTimeout(Duration.ofMillis(-1L))
                .build();
        asyncHttpClient_ = asyncHttpClient(clientConfig);
    }

    @Override
    public boolean hasResourceInCache(
            final Resource resource) {
        checkNotNull(resource, "Resource cannot be null.");

        return hasResourceInCache(resource.getPath());
    }

    @Override
    public boolean hasResourceInCache(
            final String resourcePath) {
        checkNotNull(resourcePath, "Resource path cannot be null.");

        final Path cachedResource = generateCachedResourcePath(resourcePath);
        return Files.exists(cachedResource);
    }

    @Nullable
    @Override
    public URL getCachedDownloadUrlForResource(
            final Resource resource) throws Exception {
        checkNotNull(resource, "Resource cannot be null.");

        return getCachedDownloadUrlForResource(resource.getPath(), resource.getName());
    }

    @Nullable
    @Override
    public URL getCachedDownloadUrlForResource(
            final String resourcePath,
            final String resourceName) throws Exception {
        checkNotNull(resourcePath, "Resource path cannot be null.");
        checkNotNull(resourceName, "Resource name cannot be null.");

        final boolean hasResourceInCache = hasResourceInCache(resourcePath);
        if (!hasResourceInCache) {
            return null;
        }

        final long tokenValidityDurationInSeconds =
                localCacheConfig_.getLocalCacheTokenValidityDuration(TimeUnit.SECONDS);

        final CachedResourceToken cachedResourceToken = new CachedResourceToken.Builder()
                .setPath(resourcePath)
                .setCacheKey(getCacheKey(resourcePath))
                .setExpiry(Instant.now().plusSeconds(tokenValidityDurationInSeconds))
                .build();

        final String urlSafeSignedToken = cachedResourceSigner_.signCachedResourceToken(cachedResourceToken);

        final String signedTokenUrl = String.format("%s/static/cache/%s/%s", onyxConfig_.getViewSafeFullUri(),
                urlSafeSignedToken, resourceName);
        return URI.create(signedTokenUrl).toURL();
    }

    @Nonnull
    @Override
    public Path getCachedFileForResource(
            final Resource resource) {
        checkNotNull(resource, "Resource cannot be null.");

        return getCachedFileForResource(resource.getPath());
    }

    @Nonnull
    @Override
    public Path getCachedFileForResource(
            final String resourcePath) {
        checkNotNull(resourcePath, "Resource path cannot be null.");

        return generateCachedResourcePath(resourcePath);
    }

    @Override
    public void downloadResourceToCache(
            final Resource resource) {
        checkNotNull(resource, "Resource cannot be null.");

        final URL downloadUrl = assetManager_.getPresignedDownloadUrlForResource(resource);
        final Path cachedResource = generateCachedResourcePath(resource.getPath());

        try {
            final StreamedFileDownloadAsyncHandler handler =
                    new StreamedFileDownloadAsyncHandler(cachedResource);
            final ListenableFuture<Path> future = asyncHttpClient_.prepareGet(downloadUrl.toString())
                    .execute(handler);
            final Path downloaded = future.toCompletableFuture()
                    .exceptionally(t -> {
                        LOG.error("Failed to download resource cache file: {}", cachedResource, t);
                        return null;
                    })
                    .join();

            // The handler returns null for every failure - a non-200 response it aborted as
            // well as one that threw - and exceptionally() above recovers a failed future
            // into a successful one carrying that null, so join() does not throw and the
            // returned path is the only thing that says whether the file reached disk.
            // Logging success without checking it reports a cache entry never written.
            if (downloaded != null) {
                LOG.info("Successfully downloaded file to cache: {} -> {} ({})", resource.getPath(),
                        cachedResource, humanReadableByteCountBin(handler.getBytesWritten()));
            }
        } catch (final Exception e) {
            // The pre-signed URL is a working credential for the object, so it is not logged.
            LOG.error("Failed to download resource to cache: {}", resource.getPath(), e);
        }
    }

    @Override
    public void downloadResourceToCacheAsync(
            final Resource resource) {
        checkNotNull(resource, "Resource cannot be null.");

        asyncCacheExecutorService_.submit(() -> downloadResourceToCache(resource));
    }

    @Override
    public void deleteResourceFromCache(
            final Resource resource) {
        checkNotNull(resource, "Resource cannot be null.");

        final Path cachedResource = generateCachedResourcePath(resource.getPath());
        try {
            // Delete the file in the cache if it exists.
            if (Files.exists(cachedResource)) {
                Files.delete(cachedResource);

                LOG.info("Successfully deleted file from cache: {} -> {}", resource.getPath(),
                        cachedResource);
            }
        } catch (final Exception e) {
            LOG.warn("Failed to delete cached resource: {}: {}", resource.getPath(),
                    cachedResource, e);
        }
    }

    @Override
    public void deleteResourceFromCacheAsync(
            final Resource resource) {
        checkNotNull(resource, "Resource cannot be null.");

        asyncCacheExecutorService_.submit(() -> deleteResourceFromCache(resource));
    }

    @Override
    public void destroy() throws Exception {
        asyncHttpClient_.close();
    }

    /**
     * Attempt to auto-create the local cache directory. If the creation fails for any
     * reason, move on with a warning as this won't impact operation of the app. If the
     * cache directory does not exist, resource caching won't work, but the service will
     * continue to hum along just fine.
     *
     * <p>Deliberately doesn't check {@link Files#notExists} first - {@link
     * Files#createDirectories} already treats an existing directory as success on its
     * own, and a separate check-then-create introduces a race (e.g., against a mount
     * or tmpfiles rule creating the same directory concurrently at boot) that can throw
     * {@link java.nio.file.FileAlreadyExistsException} even though the directory ends
     * up existing exactly as intended.
     */
    private void createCacheDirectoryIfDoesNotExist() {
        final Path localCacheDir = localCacheConfig_.getLocalCacheDirectory();

        try {
            Files.createDirectories(localCacheDir);
        } catch (final Exception e) {
            LOG.warn("Failed to auto-create resource cache directory: {}", localCacheDir, e);
        }
    }

    /**
     * Builds & resolves a resource path into its hashed cache file equivalent.
     * This method does not check if the resulting {@link Path} exists.
     */
    private Path generateCachedResourcePath(
            final String resourcePath) {
        final Path localCacheDir = localCacheConfig_.getLocalCacheDirectory();

        final String hashedResourceName = getCacheKey(resourcePath);
        return localCacheDir.resolve(hashedResourceName);
    }

    /**
     * SHA-256 hash the resource path; this should provide enough URL-safe
     * uniqueness that there should not be any per-path conflicts when used
     * in a URL or in the name of a file on disk.
     */
    private String getCacheKey(
            final String resourcePath) {
        return DigestUtils.sha256Hex(resourcePath);
    }

    /**
     * An {@link AsyncHandler} implementation that streams a file download directly to disk,
     * buffering very little in memory.
     */
    private static final class StreamedFileDownloadAsyncHandler implements AsyncHandler<Path> {

        private static final Logger LOG = LoggerFactory.getLogger(StreamedFileDownloadAsyncHandler.class);

        private final Path filePath_;
        private final Path tempFilePath_;
        private final OutputStream os_;

        private volatile boolean failed_;

        private final AtomicLong bytesWritten_;

        private StreamedFileDownloadAsyncHandler(
                final Path filePath) throws Exception {
            filePath_ = filePath;
            tempFilePath_ = filePath.resolveSibling(filePath.getFileName() + "-"
                    + UUID.randomUUID() + ".tmp");
            os_ = Files.newOutputStream(tempFilePath_);
            failed_ = false;
            bytesWritten_ = new AtomicLong(0L);
        }

        @Override
        public State onStatusReceived(
                final HttpResponseStatus responseStatus) throws Exception {
            if (responseStatus.getStatusCode() != HttpStatus.SC_OK) {
                // Aborting here completes the future normally with the null from onCompleted
                // rather than exceptionally, so without this the whole failure - an expired
                // pre-signed URL, a 5xx from S3 - would leave no trace in the log at all.
                LOG.error("Refusing to cache non-200 response ({}) for local cache file: {}",
                        responseStatus.getStatusCode(), filePath_);

                failed_ = true;
                closeAndCleanup();
                return State.ABORT;
            }

            return State.CONTINUE;
        }

        @Override
        public State onHeadersReceived(
                final HttpHeaders headers) throws Exception {
            return State.CONTINUE;
        }

        @Override
        public State onBodyPartReceived(
                final HttpResponseBodyPart bodyPart) throws Exception {
            if (failed_) {
                return State.ABORT;
            }

            // Held in a local because getBodyPartBytes() copies the body part's bytes out
            // of the underlying buffer on every call.
            final byte[] bodyPartBytes = bodyPart.getBodyPartBytes();

            os_.write(bodyPartBytes);
            bytesWritten_.addAndGet(bodyPartBytes.length);

            return State.CONTINUE;
        }

        @Override
        public void onThrowable(
                final Throwable t) {
            failed_ = true;
            LOG.error("Failed to write local cache file from async stream: {}", filePath_, t);
            closeAndCleanup();
        }

        @Nullable
        @Override
        public Path onCompleted() throws Exception {
            if (failed_) {
                closeAndCleanup();
                return null;
            }

            os_.close();
            Files.move(tempFilePath_, filePath_, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);

            return filePath_;
        }

        public long getBytesWritten() {
            return bytesWritten_.get();
        }

        private void closeAndCleanup() {
            try {
                os_.close();
            } catch (final Exception e) {
                LOG.warn("Failed to close output stream for cached resource: {}", filePath_, e);
            }

            try {
                Files.deleteIfExists(tempFilePath_);
            } catch (final Exception e) {
                LOG.warn("Failed to delete partial cache file: {}", tempFilePath_, e);
            }
        }

    }

}

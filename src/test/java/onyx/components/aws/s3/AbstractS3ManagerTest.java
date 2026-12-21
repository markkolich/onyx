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

package onyx.components.aws.s3;

import onyx.components.config.aws.AwsConfig;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsResponse;
import software.amazon.awssdk.services.s3.model.ObjectVersion;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Guards the exact-key filter in {@link AbstractS3Manager#listAllObjectVersions(String, String)}.
 *
 * <p>S3's ListObjectVersions only filters by prefix, and an object's key is a prefix of its own
 * siblings, so a listing for "foobar/baz.txt" also returns versions of "foobar/baz.txt.bak" and
 * "foobar/baz.txt2". The only caller is a permanent, irreversible delete, which is why the
 * filter has a test of its own.
 */
public final class AbstractS3ManagerTest {

    private static final String BUCKET = "foobar-bucket";

    private static final String KEY = "foobar/baz.txt";
    private static final String SIBLING_KEY = "foobar/baz.txt.bak";
    private static final String OTHER_SIBLING_KEY = "foobar/baz.txt2";

    private final S3Client s3_;
    private final AbstractS3Manager manager_;

    public AbstractS3ManagerTest() {
        s3_ = Mockito.mock(S3Client.class);

        final OnyxS3Client onyxS3Client = Mockito.mock(OnyxS3Client.class);
        Mockito.when(onyxS3Client.getS3Client()).thenReturn(s3_);

        manager_ = new TestS3Manager(Mockito.mock(AwsConfig.class), onyxS3Client);
    }

    @Test
    public void listAllObjectVersionsIgnoresSiblingKeysAcrossPagesTest() {
        stubTwoPagesOfVersions();

        final List<ObjectVersion> versions = manager_.listAllObjectVersions(BUCKET, KEY);

        // Both versions of the exact key, from both pages, and neither sibling.
        assertEquals(2, versions.size());
        assertEquals(KEY, versions.get(0).key());
        assertEquals("v1", versions.get(0).versionId());
        assertEquals(KEY, versions.get(1).key());
        assertEquals("v2", versions.get(1).versionId());
    }

    @Test
    public void deleteAllObjectVersionsDeletesOnlyTheExactKeyTest() {
        stubTwoPagesOfVersions();

        manager_.deleteAllObjectVersions(BUCKET, KEY);

        final ArgumentCaptor<DeleteObjectRequest> captor =
                ArgumentCaptor.forClass(DeleteObjectRequest.class);
        Mockito.verify(s3_, Mockito.times(2)).deleteObject(captor.capture());

        final List<DeleteObjectRequest> deletes = captor.getAllValues();
        assertEquals(KEY, deletes.get(0).key());
        assertEquals("v1", deletes.get(0).versionId());
        assertEquals(KEY, deletes.get(1).key());
        assertEquals("v2", deletes.get(1).versionId());
    }

    /**
     * Two pages, each holding one version of the exact key alongside a sibling's version, so a
     * missing filter cannot pass by only reading the first page.
     */
    private void stubTwoPagesOfVersions() {
        final ObjectVersion keyV1 = ObjectVersion.builder()
                .key(KEY)
                .versionId("v1")
                .build();
        final ObjectVersion keyV2 = ObjectVersion.builder()
                .key(KEY)
                .versionId("v2")
                .build();
        final ObjectVersion sibling = ObjectVersion.builder()
                .key(SIBLING_KEY)
                .versionId("s1")
                .build();
        final ObjectVersion otherSibling =
                ObjectVersion.builder()
                .key(OTHER_SIBLING_KEY)
                .versionId("s2")
                .build();

        final ListObjectVersionsResponse firstPage = ListObjectVersionsResponse.builder()
                .versions(keyV1, sibling)
                .isTruncated(true)
                .nextKeyMarker(SIBLING_KEY)
                .nextVersionIdMarker("s1")
                .build();

        final ListObjectVersionsResponse secondPage = ListObjectVersionsResponse.builder()
                .versions(keyV2, otherSibling)
                .isTruncated(false)
                .build();

        Mockito.when(s3_.listObjectVersions(Mockito.any(ListObjectVersionsRequest.class)))
                .thenReturn(firstPage, secondPage);
    }

    /**
     * {@link AbstractS3Manager} has no abstract members; this exists only to reach its
     * protected methods without standing up a full manager implementation.
     */
    private static final class TestS3Manager extends AbstractS3Manager {

        private TestS3Manager(
                final AwsConfig awsConfig,
                final OnyxS3Client onyxS3Client) {
            super(awsConfig, onyxS3Client);
        }

    }

}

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

package onyx.mappers.response.exceptions;

import com.google.common.collect.ImmutableListMultimap;
import curacao.context.CuracaoContext;
import curacao.core.servlet.AsyncContext;
import curacao.core.servlet.HttpResponse;
import curacao.exceptions.async.AsyncException;
import curacao.exceptions.requests.ServiceUnavailableException;
import curacao.exceptions.routing.MethodNotSupportedException;
import curacao.exceptions.routing.PathNotFoundException;
import curacao.freemarker.entities.FreeMarkerContent;
import curacao.freemarker.mappers.AbstractFreeMarkerContentResponseMapper;
import onyx.AbstractOnyxTest;
import onyx.components.authentication.CookieManager;
import onyx.components.config.authentication.SessionConfig;
import onyx.components.freemarker.FreeMarkerContentRenderer;
import onyx.components.freemarker.OnyxFreeMarkerConfig;
import onyx.components.security.OnyxStringSigner;
import onyx.exceptions.resource.ResourceForbiddenException;
import onyx.exceptions.resource.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static onyx.mappers.response.exceptions.helpers.ErrorPageHelper.newErrorPage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class ErrorPageResponseMappersTest extends AbstractOnyxTest {

    private final FreeMarkerContentRenderer fmcRenderer_;

    public ErrorPageResponseMappersTest() throws Exception {
        final OnyxFreeMarkerConfig onyxFreeMarkerConfig = new OnyxFreeMarkerConfig(servletContext_);
        fmcRenderer_ = new FreeMarkerContentRenderer(onyxConfig_, Mockito.mock(SessionConfig.class),
                onyxFreeMarkerConfig);
    }

    @Test
    public void unexpectedFailureRendersThe500PageTest() throws Exception {
        final String html = render(newThrowableMapper(), new IllegalStateException("Unexpected state"), 500);

        assertTrue(html.contains("500 Internal Server Error</h2>"), html);
        assertFalse(html.contains("Unexpected state"), html);
    }

    @Test
    public void timeoutRendersThe500PageTest() throws Exception {
        final AsyncException.WithTimeout timeout = new AsyncException.WithTimeout(
                "Async context not completed within timeout: GET /search", Mockito.mock(CuracaoContext.class));

        final String html = render(newThrowableMapper(), timeout, 500);

        assertTrue(html.contains("500 Internal Server Error</h2>"), html);
    }

    @Test
    public void awsServiceErrorRendersThe502PageTest() throws Exception {
        final S3Exception exception = (S3Exception) S3Exception.builder()
                .message("Slow Down")
                .statusCode(503)
                .build();

        final String html = render(newSdkExceptionMapper(), exception, 502);

        assertTrue(html.contains("502 Bad Gateway</h2>"), html);
        assertFalse(html.contains("Slow Down"), html);
    }

    @Test
    public void awsClientErrorRendersThe502PageTest() throws Exception {
        final SdkClientException exception = SdkClientException.create("Connection pool shut down");

        final String html = render(newSdkExceptionMapper(), exception, 502);

        assertTrue(html.contains("502 Bad Gateway</h2>"), html);
        assertFalse(html.contains("Connection pool shut down"), html);
    }

    @Test
    public void methodNotAllowedRendersThe500PageTest() throws Exception {
        final MethodNotSupportedException exception = new MethodNotSupportedException(
                ImmutableListMultimap.of("Allow", "GET"), "HTTP method not supported: PATCH /api/v1/me");

        final String html = render(newCuracaoExceptionMapper(), exception, 500);

        assertTrue(html.contains("500 Internal Server Error</h2>"), html);
        assertFalse(html.contains("PATCH"), html);
    }

    @Test
    public void serviceUnavailableRendersThe503PageTest() throws Exception {
        final ServiceUnavailableException exception =
                new ServiceUnavailableException("Shutting down; not accepting requests.");

        final String html = render(newServiceUnavailableMapper(), exception, 503);

        assertTrue(html.contains("503 Service Unavailable</h2>"), html);
        assertFalse(html.contains("Shutting down"), html);
    }

    @Test
    public void pathNotFoundRendersThe404PageTest() throws Exception {
        final PathNotFoundException exception = new PathNotFoundException("No route for: GET /api/v1/nope");

        final String html = render(new PathNotFoundExceptionResponseMapper(fmcRenderer_), exception, 404);

        assertTrue(html.contains("404 Not Found</h2>"), html);
        assertTrue(html.contains("- Not Found</title>"), html);
        assertTrue(html.contains("/login\">login</a>"), html);
        assertFalse(html.contains("/api/v1/nope"), html);
    }

    @Test
    public void resourceNotFoundRendersThe404PageTest() throws Exception {
        final ResourceNotFoundExceptionResponseMapper mapper = new ResourceNotFoundExceptionResponseMapper(
                fmcRenderer_, Mockito.mock(CookieManager.class), Mockito.mock(OnyxStringSigner.class));

        final String html = render(mapper, new ResourceNotFoundException("Resource not found: /mark/x"), 404);

        assertTrue(html.contains("404 Not Found</h2>"), html);
    }

    @Test
    public void resourceForbiddenRendersThe403PageTest() throws Exception {
        final ResourceForbiddenExceptionResponseMapper mapper =
                new ResourceForbiddenExceptionResponseMapper(fmcRenderer_);

        final String html = render(mapper, new ResourceForbiddenException("Forbidden: /mark/x"), 403);

        assertTrue(html.contains("403 Forbidden</h2>"), html);
        assertTrue(html.contains("- Forbidden</title>"), html);
    }

    @Test
    public void statusWithoutAReasonShowsTheStatusAloneTest() throws Exception {
        final FreeMarkerContent content = newErrorPage(418);
        assertEquals(418, content.getStatus());

        final String html = fmcRenderer_.contentToString(content);

        assertTrue(html.contains("<h2>418</h2>"), html);
        assertTrue(html.contains("- 418</title>"), html);
    }

    private ThrowableResponseMapper newThrowableMapper() {
        return new ThrowableResponseMapper(fmcRenderer_);
    }

    private CuracaoExceptionResponseMapper newCuracaoExceptionMapper() {
        return new CuracaoExceptionResponseMapper(fmcRenderer_);
    }

    private ServiceUnavailableExceptionResponseMapper newServiceUnavailableMapper() {
        return new ServiceUnavailableExceptionResponseMapper(fmcRenderer_);
    }

    private SdkExceptionResponseMapper newSdkExceptionMapper() {
        return new SdkExceptionResponseMapper(fmcRenderer_);
    }

    /**
     * Renders the exception, checking it's sent as HTML with the status: a template that fails to render is a 500
     * in plain text, so the page's heading is what shows the template rendered.
     */
    private static <T extends Throwable> String render(
            final AbstractFreeMarkerContentResponseMapper<T> mapper,
            final T exception,
            final int status) throws Exception {
        final ByteArrayOutputStream os = new ByteArrayOutputStream();
        final HttpResponse response = Mockito.mock(HttpResponse.class);
        Mockito.when(response.getOutputStream()).thenReturn(os);

        mapper.render(Mockito.mock(AsyncContext.class), response, exception);

        Mockito.verify(response).setStatus(status);
        Mockito.verify(response).setContentType(Mockito.startsWith("text/html"));

        return os.toString(StandardCharsets.UTF_8);
    }

}

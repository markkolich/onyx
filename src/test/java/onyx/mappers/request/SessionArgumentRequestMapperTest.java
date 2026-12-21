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

package onyx.mappers.request;

import com.google.common.collect.ImmutableList;
import com.google.common.net.HttpHeaders;
import curacao.context.CuracaoContext;
import curacao.core.servlet.HttpCookie;
import curacao.core.servlet.HttpRequest;
import onyx.AbstractOnyxTest;
import onyx.components.authentication.SessionManager;
import onyx.components.authentication.api.ApiKeyManager;
import onyx.entities.authentication.Session;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static onyx.components.authentication.CookieManager.SESSION_COOKIE_NAME;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

public final class SessionArgumentRequestMapperTest extends AbstractOnyxTest {

    private final ApiKeyManager apiKeyManager_;
    private final SessionManager sessionManager_;

    private final HttpRequest request_;
    private final CuracaoContext context_;

    private final Session session_;

    private final SessionArgumentRequestMapper mapper_;

    public SessionArgumentRequestMapperTest() throws Exception {
        apiKeyManager_ = Mockito.mock(ApiKeyManager.class);
        sessionManager_ = Mockito.mock(SessionManager.class);
        request_ = Mockito.mock(HttpRequest.class);
        context_ = Mockito.mock(CuracaoContext.class);
        session_ = Mockito.mock(Session.class);
        mapper_ = new SessionArgumentRequestMapper(apiKeyManager_, sessionManager_);

        Mockito.when(context_.getRequest()).thenReturn(request_);
    }

    @Test
    public void apiKeyInTheOnyxSchemeAuthenticatesTest() throws Exception {
        Mockito.when(request_.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn("Onyx foobar");
        Mockito.when(apiKeyManager_.getSessionForApiKey("foobar")).thenReturn(session_);

        assertSame(session_, mapper_.resolve(null, context_));

        Mockito.verify(context_).setProperty(SESSION_COOKIE_NAME, session_);
        Mockito.verifyNoInteractions(sessionManager_);
    }

    @Test
    public void headerInAnyOtherSchemeIsNeverTriedAsAnApiKeyTest() throws Exception {
        final String[] notOnyxScheme = {
            "Basic Zm9vOmJhcg==",
            "Bearer foobar",
            "foobar",
            "onyx foobar",
            "ONYX foobar",
            "Onyx",
        };

        for (final String header : notOnyxScheme) {
            Mockito.when(request_.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn(header);

            assertNull(mapper_.resolve(null, context_), header);
        }

        Mockito.verifyNoInteractions(apiKeyManager_);
    }

    @Test
    public void onyxSchemeWithNoKeyIsNotTriedTest() throws Exception {
        for (final String header : new String[] {"Onyx ", "Onyx    "}) {
            Mockito.when(request_.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn(header);

            assertNull(mapper_.resolve(null, context_), header);
        }

        Mockito.verifyNoInteractions(apiKeyManager_);
    }

    @Test
    public void headerInAnotherSchemeStillFallsBackToTheSessionCookieTest() throws Exception {
        Mockito.when(request_.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn("Basic Zm9vOmJhcg==");
        withSessionCookie("signed-foobar");
        Mockito.when(sessionManager_.extractSignedSession("signed-foobar")).thenReturn(session_);

        assertSame(session_, mapper_.resolve(null, context_));

        Mockito.verifyNoInteractions(apiKeyManager_);
    }

    @Test
    public void rejectedApiKeyStillFallsBackToTheSessionCookieTest() throws Exception {
        Mockito.when(request_.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn("Onyx foobar");
        withSessionCookie("signed-foobar");
        Mockito.when(sessionManager_.extractSignedSession("signed-foobar")).thenReturn(session_);

        assertSame(session_, mapper_.resolve(null, context_));

        Mockito.verify(apiKeyManager_).getSessionForApiKey("foobar");
    }

    @Test
    public void noHeaderAndNoCookieIsNoSessionTest() throws Exception {
        assertNull(mapper_.resolve(null, context_));

        Mockito.verifyNoInteractions(apiKeyManager_);
        Mockito.verifyNoInteractions(sessionManager_);
    }

    private void withSessionCookie(
            final String value) {
        final HttpCookie cookie = Mockito.mock(HttpCookie.class);
        Mockito.when(cookie.getName()).thenReturn(SESSION_COOKIE_NAME);
        Mockito.when(cookie.getValue()).thenReturn(value);
        Mockito.when(request_.getCookies()).thenReturn(ImmutableList.of(cookie));
    }

}

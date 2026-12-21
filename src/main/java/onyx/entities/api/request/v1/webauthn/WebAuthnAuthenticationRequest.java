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

package onyx.entities.api.request.v1.webauthn;

import javax.annotation.Nullable;
import java.time.Instant;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * A passkey login begun and not yet finished: signed into the {@code requestId} that
 * {@code /api/v1/webauthn/login/begin} returns, and read back from it by
 * {@code /api/v1/webauthn/login/finish} until it expires.
 */
public record WebAuthnAuthenticationRequest(
        String id,
        @Nullable String username,
        String challenge,
        String assertionRequestJson,
        Instant expiry) {

    public WebAuthnAuthenticationRequest {
        checkNotNull(id, "WebAuthn authentication request ID cannot be null.");
        checkNotNull(challenge, "WebAuthn authentication request challenge cannot be null.");
        checkNotNull(assertionRequestJson, "WebAuthn authentication request assertion request cannot be null.");
        checkNotNull(expiry, "WebAuthn authentication request expiry cannot be null.");
    }

}

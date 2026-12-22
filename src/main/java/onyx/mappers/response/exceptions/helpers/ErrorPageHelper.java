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

package onyx.mappers.response.exceptions.helpers;

import com.google.common.collect.ImmutableMap;
import curacao.freemarker.entities.FreeMarkerContent;
import onyx.components.freemarker.OnyxFreeMarkerContent;

import java.util.Map;

import static curacao.core.servlet.HttpStatus.SC_BAD_GATEWAY;
import static curacao.core.servlet.HttpStatus.SC_BAD_REQUEST;
import static curacao.core.servlet.HttpStatus.SC_CONFLICT;
import static curacao.core.servlet.HttpStatus.SC_FORBIDDEN;
import static curacao.core.servlet.HttpStatus.SC_GATEWAY_TIMEOUT;
import static curacao.core.servlet.HttpStatus.SC_GONE;
import static curacao.core.servlet.HttpStatus.SC_INTERNAL_SERVER_ERROR;
import static curacao.core.servlet.HttpStatus.SC_METHOD_NOT_ALLOWED;
import static curacao.core.servlet.HttpStatus.SC_NOT_ACCEPTABLE;
import static curacao.core.servlet.HttpStatus.SC_NOT_FOUND;
import static curacao.core.servlet.HttpStatus.SC_NOT_IMPLEMENTED;
import static curacao.core.servlet.HttpStatus.SC_PRECONDITION_FAILED;
import static curacao.core.servlet.HttpStatus.SC_REQUEST_ENTITY_TOO_LARGE;
import static curacao.core.servlet.HttpStatus.SC_REQUEST_TIMEOUT;
import static curacao.core.servlet.HttpStatus.SC_REQUEST_URI_TOO_LONG;
import static curacao.core.servlet.HttpStatus.SC_SERVICE_UNAVAILABLE;
import static curacao.core.servlet.HttpStatus.SC_TOO_MANY_REQUESTS;
import static curacao.core.servlet.HttpStatus.SC_UNAUTHORIZED;
import static curacao.core.servlet.HttpStatus.SC_UNPROCESSABLE_CONTENT;
import static curacao.core.servlet.HttpStatus.SC_UNSUPPORTED_MEDIA_TYPE;

/**
 * Builds the one HTML error page, {@code templates/errors/error.ftl}, for a status: the page shows the status and
 * its reason phrase, and the response is sent with that status.
 */
public final class ErrorPageHelper {

    private static final String STATUS_CODE_ATTR = "statusCode";
    private static final String REASON_ATTR = "reason";

    private static final String TEMPLATE = "templates/errors/error.ftl";

    /**
     * The reason phrase of each status an error page is sent with, as RFC 9110 words it. A status not listed here
     * still gets its page, showing the status alone.
     */
    private static final Map<Integer, String> REASONS = ImmutableMap.<Integer, String>builder()
            .put(SC_BAD_REQUEST, "Bad Request")
            .put(SC_UNAUTHORIZED, "Unauthorized")
            .put(SC_FORBIDDEN, "Forbidden")
            .put(SC_NOT_FOUND, "Not Found")
            .put(SC_METHOD_NOT_ALLOWED, "Method Not Allowed")
            .put(SC_NOT_ACCEPTABLE, "Not Acceptable")
            .put(SC_REQUEST_TIMEOUT, "Request Timeout")
            .put(SC_CONFLICT, "Conflict")
            .put(SC_GONE, "Gone")
            .put(SC_PRECONDITION_FAILED, "Precondition Failed")
            .put(SC_REQUEST_ENTITY_TOO_LARGE, "Content Too Large")
            .put(SC_REQUEST_URI_TOO_LONG, "URI Too Long")
            .put(SC_UNSUPPORTED_MEDIA_TYPE, "Unsupported Media Type")
            .put(SC_UNPROCESSABLE_CONTENT, "Unprocessable Content")
            .put(SC_TOO_MANY_REQUESTS, "Too Many Requests")
            .put(SC_INTERNAL_SERVER_ERROR, "Internal Server Error")
            .put(SC_NOT_IMPLEMENTED, "Not Implemented")
            .put(SC_BAD_GATEWAY, "Bad Gateway")
            .put(SC_SERVICE_UNAVAILABLE, "Service Unavailable")
            .put(SC_GATEWAY_TIMEOUT, "Gateway Timeout")
            .build();

    private ErrorPageHelper() {
    }

    public static FreeMarkerContent newErrorPage(
            final int status) {
        final String reason = REASONS.getOrDefault(status, "");

        return OnyxFreeMarkerContent.newHtmlBuilder(TEMPLATE, status)
                .withAttr(STATUS_CODE_ATTR, status)
                .withAttr(REASON_ATTR, reason)
                .build();
    }

}

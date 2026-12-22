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

import curacao.annotations.Injectable;
import curacao.annotations.Mapper;
import curacao.core.servlet.AsyncContext;
import curacao.core.servlet.HttpResponse;
import curacao.freemarker.entities.FreeMarkerContent;
import curacao.freemarker.mappers.AbstractFreeMarkerContentResponseMapper;
import onyx.components.freemarker.FreeMarkerContentRenderer;

import javax.annotation.Nonnull;

import static curacao.core.servlet.HttpStatus.SC_INTERNAL_SERVER_ERROR;
import static onyx.mappers.response.exceptions.helpers.ErrorPageHelper.newErrorPage;

/**
 * Renders the generic 500 page for any exception no more specific mapper takes, where Curacao would send an empty
 * 500: a controller's unexpected failure, or a request that timed out. An API controller throws an
 * {@code OnyxApiException}, which its own mapper sends as JSON, and an exception with a status of its own goes to
 * {@code CuracaoExceptionResponseMapper}.
 */
@Mapper
public final class ThrowableResponseMapper
        extends AbstractFreeMarkerContentResponseMapper<Throwable> {

    @Injectable
    public ThrowableResponseMapper(
            @Nonnull final FreeMarkerContentRenderer fmcRenderer) {
        super(fmcRenderer);
    }

    @Override
    public void render(
            final AsyncContext context,
            final HttpResponse response,
            @Nonnull final Throwable entity) throws Exception {
        final FreeMarkerContent content = newErrorPage(SC_INTERNAL_SERVER_ERROR);

        renderFreeMarkerContent(response, content);
    }

}

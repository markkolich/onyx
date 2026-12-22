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
import software.amazon.awssdk.core.exception.SdkException;

import javax.annotation.Nonnull;

import static curacao.core.servlet.HttpStatus.SC_BAD_GATEWAY;
import static onyx.mappers.response.exceptions.helpers.ErrorPageHelper.newErrorPage;

/**
 * Renders the 502 page for any AWS SDK error: {@link SdkException} is the root of the SDK's exceptions, so this
 * takes both an error AWS answered with ({@code AwsServiceException}, e.g. an {@code S3Exception}) and a call AWS
 * never answered ({@code SdkClientException}: a network failure, a timeout, a client already shut down). A
 * {@code NoSuchKeyException} that Onyx catches itself never gets here.
 */
@Mapper
public final class SdkExceptionResponseMapper
        extends AbstractFreeMarkerContentResponseMapper<SdkException> {

    @Injectable
    public SdkExceptionResponseMapper(
            @Nonnull final FreeMarkerContentRenderer fmcRenderer) {
        super(fmcRenderer);
    }

    @Override
    public void render(
            final AsyncContext context,
            final HttpResponse response,
            @Nonnull final SdkException entity) throws Exception {
        final FreeMarkerContent content = newErrorPage(SC_BAD_GATEWAY);

        renderFreeMarkerContent(response, content);
    }

}

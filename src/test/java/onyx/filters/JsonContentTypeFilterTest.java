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

package onyx.filters;

import com.google.common.collect.ImmutableList;
import com.google.common.net.HttpHeaders;
import com.google.common.reflect.ClassPath;
import curacao.annotations.Route;
import curacao.annotations.parameters.RequestBody;
import curacao.context.CuracaoContext;
import curacao.core.servlet.HttpRequest;
import curacao.filters.CuracaoRequestFilter;
import onyx.exceptions.api.ApiUnsupportedMediaTypeException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class JsonContentTypeFilterTest {

    private static final JsonContentTypeFilter FILTER = new JsonContentTypeFilter();

    private static final String API_CONTROLLERS_PACKAGE = "onyx.controllers.api.v1";

    @Test
    public void letsJsonThroughTest() {
        for (final String contentType : new String[] {"application/json", "application/json; charset=utf-8",
                "Application/JSON"}) {
            assertDoesNotThrow(() -> FILTER.filter(context(contentType)), contentType);
        }
    }

    /**
     * What a form or a simple cross-site request can send, and anything that isn't a media type.
     */
    @Test
    public void refusesAnythingElseTest() {
        for (final String contentType : new String[] {"text/plain", "application/x-www-form-urlencoded",
                "multipart/form-data; boundary=foobar", "not a media type", ""}) {
            final ApiUnsupportedMediaTypeException e = assertThrows(ApiUnsupportedMediaTypeException.class,
                    () -> FILTER.filter(context(contentType)), contentType);
            assertEquals(415, e.getStatus());
            assertEquals("Content-Type: application/json required.", e.getMessage());
        }

        assertThrows(ApiUnsupportedMediaTypeException.class, () -> FILTER.filter(context(null)));
    }

    /**
     * Every API route that binds a request record from its body lists the filter, so a new one can't leave
     * it out. A body read as form fields ({@code @RequestBody("field") String}, as the passkey finish routes
     * do) isn't JSON and doesn't.
     */
    @Test
    public void everyRouteTakingARequestRecordListsItTest() throws Exception {
        final ImmutableList.Builder<String> missing = ImmutableList.builder();
        int routes = 0;
        final ClassLoader classLoader = JsonContentTypeFilterTest.class.getClassLoader();
        final ClassPath classPath = ClassPath.from(classLoader);
        final Set<ClassPath.ClassInfo> controllers = classPath.getTopLevelClasses(API_CONTROLLERS_PACKAGE);
        for (final ClassPath.ClassInfo info : controllers) {
            final Class<?> controller = info.load();
            final Method[] methods = controller.getDeclaredMethods();
            for (final Method method : methods) {
                final Route route = method.getAnnotation(Route.class);
                if (route == null || !takesARequestRecord(method)) {
                    continue;
                }

                routes++;
                final List<Class<? extends CuracaoRequestFilter>> filters = Arrays.asList(route.filters());
                if (!filters.contains(JsonContentTypeFilter.class)) {
                    missing.add(info.getSimpleName() + "." + method.getName());
                }
            }
        }

        assertTrue(routes > 0, "Found no route that takes a request record in " + API_CONTROLLERS_PACKAGE);
        assertEquals(List.of(), missing.build());
    }

    private static boolean takesARequestRecord(
            final Method method) {
        final Parameter[] parameters = method.getParameters();
        for (final Parameter parameter : parameters) {
            if (parameter.isAnnotationPresent(RequestBody.class) && parameter.getType().isRecord()) {
                return true;
            }
        }

        return false;
    }

    private static CuracaoContext context(
            @Nullable final String contentType) {
        final HttpRequest request = Mockito.mock(HttpRequest.class);
        Mockito.when(request.getHeader(HttpHeaders.CONTENT_TYPE)).thenReturn(contentType);
        final CuracaoContext context = Mockito.mock(CuracaoContext.class);
        Mockito.when(context.getRequest()).thenReturn(request);

        return context;
    }

}

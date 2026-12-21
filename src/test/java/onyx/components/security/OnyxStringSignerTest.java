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

package onyx.components.security;

import onyx.AbstractOnyxTest;
import org.junit.jupiter.api.Test;

import static onyx.components.security.OnyxStringSigner.abbreviateForLog;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class OnyxStringSignerTest extends AbstractOnyxTest {

    private static final char ESCAPE = 27;
    private static final char DELETE = 127;

    public OnyxStringSignerTest() throws Exception {
    }

    @Test
    public void shortPrintableStringIsLeftAloneTest() {
        assertEquals("foobar", abbreviateForLog("foobar"));
        assertEquals("", abbreviateForLog(""));
        assertNull(abbreviateForLog(null));
    }

    @Test
    public void onlyTheStartOfALongStringIsKeptTest() {
        final String abbreviated = abbreviateForLog("foobar".repeat(100));

        assertEquals("foobarfoobarfoobarfoobarfoo...", abbreviated);
        assertEquals(30, abbreviated.length());
    }

    @Test
    public void lineBreaksAndEscapeSequencesAreReplacedTest() {
        assertEquals("foo?bar??baz", abbreviateForLog("foo\nbar\r\tbaz"));
        assertEquals("foo?[31mbar", abbreviateForLog("foo" + ESCAPE + "[31mbar"));
        assertEquals("foo?bar", abbreviateForLog("foo" + DELETE + "bar"));
    }

    @Test
    public void lineBreakInTheStartOfALongStringIsReplacedTest() {
        final String abbreviated = abbreviateForLog("foo\nbar" + "foobar".repeat(10));

        assertEquals("foo?barfoobarfoobarfoobarfo...", abbreviated);
    }

    @Test
    public void anythingOutsidePrintableAsciiIsReplacedTest() {
        assertEquals("foo?bar", abbreviateForLog("fooébar"));
        assertEquals("foo??bar", abbreviateForLog("foo😀bar"));
    }

    @Test
    public void characterPairCutByTheLimitLeavesNothingUnprintableTest() {
        // The limit falls between the two halves of the one character outside ASCII.
        final String abbreviated = abbreviateForLog("a".repeat(26) + "😀" + "foobar");

        assertTrue(abbreviated.length() <= 30, abbreviated);
        assertTrue(abbreviated.matches("[ -~]*"), abbreviated);
    }

    @Test
    public void lineBreakBeyondTheStartIsNeverReachedTest() {
        final String abbreviated = abbreviateForLog("foobar".repeat(10) + "\nfoobar");

        assertEquals("foobarfoobarfoobarfoobarfoo...", abbreviated);
    }

}

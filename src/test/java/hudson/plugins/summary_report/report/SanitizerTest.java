/*
 * The MIT License
 *
 * Copyright (c) 2026, Jenkins project contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package hudson.plugins.summary_report.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SanitizerTest {

    @ParameterizedTest
    @CsvSource({
        "success, var(--success-color)",
        "warning, var(--warning-color)",
        "danger, var(--danger-color)",
        "info, var(--info-color)",
        "muted, var(--text-color-secondary)",
        "text, var(--text-color)",
        "background, var(--background)"
    })
    void themeColorsUseJenkinsVariables(String name, String css) {
        assertEquals(css, Sanitizer.color(name));
        assertNull(Sanitizer.color(css));
    }

    @ParameterizedTest
    @CsvSource({
        "success, blue",
        "unstable, yellow",
        "failure, red",
        "aborted, aborted",
        "notbuilt, nobuilt",
        "not_built, nobuilt",
        // the values of currentBuild.currentResult in a Pipeline
        "SUCCESS, blue",
        "UNSTABLE, yellow",
        "FAILURE, red",
        "ABORTED, aborted",
        "NOT_BUILT, nobuilt",
        "' Failure ', red"
    })
    void statusesUseCoreStatusIcons(String status, String icon) {
        // the view shows the core symbol "symbol-status-" + icon
        assertEquals(icon, Sanitizer.status(status).getIconName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "passed", "FAILED", "not built", "blue", "success\" onclick=\"x"})
    void unknownStatusesAreIgnored(String status) {
        assertNull(Sanitizer.status(status), status);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "javascript:alert(1)",
                "JavaScript:alert(1)",
                " javascript:alert(1)",
                "java\tscript:alert(1)",
                "java\nscript:alert(1)",
                "\u0001javascript:alert(1)",
                "data:text/html,<script>alert(1)</script>",
                "vbscript:msgbox(1)",
                "file:///etc/passwd",
                ":alert(1)",
                "\\\\evil.example/x"
            })
    void unsafeLinksAreRejected(String href) {
        assertNull(Sanitizer.href(href), href);
        assertNull(Sanitizer.resolve(href, "1/"), href);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://example.com/a",
                "https://example.com/a?b=c#d",
                "artifact/report.html",
                "../lastBuild/console",
                "/job/x/",
                "page.html?time=12:30",
                "#anchor",
                "mailto:team@example.com"
            })
    void safeLinksAreKept(String href) {
        assertEquals(href, Sanitizer.href(href));
    }

    @Test
    void relativeLinksArePrefixedOnlyWhenRelative() {
        assertEquals("12/artifact/a.html", Sanitizer.resolve("artifact/a.html", "12/"));
        assertEquals("artifact/a.html", Sanitizer.resolve("artifact/a.html", null));
        assertEquals("https://example.com", Sanitizer.resolve("https://example.com", "12/"));
        assertEquals("/job/x/", Sanitizer.resolve("/job/x/", "12/"));
        assertNull(Sanitizer.resolve(null, "12/"));
        assertNull(Sanitizer.resolve("  ", "12/"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"red", "DarkSlateGray", "#fff", "#FF0000", "#ff000080", "rgb(1, 2, 3)", "rgba(1,2,3,0.5)"})
    void safeColorsAreKept(String color) {
        assertEquals(color, Sanitizer.color(color));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "red;background:url(https://evil.example/)",
                "red\" onmouseover=\"alert(1)",
                "expression(alert(1))",
                "url(javascript:alert(1))",
                "#ggg",
                "rgb(1,2,3);x:y"
            })
    void unsafeColorsAreRejected(String color) {
        assertNull(Sanitizer.color(color));
    }

    @Test
    void otherStyleValues() {
        assertEquals("200", Sanitizer.length("200"));
        assertEquals("50%", Sanitizer.length("50%"));
        assertEquals("12.5em", Sanitizer.length("12.5em"));
        assertNull(Sanitizer.length("100;position:fixed"));
        assertEquals("bold", Sanitizer.fontWeight("bold"));
        assertEquals("700", Sanitizer.fontWeight("700"));
        assertNull(Sanitizer.fontWeight("bold;color:red"));
        assertEquals("center", Sanitizer.align("center"));
        assertNull(Sanitizer.align("center\" onclick=\"x"));
    }
}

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

import edu.umd.cs.findbugs.annotations.CheckForNull;
import hudson.model.BallColor;
import java.util.Locale;
import java.util.regex.Pattern;
import org.kohsuke.accmod.Restricted;
import org.kohsuke.accmod.restrictions.NoExternalUse;

/**
 * Allow-list based sanitization of report values that end up in HTML attributes.
 *
 * <p>Report XML files are produced by builds, so every value they contain is untrusted.
 * Jelly escapes text, but escaping does not stop a {@code javascript:} URL in an
 * {@code href} or a crafted declaration in a {@code style} attribute. Values that do not
 * match the allow-list are dropped (returned as {@code null}) so the view simply omits them.
 *
 * <p>Sanitization happens when the value is rendered, not when the XML is parsed, so reports
 * already stored in {@code build.xml} by older plugin versions are protected as well.
 */
@Restricted(NoExternalUse.class)
public final class Sanitizer {

    /** {@code #rgb}, {@code #rgba}, {@code #rrggbb}, {@code #rrggbbaa}. */
    private static final Pattern HEX_COLOR = Pattern.compile("#(?:[0-9a-fA-F]{3,4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})");

    /** Named colors such as {@code red} or {@code darkSlateGray}. */
    private static final Pattern NAMED_COLOR = Pattern.compile("[a-zA-Z]{1,30}");

    /** {@code rgb(...)}, {@code rgba(...)}, {@code hsl(...)}, {@code hsla(...)} with numeric arguments only. */
    private static final Pattern FUNCTION_COLOR =
            Pattern.compile("(?:rgb|rgba|hsl|hsla)\\(\\s*[0-9.%]+(?:\\s*[,/ ]\\s*[0-9.%]+){2,3}\\s*\\)");

    /** Plain number, optionally with a length unit or percentage. */
    private static final Pattern LENGTH =
            Pattern.compile("[0-9]{1,5}(?:\\.[0-9]{1,3})?(?:px|%|em|rem|ex|ch|vw|vh|pt)?");

    private static final Pattern FONT_WEIGHT = Pattern.compile("normal|bold|bolder|lighter|[1-9]00");

    private static final Pattern ALIGN = Pattern.compile("left|right|center|justify");

    /** A URL scheme, as defined by RFC 3986. */
    private static final Pattern SCHEME = Pattern.compile("^([a-zA-Z][a-zA-Z0-9+.-]*):");

    private Sanitizer() {}

    /**
     * Sanitize a CSS color.
     *
     * @param value raw value from the report
     * @return a Jenkins theme variable or a safe CSS color, otherwise {@code null}
     */
    @CheckForNull
    public static String color(@CheckForNull String value) {
        String v = trim(value);
        if (v == null) {
            return null;
        }
        if (NAMED_COLOR.matcher(v).matches()) {
            return switch (v) {
                case "success", "warning", "danger", "info", "text" -> "var(--" + v + "-color)";
                case "muted" -> "var(--text-color-secondary)";
                case "background" -> "var(--background)";
                default -> v;
            };
        }
        if (HEX_COLOR.matcher(v).matches() || FUNCTION_COLOR.matcher(v).matches()) {
            return v;
        }
        return null;
    }

    /**
     * Look up a Jenkins build status, in any case. {@code not_built} is accepted as well, so the
     * {@code currentBuild.currentResult} of a Pipeline can be used as it is.
     *
     * @param value raw value from the report
     * @return the core status icon of {@code success}, {@code unstable}, {@code failure}, {@code aborted} or
     *     {@code notbuilt}, otherwise {@code null}
     */
    @CheckForNull
    public static BallColor status(@CheckForNull String value) {
        String v = trim(value);
        if (v == null) {
            return null;
        }
        return switch (v.toLowerCase(Locale.ROOT)) {
            case "success" -> BallColor.BLUE;
            case "unstable" -> BallColor.YELLOW;
            case "failure" -> BallColor.RED;
            case "aborted" -> BallColor.ABORTED;
            case "notbuilt", "not_built" -> BallColor.NOTBUILT;
            default -> null;
        };
    }

    /**
     * Sanitize a CSS length (used for cell widths).
     *
     * @param value raw value from the report
     * @return the value if it is a plain number or length, otherwise {@code null}
     */
    @CheckForNull
    public static String length(@CheckForNull String value) {
        String v = trim(value);
        return v != null && LENGTH.matcher(v).matches() ? v : null;
    }

    /**
     * Sanitize a CSS {@code font-weight}.
     *
     * @param value raw value from the report
     * @return the value if it is a valid font weight, otherwise {@code null}
     */
    @CheckForNull
    public static String fontWeight(@CheckForNull String value) {
        String v = trim(value);
        return v != null && FONT_WEIGHT.matcher(v).matches() ? v : null;
    }

    /**
     * Sanitize a horizontal alignment.
     *
     * @param value raw value from the report
     * @return the value if it is a valid alignment, otherwise {@code null}
     */
    @CheckForNull
    public static String align(@CheckForNull String value) {
        String v = trim(value);
        return v != null && ALIGN.matcher(v).matches() ? v : null;
    }

    /**
     * Sanitize a link target.
     *
     * <p>Only {@code http}, {@code https} and {@code mailto} absolute URLs and relative URLs are accepted.
     * Anything else ({@code javascript:}, {@code data:}, {@code vbscript:}, ...) is rejected.
     *
     * @param value raw value from the report
     * @return the value if it is a safe URL, otherwise {@code null}
     */
    @CheckForNull
    public static String href(@CheckForNull String value) {
        String v = trim(value);
        if (v == null) {
            return null;
        }
        // Browsers ignore ASCII tab/newline anywhere in a URL and strip leading control
        // characters and spaces, so "java\tscript:" is still a javascript: URL. Normalize the
        // same way before looking at the scheme.
        StringBuilder normalized = new StringBuilder(v.length());
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c == '\t' || c == '\n' || c == '\r') {
                continue;
            }
            if (c < 0x20 || c == 0x7f) {
                // control characters have no legitimate use in a report link
                return null;
            }
            normalized.append(c);
        }
        String n = normalized.toString();
        if (n.startsWith("\\") || n.startsWith("/\\")) {
            // browsers treat backslashes like slashes; reject odd "\\host" forms outright
            return null;
        }
        java.util.regex.Matcher m = SCHEME.matcher(n);
        if (m.find()) {
            String scheme = m.group(1).toLowerCase(Locale.ROOT);
            return scheme.equals("http") || scheme.equals("https") || scheme.equals("mailto") ? v : null;
        }
        // A ':' before the first '/', '?' or '#' that did not form a valid scheme (e.g. ":x")
        // is ambiguous; refuse it rather than guess what the browser will do.
        int colon = n.indexOf(':');
        if (colon >= 0) {
            int end = firstIndexOf(n, '/', '?', '#');
            if (end < 0 || colon < end) {
                return null;
            }
        }
        return v;
    }

    /**
     * Whether a (sanitized) link is absolute, i.e. must not be prefixed by a build URL.
     *
     * @param href sanitized link
     * @return {@code true} if the link has a scheme or is protocol-relative
     */
    public static boolean isAbsolute(@CheckForNull String href) {
        if (href == null) {
            return false;
        }
        String v = href.trim();
        return SCHEME.matcher(v).find() || v.startsWith("//") || v.startsWith("/");
    }

    /**
     * Resolve a report link against an optional base (the build number on the project page).
     *
     * @param href raw link from the report
     * @param base prefix for relative links, may be {@code null} or empty
     * @return a safe link, or {@code null} if the link is missing or unsafe
     */
    @CheckForNull
    public static String resolve(@CheckForNull String href, @CheckForNull String base) {
        String safe = href(href);
        if (safe == null) {
            return null;
        }
        if (base == null || base.isEmpty() || isAbsolute(safe)) {
            return safe;
        }
        return base + safe;
    }

    @CheckForNull
    private static String trim(@CheckForNull String value) {
        if (value == null) {
            return null;
        }
        String v = value.trim();
        return v.isEmpty() ? null : v;
    }

    private static int firstIndexOf(String s, char... chars) {
        int result = -1;
        for (char c : chars) {
            int i = s.indexOf(c);
            if (i >= 0 && (result < 0 || i < result)) {
                result = i;
            }
        }
        return result;
    }
}

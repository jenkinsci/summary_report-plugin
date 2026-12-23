/*
 * The MIT License
 *
 * Copyright (c) 2012, Thomas Deruyter, Raynald Briand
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

import hudson.model.BallColor;
import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.kohsuke.stapler.export.Exported;
import org.kohsuke.stapler.export.ExportedBean;

/**
 * Class responsible for a accordion creation.
 */
@ExportedBean
public class Field {

    /**
     * A number, optionally followed by {@code %}, with spaces around it. Bounded, so that a huge value in a report
     * cannot make every view of the page slow.
     */
    private static final Pattern NUMBER = Pattern.compile("\\s*([+-]?\\d{1,50}(?:\\.\\d{1,50})?)(%?)\\s*");

    private String status;
    private String fieldName;
    private String fieldValue;
    private String cdata;
    private String href;
    private String titleColor;
    private String detailColor;
    /** The {@code status} attribute of the report; {@link #status} is the kind of object. */
    private String buildStatus;

    private boolean delta;
    private boolean lowerIsBetter;

    /**
     * Constructor.
     */
    public Field() {
        status = "field";
    }

    /**
     * Get the status.
     * @return the status
     */
    @Exported(name = "type")
    public String getStatus() {
        return status;
    }

    /**
     * Set the status.
     * @param status
     *            the status to set
     */
    public void setStatus(final String status) {
        this.status = status;
    }

    /**
     * Get Field Name.
     * @return the fieldName
     */
    @Exported(name = "name")
    public String getFieldName() {
        return fieldName;
    }

    /**
     * Set the name of the field.
     * @param fieldName
     * 		the fieldName to set
     */
    public void setFieldName(final String fieldName) {
        this.fieldName = fieldName;
    }

    /**
     * Get the value of the field.
     * @return the fieldValue
     */
    @Exported(name = "value")
    public String getFieldValue() {
        return fieldValue;
    }

    /**
     * Set the value of the field.
     * @param fieldValue
     *		the fieldValue to set
     */
    public void setFieldValue(final String fieldValue) {
        this.fieldValue = fieldValue;
    }

    /**
     * Get cdata section of the field.
     * @return The cdata section
     */
    @Exported(name = "text")
    public String getCdata() {
        return cdata;
    }

    /**
     * Set cdata section of the field.
     * @param cdata
     * 		The cdata section to set
     */
    public void setCdata(final String cdata) {
        if (this.cdata == null) {
            this.cdata = cdata;
        } else {
            this.cdata = this.cdata + cdata;
        }
    }

    /**
     * Get the hyperlink reference the field.
     * @return the ref
     */
    public String getHref() {
        return href;
    }

    /**
     * Set the hyperlink reference the field.
     * @param href
     * 		the ref to set
     */
    public void setHref(final String href) {
        this.href = href;
    }

    /**
     * Get the title color of the field.
     * @return the titleColor
     */
    public String getTitleColor() {
        return titleColor;
    }

    /**
     * Set the title color of the field.
     * @param titleColor
     *		The titleColor to set
     */
    public void setTitleColor(final String titleColor) {
        this.titleColor = titleColor;
    }

    /**
     * Get the value color of the field.
     * @return the detailColor
     */
    public String getDetailColor() {
        return detailColor;
    }

    /**
     * Set the title color of the field.
     * @param detailColor
     * 		The detailColor to set
     */
    public void setDetailColor(final String detailColor) {
        this.detailColor = detailColor;
    }

    /** @return the link if it is safe, otherwise {@code null}; a relative link is relative to the build */
    @Exported(name = "href")
    public String getSafeHref() {
        return Sanitizer.href(href);
    }

    /**
     * Get the build status shown by the field.
     * @return the status attribute of the report
     */
    public String getBuildStatus() {
        return buildStatus;
    }

    /**
     * Set the build status shown by the field.
     * @param buildStatus
     * 		the status attribute of the report
     */
    public void setBuildStatus(final String buildStatus) {
        this.buildStatus = buildStatus;
    }

    /**
     * Whether the change against the previous build is shown.
     * @return {@code true} if the {@code delta} attribute is {@code yes} or {@code true}
     */
    public boolean isDelta() {
        return delta;
    }

    /**
     * Set whether the change against the previous build is shown.
     * @param delta the {@code delta} attribute, see {@link Flags#isEnabled(String)}
     */
    public void setDelta(final String delta) {
        this.delta = Flags.isEnabled(delta);
    }

    /**
     * Whether a higher value is better, which decides the color of the change.
     * @return {@code false} only if the {@code higher-is-better} attribute is {@code false} or {@code no}
     */
    public boolean isHigherIsBetter() {
        return !lowerIsBetter;
    }

    /**
     * Set whether a higher value is better.
     * @param higherIsBetter the {@code higher-is-better} attribute, {@code false} or {@code no} in any case
     */
    public void setHigherIsBetter(final String higherIsBetter) {
        String v = higherIsBetter == null ? "" : higherIsBetter.trim();
        this.lowerIsBetter = v.equalsIgnoreCase("false") || v.equalsIgnoreCase("no");
    }

    /**
     * The change of the value against a field of the previous build, when this field asks for it.
     *
     * @param previous the matching field of the previous build, or {@code null} if there is none
     * @return the change, or {@code null} if {@code delta} is not set, there is no previous field, or the two
     *     values are not both plain numbers or both percentages
     */
    public Change changeFrom(final Field previous) {
        if (!isDelta() || previous == null) {
            return null;
        }
        Matcher now = NUMBER.matcher(fieldValue == null ? "" : fieldValue);
        Matcher before = NUMBER.matcher(previous.fieldValue == null ? "" : previous.fieldValue);
        if (!now.matches() || !before.matches() || !now.group(2).equals(before.group(2))) {
            return null;
        }
        BigDecimal change = new BigDecimal(now.group(1)).subtract(new BigDecimal(before.group(1)));
        String text = (change.signum() > 0 ? "+" : "") + change.toPlainString() + now.group(2);
        if (change.signum() == 0) {
            return new Change(text, "same");
        }
        return new Change(text, change.signum() > 0 == isHigherIsBetter() ? "better" : "worse");
    }

    /** The change of a field against the previous build, for example {@code +12} or {@code -0.69%}. */
    public static final class Change {
        private final String text;
        private final String direction;

        Change(final String text, final String direction) {
            this.text = text;
            this.direction = direction;
        }

        /** @return the change with its sign, and {@code %} for percentages */
        public String getText() {
            return text;
        }

        /** @return {@code better}, {@code worse} or {@code same} */
        public String getDirection() {
            return direction;
        }
    }

    /** @return title color safe for a {@code style} attribute, or {@code null} */
    public String getSafeTitleColor() {
        return Sanitizer.color(titleColor);
    }

    /** @return detail color safe for a {@code style} attribute, or {@code null} */
    public String getSafeDetailColor() {
        return Sanitizer.color(detailColor);
    }

    /** @return the core status icon of the build status, or {@code null} if there is none or it is unknown */
    public BallColor getSafeBuildStatus() {
        return Sanitizer.status(buildStatus);
    }

    /**
     * Safe link target.
     *
     * @param base prefix for relative links (the build number on the project page), may be {@code null}
     * @return a safe {@code href} value, or {@code null} if there is no link or it is unsafe
     */
    public String resolveHref(final String base) {
        return Sanitizer.resolve(href, base);
    }
}

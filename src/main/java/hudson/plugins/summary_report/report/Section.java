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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import org.kohsuke.stapler.export.Exported;
import org.kohsuke.stapler.export.ExportedBean;

/**
 * Class responsible for a section creation.
 */
@ExportedBean
public class Section {

    private String sectionName;
    private String line;
    private String column;
    private ArrayList<Object> objectList;
    private String fontColor;

    /**
     * Constructor.
     */
    public Section() {
        objectList = new ArrayList<Object>();
    }

    /**
     * Get the section name.
     * @return the sectionName
     */
    @Exported(name = "name")
    public String getSectionName() {
        return sectionName;
    }

    /**
     * Set the section name.
     * @param sectionName
     *            the sectionName to set
     */
    public void setSectionName(final String sectionName) {
        this.sectionName = sectionName;
    }

    /**
     * Get the current line.
     * @return the line
     */
    public String getLine() {
        return line;
    }

    /**
     * Set the current line.
     * @param line
     *            the line to set
     */
    public void setLine(final String line) {
        this.line = line;
    }

    /**
     * Get the current column.
     * @return the column
     */
    public String getColumn() {
        return column;
    }

    /**
     * Set the current column.
     * @param column
     *            the column to set
     */
    public void setColumn(final String column) {
        this.column = column;
    }

    /**
     * Get the current object list.
     * @return the objectList
     */
    @Exported(name = "content", inline = true)
    public ArrayList<Object> getObjectList() {
        return objectList;
    }

    /**
     * Set the current object list.
     * @param objectList
     *            the objectList to set
     */
    public void setObjectList(final ArrayList<Object> objectList) {
        this.objectList = objectList;
    }

    /**
     * Add an object to the current object list.
     * @param obj
     *		The object to add
     */
    public void addObject(final Object obj) {
        this.objectList.add(obj);
    }

    /**
     * Get font attribute.
     * @return the fontColor
     */
    @SuppressFBWarnings(value = "NM_CONFUSING", justification = "need to be fixed")
    public String getfontColor() {
        return fontColor;
    }

    /**
     * Set font attribute.
     * @param fontColor
     *            the fontColor to set
     */
    public void setFontColor(final String fontColor) {
        this.fontColor = fontColor;
    }

    /** @return font color safe for a {@code style} attribute, or {@code null} */
    public String getSafeFontColor() {
        return Sanitizer.color(fontColor);
    }

    /**
     * Report file this section was read from, relative to the artifacts directory.
     * Used to give each tab set and accordion its own remembered state, and to find the same section in the
     * previous build.
     */
    private String fileName;

    /** @return the report file name, or {@code null} for sections stored by older versions */
    public String getFileName() {
        return fileName;
    }

    /** @param fileName the report file name, relative to the artifacts directory */
    public void setFileName(final String fileName) {
        this.fileName = fileName;
    }

    /** Where the section is shown: lower first. {@code null} when the report sets none. */
    private Integer order;

    /** @return where the section is shown, lower first; 0 when the report sets none */
    public int getOrder() {
        return order == null ? 0 : order;
    }

    /** @param order where the section is shown, lower first, or {@code null} for none */
    public void setOrder(final Integer order) {
        this.order = order;
    }
}

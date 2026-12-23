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

import java.util.ArrayList;
import org.kohsuke.stapler.export.Exported;
import org.kohsuke.stapler.export.ExportedBean;

/**
 * Class responsible for a accordion creation.
 */
@ExportedBean
public class Accordion {

    private String status;
    private String accordionName;
    private boolean open;
    private ArrayList<Object> objectList;

    /**
     * Constructor.
     */
    public Accordion() {
        objectList = new ArrayList<Object>();
        status = "accordion";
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
     *		the status to set
     */
    public void setStatus(final String status) {
        this.status = status;
    }

    /**
     * Get the name of the accordion.
     * @return the accordionName
     */
    @Exported(name = "name")
    public String getAccordionName() {
        return accordionName;
    }

    /**
     * Set the name of the accordion.
     * @param accordionName
     *		the accordionName to set
     */
    public void setAccordionName(final String accordionName) {
        this.accordionName = accordionName;
    }

    /** @return whether the accordion is shown open when the page loads */
    public boolean isOpen() {
        return open;
    }

    /**
     * Set whether the accordion is shown open when the page loads.
     * @param open
     *		{@code yes} or {@code true} to show it open; any other value, or {@code null}, leaves it closed
     */
    public void setOpen(final String open) {
        this.open = Flags.isEnabled(open);
    }

    /**
     * Get the value of to the current object list.
     * @return the objectList
     */
    @Exported(name = "content", inline = true)
    public ArrayList<Object> getObjectList() {
        return objectList;
    }

    /**
     * Set the value of to the current object list.
     * @param objectList
     *            the objectList to set
     */
    public void setObjectList(final ArrayList<Object> objectList) {
        this.objectList = objectList;
    }

    /**
     * Add an object to the current object list.
     * @param obj
     *            the object to add
     */
    public void addObject(final Object obj) {
        this.objectList.add(obj);
    }
}

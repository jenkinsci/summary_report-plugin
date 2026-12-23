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

package hudson.plugins.summary_report;

import hudson.plugins.summary_report.report.Accordion;
import hudson.plugins.summary_report.report.Field;
import hudson.plugins.summary_report.report.Section;
import hudson.plugins.summary_report.report.Tab;
import hudson.plugins.summary_report.report.Table;
import hudson.plugins.summary_report.report.Tabs;
import hudson.plugins.summary_report.report.Td;
import hudson.plugins.summary_report.report.Tr;

/**
 * Builds a {@link Section} from start and end events, independently of the format the report was written in.
 *
 * <p>An object is attached to its parent when it ends, with the rules of {@link ParserXml}: an accordion and
 * tabs go to the section; a field and a table go to the open accordion, else to the open tab, else to the
 * section; a tab goes to the tabs, a row to the open table and a cell to the open row. Events that do not fit
 * are tolerated: an end without a matching start is ignored, and a row outside a table or a cell outside a row
 * is dropped.
 */
final class SectionBuilder {

    private final Section section = new Section();
    private Tabs tabs;
    private Tab tab;
    private Accordion accordion;
    private Field field;
    private Table table;
    private Tr row;
    private Td cell;

    private boolean inSection;
    private boolean inTabs;
    private boolean inTab;
    private boolean inAccordion;
    private boolean inField;
    private boolean inTable;
    private boolean inRow;
    private boolean inCell;

    /** Start the section and set its attributes. An order that is not a whole number is ignored. */
    void startSection(
            final String name, final String line, final String column, final String fontColor, final String order) {
        inSection = true;
        section.setSectionName(name);
        section.setLine(line);
        section.setColumn(column);
        section.setFontColor(fontColor);
        if (order != null) {
            try {
                section.setOrder(Integer.valueOf(order.trim()));
            } catch (NumberFormatException e) {
                // not a whole number: the section keeps the default order
            }
        }
    }

    /** End the section. */
    void endSection() {
        if (inSection) {
            inSection = false;
        }
    }

    /** Start a group of tabs. */
    void startTabs() {
        inTabs = true;
        tabs = new Tabs();
    }

    /** End the group of tabs and attach it to the section. */
    void endTabs() {
        if (inTabs) {
            inTabs = false;
            section.addObject(tabs);
        }
    }

    /** Start a tab. */
    void startTab(final String name) {
        inTab = true;
        tab = new Tab();
        tab.setTabName(name);
    }

    /** End the tab and attach it to the open tabs. A tab outside tabs stays open and is never attached. */
    void endTab() {
        if (inTabs && inTab) {
            inTab = false;
            tabs.addTab(tab);
        }
    }

    /** Start an accordion. */
    void startAccordion(final String name, final String open) {
        inAccordion = true;
        accordion = new Accordion();
        accordion.setAccordionName(name);
        accordion.setOpen(open);
    }

    /** End the accordion and attach it to the section. */
    void endAccordion() {
        if (inAccordion) {
            inAccordion = false;
            section.addObject(accordion);
        }
    }

    /** Start a field. */
    void startField(
            final String name,
            final String value,
            final String href,
            final String titleColor,
            final String detailColor,
            final String status,
            final String delta,
            final String higherIsBetter) {
        inField = true;
        field = new Field();
        field.setFieldName(name);
        field.setFieldValue(value);
        field.setHref(href);
        field.setTitleColor(titleColor);
        field.setDetailColor(detailColor);
        field.setBuildStatus(status);
        field.setDelta(delta);
        field.setHigherIsBetter(higherIsBetter);
    }

    /**
     * End the field and attach it to the open accordion, else to the open tab, else to the section.
     *
     * @param text the text of the field, or {@code null} if it has none
     */
    void endField(final String text) {
        if (!inField) {
            return;
        }
        if (text != null) {
            field.setCdata(text);
        }
        inField = false;
        if (inAccordion) {
            accordion.addObject(field);
        } else if (inTabs && inTab) {
            tab.addObject(field);
        } else {
            section.addObject(field);
        }
    }

    /** Start a table. */
    void startTable(final String sorttable, final String header) {
        inTable = true;
        table = new Table();
        table.setSorttable(sorttable);
        table.setHeader(header);
    }

    /** End the table and attach it to the open accordion, else to the open tab, else to the section. */
    void endTable() {
        if (!inTable) {
            return;
        }
        inTable = false;
        if (inAccordion) {
            accordion.addObject(table);
        } else if (inTabs && inTab) {
            tab.addObject(table);
        } else {
            section.addObject(table);
        }
    }

    /** Start a table row. */
    void startRow() {
        inRow = true;
        row = new Tr();
    }

    /** End the row and attach it to the open table. A row outside a table is dropped. */
    void endRow() {
        if (inRow) {
            inRow = false;
            if (inTable) {
                table.addTr(row);
            }
        }
    }

    /** Start a table cell. */
    void startCell(
            final String value,
            final String bgColor,
            final String fontColor,
            final String fontAttribute,
            final String title,
            final String href,
            final String align,
            final String width,
            final String status) {
        inCell = true;
        cell = new Td();
        cell.setTdValue(value);
        cell.setBgColor(bgColor);
        cell.setFontColor(fontColor);
        cell.setFontAttribute(fontAttribute);
        cell.setTitle(title);
        cell.setHref(href);
        cell.setAlign(align);
        cell.setWidth(width);
        cell.setBuildStatus(status);
    }

    /**
     * End the cell and attach it to the open row. A cell outside a row is dropped.
     *
     * @param text the text of the cell, or {@code null} if it has none
     */
    void endCell(final String text) {
        if (!inCell) {
            return;
        }
        if (text != null) {
            cell.setCdata(text);
        }
        inCell = false;
        if (inRow) {
            row.addTd(cell);
        }
    }

    /** Whether a field or a cell is open, which are the only objects that take text. */
    boolean expectsText() {
        return inField || inCell;
    }

    /** Whether a field is open, so that {@link #endField(String)} would take the text. */
    boolean fieldOpen() {
        return inField;
    }

    /** Whether a cell is open, so that {@link #endCell(String)} would take the text. */
    boolean cellOpen() {
        return inCell;
    }

    /** Return the section with everything attached so far. */
    Section build() {
        return section;
    }
}

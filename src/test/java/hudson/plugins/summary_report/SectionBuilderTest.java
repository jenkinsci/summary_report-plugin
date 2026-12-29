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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.plugins.summary_report.report.Accordion;
import hudson.plugins.summary_report.report.Card;
import hudson.plugins.summary_report.report.Field;
import hudson.plugins.summary_report.report.Section;
import hudson.plugins.summary_report.report.Tab;
import hudson.plugins.summary_report.report.Table;
import hudson.plugins.summary_report.report.Tabs;
import hudson.plugins.summary_report.report.Td;
import hudson.plugins.summary_report.report.Tr;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Checks that {@link SectionBuilder} builds the same report model from direct
 * calls as {@link ParserXml} builds
 * from a report file. The assertions mirror {@link ParserXmlModelTest}.
 */
class SectionBuilderTest {

    private static void assertField(
            Object object,
            String name,
            String value,
            String href,
            String titleColor,
            String detailColor,
            String cdata) {
        Field field = assertInstanceOf(Field.class, object);
        assertEquals("field", field.getStatus());
        assertEquals(name, field.getFieldName());
        assertEquals(value, field.getFieldValue());
        assertEquals(href, field.getHref(), name);
        assertEquals(titleColor, field.getTitleColor(), name);
        assertEquals(detailColor, field.getDetailColor(), name);
        assertEquals(cdata, field.getCdata(), name);
        assertNull(field.getBuildStatus(), name);
    }

    /** A field that only has a name and a value. */
    private static void assertField(Object object, String name, String value) {
        assertField(object, name, value, null, null, null, null);
    }

    private static void assertCell(
            Td cell,
            String value,
            String bgColor,
            String fontColor,
            String fontAttribute,
            String title,
            String href,
            String align,
            String width) {
        assertEquals(value, cell.getTdValue());
        assertEquals(bgColor, cell.getBgColor(), value);
        assertEquals(fontColor, cell.getFontColor(), value);
        assertEquals(fontAttribute, cell.getFontAttribute(), value);
        assertEquals(title, cell.getTitle(), value);
        assertEquals(href, cell.getHref(), value);
        assertEquals(align, cell.getAlign(), value);
        assertEquals(width, cell.getWidth(), value);
        assertNull(cell.getCdata(), value);
        assertNull(cell.getBuildStatus(), value);
    }

    /**
     * A cell that only has a value and, optionally, a font weight, an alignment and
     * a width.
     */
    private static void assertCell(Td cell, String value, String fontAttribute, String align, String width) {
        assertCell(cell, value, null, null, fontAttribute, null, null, align, width);
    }

    /** A colored status cell of the example table. */
    private static void assertStatusCell(Td cell, String value, String bgColor, String fontColor, String title) {
        assertCell(cell, value, bgColor, fontColor, "bold", title, null, "center", null);
    }

    private static List<Td> cells(Table table, int row, int expectedCells) {
        Tr tr = table.getTrList().get(row);
        assertEquals(expectedCells, tr.getTdList().size(), "cells in row " + row);
        return tr.getTdList();
    }

    /** A field without text. */
    private static void field(
            SectionBuilder builder, String name, String value, String href, String titleColor, String detailColor) {
        builder.startField(name, value, href, titleColor, detailColor, null, null, null);
        builder.endField(null);
    }

    /** A field that only has a name and a value. */
    private static void field(SectionBuilder builder, String name, String value) {
        field(builder, name, value, null, null, null);
    }

    /**
     * A cell without text that only has a value and, optionally, a font weight, an
     * alignment and a width.
     */
    private static void cell(SectionBuilder builder, String value, String fontAttribute, String align, String width) {
        builder.startCell(value, null, null, fontAttribute, null, null, align, width, null);
        builder.endCell(null);
    }

    /** A colored status cell of the example table. */
    private static void statusCell(
            SectionBuilder builder, String value, String bgColor, String fontColor, String title) {
        builder.startCell(value, bgColor, fontColor, "bold", title, null, "center", null, null);
        builder.endCell(null);
    }

    /** A module row of the example table. */
    private static void moduleRow(
            SectionBuilder builder,
            String module,
            String tests,
            String coverage,
            String status,
            String bgColor,
            String fontColor,
            String title) {
        builder.startRow();
        cell(builder, module, null, "left", null);
        cell(builder, tests, null, "center", null);
        cell(builder, coverage, null, "center", null);
        statusCell(builder, status, bgColor, fontColor, title);
        builder.endRow();
    }

    /** The same events, in the same order, as docs/examples/summary-report.xml. */
    private static Section buildExample() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Build Summary", null, null, "#1d4ed8", null);

        field(builder, "Build status", "All targets succeeded", null, "black", "green");
        field(builder, "Test report", "Open the archived report", "artifact/report.xml", null, null);
        field(builder, "Release notes", "jenkins.io", "https://www.jenkins.io/", null, null);
        builder.startField("Notes", "Free text below comes from a CDATA block", null, null, null, null, null, null);
        builder.endField("Compiled 128 classes in 14.2 s\nPackaged summary_report.hpi (212 KB)");

        builder.startTable("yes", null);
        builder.startRow();
        cell(builder, "Module", "bold", "left", "200");
        cell(builder, "Tests", "bold", "center", "100");
        cell(builder, "Coverage", "bold", "center", "100");
        cell(builder, "Status", "bold", "center", "100");
        builder.endRow();
        moduleRow(builder, "core", "412", "82%", "PASSED", "#dcfce7", "#166534", "All tests passed");
        moduleRow(builder, "api", "137", "74%", "PASSED", "#dcfce7", "#166534", "All tests passed");
        moduleRow(builder, "ui", "58", "61%", "UNSTABLE", "#fef9c3", "#854d0e", "2 tests failed");
        builder.endTable();

        builder.startTabs();
        builder.startTab("Performance");
        field(builder, "Average response time", "182 ms", null, null, "green");
        field(builder, "95th percentile", "420 ms", null, null, "#b45309");
        builder.startTable(null, null);
        builder.startRow();
        cell(builder, "Endpoint", "bold", null, null);
        cell(builder, "Requests/s", "bold", "right", null);
        builder.endRow();
        builder.startRow();
        cell(builder, "/api/items", null, null, null);
        cell(builder, "1 250", null, "right", null);
        builder.endRow();
        builder.startRow();
        cell(builder, "/api/search", null, null, null);
        cell(builder, "640", null, "right", null);
        builder.endRow();
        builder.endTable();
        builder.endTab();
        builder.startTab("Static analysis");
        field(builder, "Warnings", "3 new, 12 fixed");
        field(builder, "SpotBugs", "0 issues", null, null, "green");
        builder.endTab();
        builder.endTabs();

        builder.startAccordion("Environment details", null);
        field(builder, "Agent", "linux-amd64-07");
        field(builder, "JDK", "Temurin 21.0.5");
        field(builder, "Maven", "3.9.9");
        builder.endAccordion();

        builder.endSection();
        return builder.build();
    }

    @Test
    void exampleReportIsBuiltIntoTheDocumentedModel() {
        Section section = buildExample();

        assertEquals("Build Summary", section.getSectionName());
        assertEquals("#1d4ed8", section.getfontColor());
        assertNull(section.getLine());
        assertNull(section.getColumn());
        // the file name is set by the build action, not by the builder
        assertNull(section.getFileName());

        // objects are kept in the order of the calls
        List<Object> objects = section.getObjectList();
        assertEquals(7, objects.size());

        assertField(objects.get(0), "Build status", "All targets succeeded", null, "black", "green", null);
        assertField(objects.get(1), "Test report", "Open the archived report", "artifact/report.xml", null, null, null);
        assertField(objects.get(2), "Release notes", "jenkins.io", "https://www.jenkins.io/", null, null, null);
        assertField(
                objects.get(3),
                "Notes",
                "Free text below comes from a CDATA block",
                null,
                null,
                null,
                "Compiled 128 classes in 14.2 s\nPackaged summary_report.hpi (212 KB)");

        Table table = assertInstanceOf(Table.class, objects.get(4));
        assertEquals("table", table.getStatus());
        assertEquals("yes", table.getSorttable());
        assertTrue(table.isSortable());
        assertEquals(4, table.getTrList().size());

        List<Td> header = cells(table, 0, 4);
        assertCell(header.get(0), "Module", "bold", "left", "200");
        assertCell(header.get(1), "Tests", "bold", "center", "100");
        assertCell(header.get(2), "Coverage", "bold", "center", "100");
        assertCell(header.get(3), "Status", "bold", "center", "100");

        List<Td> core = cells(table, 1, 4);
        assertCell(core.get(0), "core", null, "left", null);
        assertCell(core.get(1), "412", null, "center", null);
        assertCell(core.get(2), "82%", null, "center", null);
        assertStatusCell(core.get(3), "PASSED", "#dcfce7", "#166534", "All tests passed");

        List<Td> api = cells(table, 2, 4);
        assertCell(api.get(0), "api", null, "left", null);
        assertCell(api.get(1), "137", null, "center", null);
        assertCell(api.get(2), "74%", null, "center", null);
        assertStatusCell(api.get(3), "PASSED", "#dcfce7", "#166534", "All tests passed");

        List<Td> ui = cells(table, 3, 4);
        assertCell(ui.get(0), "ui", null, "left", null);
        assertCell(ui.get(1), "58", null, "center", null);
        assertCell(ui.get(2), "61%", null, "center", null);
        assertStatusCell(ui.get(3), "UNSTABLE", "#fef9c3", "#854d0e", "2 tests failed");

        Tabs tabs = assertInstanceOf(Tabs.class, objects.get(5));
        assertEquals("tabs", tabs.getStatus());
        assertEquals(2, tabs.getTabList().size());

        Tab performance = tabs.getTabList().get(0);
        assertEquals("tab", performance.getStatus());
        assertEquals("Performance", performance.getTabName());
        assertEquals(3, performance.getObjectList().size());
        assertField(performance.getObjectList().get(0), "Average response time", "182 ms", null, null, "green", null);
        assertField(performance.getObjectList().get(1), "95th percentile", "420 ms", null, null, "#b45309", null);
        Table endpoints =
                assertInstanceOf(Table.class, performance.getObjectList().get(2));
        assertEquals("table", endpoints.getStatus());
        assertNull(endpoints.getSorttable());
        assertFalse(endpoints.isSortable());
        assertEquals(3, endpoints.getTrList().size());
        assertCell(cells(endpoints, 0, 2).get(0), "Endpoint", "bold", null, null);
        assertCell(cells(endpoints, 0, 2).get(1), "Requests/s", "bold", "right", null);
        assertCell(cells(endpoints, 1, 2).get(0), "/api/items", null, null, null);
        assertCell(cells(endpoints, 1, 2).get(1), "1 250", null, "right", null);
        assertCell(cells(endpoints, 2, 2).get(0), "/api/search", null, null, null);
        assertCell(cells(endpoints, 2, 2).get(1), "640", null, "right", null);

        Tab analysis = tabs.getTabList().get(1);
        assertEquals("tab", analysis.getStatus());
        assertEquals("Static analysis", analysis.getTabName());
        assertEquals(2, analysis.getObjectList().size());
        assertField(analysis.getObjectList().get(0), "Warnings", "3 new, 12 fixed");
        assertField(analysis.getObjectList().get(1), "SpotBugs", "0 issues", null, null, "green", null);

        Accordion accordion = assertInstanceOf(Accordion.class, objects.get(6));
        assertEquals("accordion", accordion.getStatus());
        assertEquals("Environment details", accordion.getAccordionName());
        assertEquals(3, accordion.getObjectList().size());
        assertField(accordion.getObjectList().get(0), "Agent", "linux-amd64-07");
        assertField(accordion.getObjectList().get(1), "JDK", "Temurin 21.0.5");
        assertField(accordion.getObjectList().get(2), "Maven", "3.9.9");
    }

    @Test
    void deltaAttributesAreSet() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Tests", null, null, null, null);
        builder.startField("Unit tests", "1686", null, null, null, null, "true", null);
        builder.endField(null);
        builder.startField("Warnings", "3", null, null, null, null, "yes", "false");
        builder.endField(null);
        builder.endSection();
        List<Object> objects = builder.build().getObjectList();

        Field tests = (Field) objects.get(0);
        assertTrue(tests.isDelta());
        assertTrue(tests.isHigherIsBetter());
        Field warnings = (Field) objects.get(1);
        assertTrue(warnings.isDelta());
        assertFalse(warnings.isHigherIsBetter());
    }

    @Test
    void absentAttributesStayNull() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection(null, null, null, null, null);
        builder.startField(null, null, null, null, null, null, null, null);
        builder.endField(null);
        builder.startTable(null, null);
        builder.startRow();
        builder.startCell(null, null, null, null, null, null, null, null, null);
        builder.endCell(null);
        builder.endRow();
        builder.endTable();
        builder.startTabs();
        builder.startTab(null);
        builder.endTab();
        builder.endTabs();
        builder.startAccordion(null, null);
        builder.endAccordion();
        builder.endSection();
        Section section = builder.build();

        assertNull(section.getSectionName());
        assertNull(section.getfontColor());
        assertNull(section.getLine());
        assertNull(section.getColumn());
        assertEquals(4, section.getObjectList().size());

        assertField(section.getObjectList().get(0), null, null);
        Field field = (Field) section.getObjectList().get(0);
        assertFalse(field.isDelta());
        assertTrue(field.isHigherIsBetter());

        Table table = assertInstanceOf(Table.class, section.getObjectList().get(1));
        assertNull(table.getSorttable());
        assertFalse(table.isSortable());
        assertEquals(1, table.getTrList().size());
        Td cell = cells(table, 0, 1).get(0);
        // a new Td has a default width and alignment, but a built cell without these
        // attributes has none
        assertEquals("100", new Td().getWidth());
        assertEquals("left", new Td().getAlign());
        assertNull(cell.getWidth());
        assertNull(cell.getAlign());
        assertNull(cell.getTdValue());
        assertNull(cell.getBgColor());
        assertNull(cell.getFontColor());
        assertNull(cell.getFontAttribute());
        assertNull(cell.getTitle());
        assertNull(cell.getHref());
        assertNull(cell.getCdata());
        assertNull(cell.getBuildStatus());

        Tabs tabs = assertInstanceOf(Tabs.class, section.getObjectList().get(2));
        assertEquals(1, tabs.getTabList().size());
        assertNull(tabs.getTabList().get(0).getTabName());
        assertTrue(tabs.getTabList().get(0).getObjectList().isEmpty());

        Accordion accordion =
                assertInstanceOf(Accordion.class, section.getObjectList().get(3));
        assertNull(accordion.getAccordionName());
        assertTrue(accordion.getObjectList().isEmpty());
    }

    @Test
    void statusIsSetOnFieldAndCell() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Status", null, null, null, null);
        builder.startField("Result", "PASSED", null, null, null, "success", null, null);
        builder.endField(null);
        builder.startTable(null, null);
        builder.startRow();
        builder.startCell("FAILED", null, null, null, null, null, null, null, "failure");
        builder.endCell(null);
        builder.endRow();
        builder.endTable();
        builder.endSection();
        Section section = builder.build();

        Field field = assertInstanceOf(Field.class, section.getObjectList().get(0));
        assertEquals("success", field.getBuildStatus());
        // the kind of object is not changed by the status
        assertEquals("field", field.getStatus());
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(1));
        assertEquals("failure", cells(table, 0, 1).get(0).getBuildStatus());
    }

    @Test
    void sectionAttributesAreKept() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Positioned", "2", "3", "red", null);
        builder.endSection();
        Section section = builder.build();

        assertEquals("Positioned", section.getSectionName());
        assertEquals("2", section.getLine());
        assertEquals("3", section.getColumn());
        assertEquals("red", section.getfontColor());
        assertTrue(section.getObjectList().isEmpty());
    }

    @Test
    void sectionOrderIsReadAsAWholeNumber() {
        assertEquals(0, orderOf(null));
        assertEquals(3, orderOf(" 3 "));
        assertEquals(-2, orderOf("-2"));
        assertEquals(0, orderOf("1.5"));
        assertEquals(0, orderOf("first"));
    }

    private static int orderOf(String order) {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Ordered", null, null, null, order);
        builder.endSection();
        return builder.build().getOrder();
    }

    @Test
    void textIsSetOnFieldAndCell() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Text", null, null, null, null);
        builder.startField("field", null, null, null, null, null, null, null);
        builder.endField("field text");
        builder.startTable(null, null);
        builder.startRow();
        builder.startCell("cell", null, null, null, null, null, null, null, null);
        builder.endCell("cell text");
        builder.endRow();
        builder.endTable();
        builder.endSection();
        Section section = builder.build();

        assertField(section.getObjectList().get(0), "field", null, null, null, null, "field text");
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(1));
        assertEquals("cell text", cells(table, 0, 1).get(0).getCdata());
    }

    @Test
    void textIsExpectedOnlyInsideAFieldOrACell() {
        SectionBuilder builder = new SectionBuilder();
        assertFalse(builder.expectsText());
        builder.startSection("Text", null, null, null, null);
        assertFalse(builder.expectsText());

        builder.startField("field", null, null, null, null, null, null, null);
        assertTrue(builder.expectsText());
        builder.endField(null);
        assertFalse(builder.expectsText());

        builder.startTable(null, null);
        assertFalse(builder.expectsText());
        builder.startRow();
        assertFalse(builder.expectsText());
        builder.startCell("cell", null, null, null, null, null, null, null, null);
        assertTrue(builder.expectsText());
        builder.endCell(null);
        assertFalse(builder.expectsText());
    }

    @Test
    void fieldAndTableInAnAccordionAreAttachedToTheAccordion() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Accordion", null, null, null, null);
        builder.startAccordion("Details", null);
        field(builder, "inner", "inside the accordion");
        builder.startTable(null, null);
        builder.endTable();
        builder.endAccordion();
        builder.endSection();
        Section section = builder.build();

        assertEquals(1, section.getObjectList().size());
        Accordion accordion =
                assertInstanceOf(Accordion.class, section.getObjectList().get(0));
        assertEquals(2, accordion.getObjectList().size());
        assertField(accordion.getObjectList().get(0), "inner", "inside the accordion");
        assertInstanceOf(Table.class, accordion.getObjectList().get(1));
    }

    @Test
    void accordionInsideTabKeepsItsFieldAndTableInsideAccordion() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Nested components", null, null, null, null);

        builder.startTabs();
        builder.startTab("Details");
        builder.startAccordion("Environment", null);

        field(builder, "Agent", "linux");

        builder.startTable(null, null);
        builder.startRow();
        cell(builder, "JDK", null, null, null);
        cell(builder, "21", null, null, null);
        builder.endRow();
        builder.endTable();

        builder.endAccordion();
        builder.endTab();
        builder.endTabs();
        builder.endSection();

        Section section = builder.build();
        Tabs tabs = assertInstanceOf(Tabs.class, section.getObjectList().get(0));
        Tab tab = tabs.getTabList().get(0);
        assertEquals(1, tab.getObjectList().size());

        Accordion accordion =
                assertInstanceOf(Accordion.class, tab.getObjectList().get(0));
        assertEquals(2, accordion.getObjectList().size());
        assertField(accordion.getObjectList().get(0), "Agent", "linux");
        assertInstanceOf(Table.class, accordion.getObjectList().get(1));
    }

    @Test
    void cardIsAttachedToTheSectionWithItsTitle() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Card test", null, null, null, null);

        builder.startCard("Build Information");
        builder.endCard();

        builder.endSection();
        Section section = builder.build();

        assertEquals(1, section.getObjectList().size());

        Card card = assertInstanceOf(Card.class, section.getObjectList().get(0));
        assertEquals("Build Information", card.getTitle());
        assertEquals(0, card.getObjectList().size());
    }

    @Test
    void fieldInsideCardIsAttachedToTheCard() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Card test", null, null, null, null);

        builder.startCard("Build Information");
        field(builder, "Build Status", "Success");
        builder.endCard();

        builder.endSection();
        Section section = builder.build();

        assertEquals(1, section.getObjectList().size());

        Card card = assertInstanceOf(Card.class, section.getObjectList().get(0));
        assertEquals(1, card.getObjectList().size());

        assertField(card.getObjectList().get(0), "Build Status", "Success");
    }

    @Test
    void tableInsideCardIsAttachedToTheCard() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Card test", null, null, null, null);

        builder.startCard("Build Information");
        builder.startTable(null, null);
        builder.startRow();
        cell(builder, "Build Status", null, null, null);
        cell(builder, "Success", null, null, null);
        builder.endRow();
        builder.endTable();
        builder.endCard();

        builder.endSection();
        Section section = builder.build();

        assertEquals(1, section.getObjectList().size());

        Card card = assertInstanceOf(Card.class, section.getObjectList().get(0));
        assertEquals(1, card.getObjectList().size());

        Table table = assertInstanceOf(Table.class, card.getObjectList().get(0));
        assertEquals(1, table.getTrList().size());
        assertEquals(2, table.getTrList().get(0).getTdList().size());
    }

    @Test
    void tabsInsideCardAreAttachedToTheCard() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Card test", null, null, null, null);

        builder.startCard("Build Information");
        builder.startTabs();
        builder.startTab("Details");
        field(builder, "Build Status", "Success");
        builder.endTab();
        builder.endTabs();
        builder.endCard();

        builder.endSection();
        Section section = builder.build();

        assertEquals(1, section.getObjectList().size());

        Card card = assertInstanceOf(Card.class, section.getObjectList().get(0));
        assertEquals(1, card.getObjectList().size());

        Tabs tabs = assertInstanceOf(Tabs.class, card.getObjectList().get(0));
        assertEquals(1, tabs.getTabList().size());
    }

    @Test
    void fieldDirectlyUnderTabsEndsUpInTheSection() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Lenient", null, null, null, null);
        builder.startTabs();
        field(builder, "stray", "outside a tab");
        builder.startTab("Tab");
        field(builder, "inner", "inside the tab");
        builder.endTab();
        builder.endTabs();
        builder.endSection();
        Section section = builder.build();

        // the stray field is attached when it ends, which is before the tabs end
        assertEquals(2, section.getObjectList().size());
        assertField(section.getObjectList().get(0), "stray", "outside a tab");
        Tabs tabs = assertInstanceOf(Tabs.class, section.getObjectList().get(1));
        assertEquals(1, tabs.getTabList().size());
        Tab tab = tabs.getTabList().get(0);
        assertEquals("Tab", tab.getTabName());
        assertEquals(1, tab.getObjectList().size());
        assertField(tab.getObjectList().get(0), "inner", "inside the tab");
    }

    @Test
    void strayRowIsDropped() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Lenient", null, null, null, null);
        builder.startRow();
        cell(builder, "stray", null, null, null);
        builder.endRow();
        field(builder, "known", "kept");
        builder.endSection();
        Section section = builder.build();

        assertEquals(1, section.getObjectList().size());
        assertField(section.getObjectList().get(0), "known", "kept");
    }

    @Test
    void rowAfterAClosedTableIsDropped() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Lenient", null, null, null, null);
        builder.startTable(null, null);
        builder.startRow();
        cell(builder, "kept", null, null, null);
        builder.endRow();
        builder.endTable();
        builder.startRow();
        cell(builder, "stray", null, null, null);
        builder.endRow();
        builder.endSection();
        Section section = builder.build();

        // the stray row is not added to the previous table
        assertEquals(1, section.getObjectList().size());
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(0));
        assertEquals(1, table.getTrList().size());
        assertCell(cells(table, 0, 1).get(0), "kept", null, null, null);
    }

    @Test
    void strayCellIsDropped() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Lenient", null, null, null, null);
        builder.startTable(null, null);
        cell(builder, "stray", null, null, null);
        builder.endTable();
        builder.endSection();
        Section section = builder.build();

        assertEquals(1, section.getObjectList().size());
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(0));
        assertTrue(table.getTrList().isEmpty());
    }

    @Test
    void cellAfterAClosedRowIsDropped() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection("Lenient", null, null, null, null);
        builder.startTable(null, null);
        builder.startRow();
        cell(builder, "kept", null, null, null);
        builder.endRow();
        cell(builder, "stray", null, null, null);
        builder.endTable();
        builder.endSection();
        Section section = builder.build();

        // the stray cell is not added to the previous row
        assertEquals(1, section.getObjectList().size());
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(0));
        assertEquals(1, table.getTrList().size());
        assertCell(cells(table, 0, 1).get(0), "kept", null, null, null);
    }

    @Test
    void headerAcceptsEnabledValues() {
        for (String value : List.of("true", "yes", "TRUE", "YES", " true ", " yes ")) {
            SectionBuilder builder = new SectionBuilder();
            builder.startSection(null, null, null, null, null);
            builder.startTable(null, value);
            builder.endTable();
            builder.endSection();

            Table table = assertInstanceOf(
                    Table.class, builder.build().getObjectList().get(0));

            assertTrue(table.isHeader(), value);
            assertFalse(table.isSortable(), value);
        }
    }

    @Test
    void headerRejectsDisabledValues() {
        for (String value : new String[] {null, "", "false", "no", "invalid"}) {
            SectionBuilder builder = new SectionBuilder();
            builder.startSection(null, null, null, null, null);
            builder.startTable(null, value);
            builder.endTable();
            builder.endSection();

            Table table = assertInstanceOf(
                    Table.class, builder.build().getObjectList().get(0));

            assertFalse(table.isHeader(), value);
            assertFalse(table.isSortable(), value);
        }
    }

    @Test
    void accordionOpenAcceptsEnabledValues() {
        for (String value : List.of("true", "yes", "TRUE", "YES", " true ", " yes ")) {
            SectionBuilder builder = new SectionBuilder();
            builder.startSection(null, null, null, null, null);
            builder.startAccordion("a", value);
            builder.endAccordion();
            builder.endSection();

            Accordion accordion = assertInstanceOf(
                    Accordion.class, builder.build().getObjectList().get(0));

            assertTrue(accordion.isOpen(), value);
            assertEquals("a", accordion.getAccordionName());
        }
    }

    @Test
    void accordionOpenRejectsDisabledValues() {
        for (String value : new String[] {null, "", "false", "no", "invalid", "open"}) {
            SectionBuilder builder = new SectionBuilder();
            builder.startSection(null, null, null, null, null);
            builder.startAccordion("a", value);
            builder.endAccordion();
            builder.endSection();

            Accordion accordion = assertInstanceOf(
                    Accordion.class, builder.build().getObjectList().get(0));

            assertFalse(accordion.isOpen(), value);
        }
    }

    @Test
    void sortingAlwaysImpliesHeader() {
        SectionBuilder builder = new SectionBuilder();
        builder.startSection(null, null, null, null, null);
        builder.startTable("yes", "false");
        builder.endTable();
        builder.endSection();

        Table table =
                assertInstanceOf(Table.class, builder.build().getObjectList().get(0));

        assertTrue(table.isHeader());
        assertTrue(table.isSortable());
    }
}

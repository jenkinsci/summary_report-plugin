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
import hudson.plugins.summary_report.report.Field;
import hudson.plugins.summary_report.report.Section;
import hudson.plugins.summary_report.report.Tab;
import hudson.plugins.summary_report.report.Table;
import hudson.plugins.summary_report.report.Tabs;
import hudson.plugins.summary_report.report.Td;
import hudson.plugins.summary_report.report.Tr;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Pins the report model that {@link ParserXml} builds from a report file: which objects are created, in which
 * order, where they are attached and which values they carry. These tests describe the current behaviour, so
 * that the parser can be restructured without changing what is rendered.
 */
class ParserXmlModelTest {

    /** The documented example, relative to the project directory (the working directory of the tests). */
    private static final Path EXAMPLE = Path.of("docs", "examples", "summary-report.xml");

    @TempDir
    Path tmp;

    private static Section parse(Path file) {
        ParserXml parser = new ParserXml(file.toString());
        String error = parser.parse();
        assertTrue(error.isEmpty(), error);
        return parser.result();
    }

    private Section parse(String xml) throws IOException {
        Path file = Files.createTempFile(tmp, "report", ".xml");
        Files.writeString(file, xml, StandardCharsets.UTF_8);
        return parse(file);
    }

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
    }

    /** A cell that only has a value and, optionally, a font weight, an alignment and a width. */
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

    @Test
    void exampleReportIsReadIntoTheDocumentedModel() {
        Section section = parse(EXAMPLE);

        assertEquals("Build Summary", section.getSectionName());
        assertEquals("#1d4ed8", section.getfontColor());
        assertNull(section.getLine());
        assertNull(section.getColumn());
        // the file name is set by the build action, not by the parser
        assertNull(section.getFileName());

        // objects are kept in document order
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
    void absentAttributesStayNull() throws Exception {
        Section section =
                parse("<section><field/><table><tr><td/></tr></table>" + "<tabs><tab/></tabs><accordion/></section>");

        assertNull(section.getSectionName());
        assertNull(section.getfontColor());
        assertNull(section.getLine());
        assertNull(section.getColumn());
        assertEquals(4, section.getObjectList().size());

        assertField(section.getObjectList().get(0), null, null);

        Table table = assertInstanceOf(Table.class, section.getObjectList().get(1));
        assertNull(table.getSorttable());
        assertFalse(table.isSortable());
        assertEquals(1, table.getTrList().size());
        Td cell = cells(table, 0, 1).get(0);
        // a new Td has a default width and alignment, but a parsed cell without these attributes has none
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
    void unknownElementIsIgnored() throws Exception {
        Section section = parse("<section name=\"Lenient\">"
                + "<unknown name=\"ignored\" value=\"ignored\"/>"
                + "<wrapper><field name=\"wrapped\" value=\"still read\"/></wrapper>"
                + "<field name=\"known\" value=\"kept\"/>"
                + "</section>");

        assertEquals("Lenient", section.getSectionName());
        // the unknown elements create nothing, but known elements inside them are still read
        assertEquals(2, section.getObjectList().size());
        assertField(section.getObjectList().get(0), "wrapped", "still read");
        assertField(section.getObjectList().get(1), "known", "kept");
    }

    @Test
    void fieldDirectlyUnderTabsEndsUpInTheSection() throws Exception {
        Section section = parse("<section name=\"Lenient\"><tabs>"
                + "<field name=\"stray\" value=\"outside a tab\"/>"
                + "<tab name=\"Tab\"><field name=\"inner\" value=\"inside the tab\"/></tab>"
                + "</tabs></section>");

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
    void textAfterAFieldNestedInAFieldGoesToTheOpenCell() throws Exception {
        Section section = parse("<section><table><tr><td value=\"cell\">"
                + "<field name=\"f\"><field name=\"g\"/>xyz</field>"
                + "</td></tr></table></section>");

        // the inner field replaces the outer one and is attached when it ends, which is before the table ends
        assertEquals(2, section.getObjectList().size());
        assertField(section.getObjectList().get(0), "g", null);

        // the end of the inner field also closed the outer one, so the text that follows is read by the cell
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(1));
        assertEquals(1, table.getTrList().size());
        Td cell = cells(table, 0, 1).get(0);
        assertEquals("cell", cell.getTdValue());
        assertEquals("xyz", cell.getCdata());
    }

    @Test
    void textAfterACellNestedInACellGoesToTheOpenField() throws Exception {
        Section section = parse("<section><field name=\"f\"><table><tr>"
                + "<td value=\"a\"><td value=\"b\"/>xyz</td>"
                + "</tr></table></field></section>");

        // the table ends before the field; the inner cell replaced the outer one and has no text
        assertEquals(2, section.getObjectList().size());
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(0));
        assertEquals(1, table.getTrList().size());
        assertCell(cells(table, 0, 1).get(0), "b", null, null, null);

        // the end of the inner cell also closed the outer one, so the text that follows is read by the field
        assertField(section.getObjectList().get(1), "f", null, null, null, null, "xyz");
    }
}

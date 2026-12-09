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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.plugins.summary_report.report.Field;
import hudson.plugins.summary_report.report.Section;
import hudson.plugins.summary_report.report.Table;
import hudson.plugins.summary_report.report.Tr;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xml.sax.helpers.AttributesImpl;

class ParserXmlTest {

    @TempDir
    Path tmp;

    private ParserXml parserFor(String xml) throws IOException {
        Path file = Files.createTempFile(tmp, "report", ".xml");
        Files.writeString(file, xml, StandardCharsets.UTF_8);
        return new ParserXml(file.toString());
    }

    private static final String TABLE_ROW = "<tr>"
            + "<td value=\"value1\" fontattribute=\"bold\"   width=\"200\" align=\"left\"   />"
            + "<td value=\"value2\" fontattribute=\"normal\" width=\"70\"  align=\"center\" />"
            + "</tr>";

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "<section name=\"Section Test\"></section><section name=\"Section2 Test\"></section>",
                "<section name=\"Section Test\"></se",
                "<section name=\"Section Test\"><field name=\"TestFie value=\"Test succeeded\"/></section>",
                "<section name=\"Section Test\"><table>" + TABLE_ROW + "<tr></table></section>",
                "<section name=\"Section Test\"><accordion name=\"A\"><field name=\"F\" value=\"V\"/></accor</section>",
                "<section name=\"Section Test\"><tabs><tab name=\"Tab1\"><field name=\"F\" value=\"V\"/></tab>"
                        + "<tab name=\"Tab2\"></tabs></section>"
            })
    void invalidXmlIsRejected(String xml) throws Exception {
        assertFalse(parserFor(xml).parse().isEmpty(), "invalid XML must be reported as an error");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "<section name=\"Section Test\"><field name=\"TestField\" value=\"Test succeeded\"/>"
                        + "<field name=\"TestField2\" value=\"Test2 succeeded\">"
                        + "<![CDATA[+++ !@#$%^&*()_+{}[]|':;,.<> ]]></field></section>",
                "<section name=\"Section Test\"><table>" + TABLE_ROW + TABLE_ROW + "</table></section>",
                "<section name=\"Section Test\"><accordion name=\"A\"><field name=\"F\" value=\"V\"/>" + "<table>"
                        + TABLE_ROW + "</table></accordion></section>",
                "<section name=\"Section Test\"><tabs>"
                        + "<tab name=\"Tab1\"><field name=\"F\" value=\"V\"/><table>" + TABLE_ROW + "</table></tab>"
                        + "<tab name=\"Tab2\"><field name=\"F\" value=\"V\"/><table>" + TABLE_ROW + "</table></tab>"
                        + "</tabs></section>"
            })
    void validXmlIsParsed(String xml) throws Exception {
        ParserXml parser = parserFor(xml);
        String error = parser.parse();
        assertTrue(error.isEmpty(), error);
        assertNotNull(parser.result());
        assertEquals("Section Test", parser.result().getSectionName());
    }

    @Test
    void externalEntitiesAreNotResolved() throws Exception {
        Path secret = Files.writeString(tmp.resolve("secret.txt"), "TOP-SECRET", StandardCharsets.UTF_8);
        String xml = "<?xml version=\"1.0\"?>\n"
                + "<!DOCTYPE section [<!ENTITY xxe SYSTEM \"" + secret.toUri() + "\">]>\n"
                + "<section name=\"&xxe;\"><field name=\"f\" value=\"v\"/></section>";
        ParserXml parser = parserFor(xml);
        assertFalse(parser.parse().isEmpty(), "documents with a DOCTYPE must be rejected");
        Section section = parser.result();
        if (section != null) {
            assertFalse(String.valueOf(section.getSectionName()).contains("TOP-SECRET"));
        }
    }

    @Test
    void entityExpansionIsRejected() throws Exception {
        String xml = "<?xml version=\"1.0\"?>\n"
                + "<!DOCTYPE section [<!ENTITY a \"aaaaaaaaaa\"><!ENTITY b \"&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;\">]>\n"
                + "<section name=\"&b;\"/>";
        assertFalse(parserFor(xml).parse().isEmpty());
    }

    @Test
    void parsersDoNotShareState() throws Exception {
        ParserXml first = parserFor("<section name=\"first\"><field name=\"f\" value=\"1\"/></section>");
        ParserXml second = parserFor("<section name=\"second\"><field name=\"f\" value=\"2\"/></section>");
        assertTrue(first.parse().isEmpty());
        assertTrue(second.parse().isEmpty());
        assertEquals("first", first.result().getSectionName());
        assertEquals("second", second.result().getSectionName());
        assertEquals("1", ((Field) first.result().getObjectList().get(0)).getFieldValue());
    }

    @Test
    void singleCharacterCellIsKept() throws Exception {
        ParserXml parser = parserFor(
                "<section name=\"s\"><table><tr><td value=\"5\"/><td>5</td><td><![CDATA[7]]></td></tr></table></section>");
        String error = parser.parse();
        assertTrue(error.isEmpty(), error);
        Tr row = ((Table) parser.result().getObjectList().get(0)).getTrList().get(0);
        assertEquals("5", row.getTdList().get(0).getTdValue());
        assertNull(row.getTdList().get(0).getCdata());
        assertEquals("5", row.getTdList().get(1).getCdata());
        assertEquals("7", row.getTdList().get(2).getCdata());
    }

    @Test
    void singleCharacterFieldIsKept() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\"><field name=\"f\" value=\"5\"><![CDATA[x]]></field>"
                + "<field name=\"g\" value=\"v\">y</field></section>");
        String error = parser.parse();
        assertTrue(error.isEmpty(), error);
        Field first = (Field) parser.result().getObjectList().get(0);
        assertEquals("5", first.getFieldValue());
        assertEquals("x", first.getCdata());
        assertEquals("y", ((Field) parser.result().getObjectList().get(1)).getCdata());
    }

    @Test
    void whitespaceBetweenTagsCreatesNoContent() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\">\n"
                + "  <field name=\"f\" value=\"v\">\n  </field>\n"
                + "  <field name=\"g\" value=\"v\"> </field>\n"
                + "  <table>\n"
                + "    <tr>\n"
                + "      <td value=\"a\">\n      </td>\n"
                + "      <td value=\"b\"> </td>\n"
                + "      <td>5</td>\n"
                + "    </tr>\n"
                + "  </table>\n"
                + "</section>\n");
        String error = parser.parse();
        assertTrue(error.isEmpty(), error);
        assertEquals(3, parser.result().getObjectList().size());
        assertNull(((Field) parser.result().getObjectList().get(0)).getCdata());
        assertNull(((Field) parser.result().getObjectList().get(1)).getCdata());
        Table table = (Table) parser.result().getObjectList().get(2);
        assertEquals(1, table.getTrList().size());
        Tr row = table.getTrList().get(0);
        assertEquals(3, row.getTdList().size());
        assertNull(row.getTdList().get(0).getCdata());
        assertNull(row.getTdList().get(1).getCdata());
        assertEquals("5", row.getTdList().get(2).getCdata());
    }

    @Test
    void indentedCdataBlockGivesExactlyItsContent() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\">\n"
                + "  <field name=\"Notes\" value=\"v\">\n"
                + "    <![CDATA[Compiled 128 classes in 14.2 s\n"
                + "Packaged summary_report.hpi (212 KB)]]>\n"
                + "  </field>\n"
                + "</section>\n");
        String error = parser.parse();
        assertTrue(error.isEmpty(), error);
        assertEquals(
                "Compiled 128 classes in 14.2 s\nPackaged summary_report.hpi (212 KB)",
                ((Field) parser.result().getObjectList().get(0)).getCdata());
    }

    @Test
    void exampleReportNotesFieldHasExactlyItsText() {
        ParserXml parser =
                new ParserXml(Path.of("docs", "examples", "summary-report.xml").toString());
        String error = parser.parse();
        assertTrue(error.isEmpty(), error);
        Field notes = parser.result().getObjectList().stream()
                .filter(Field.class::isInstance)
                .map(Field.class::cast)
                .filter(field -> "Notes".equals(field.getFieldName()))
                .findFirst()
                .orElseThrow();
        assertEquals("Compiled 128 classes in 14.2 s\nPackaged summary_report.hpi (212 KB)", notes.getCdata());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "<section><tr><td value=\"v\"/></tr></section>",
                "<section><tr/></section>",
                "<section><table><td value=\"v\"/></table></section>"
            })
    void strayRowOrCellIsNotAnError(String xml) throws Exception {
        ParserXml parser = parserFor(xml);
        assertEquals("", parser.parse());
        assertNotNull(parser.result());
    }

    @Test
    void rowOutsideTableIsDropped() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\"><field name=\"f\" value=\"1\"/>"
                + "<tr><td value=\"x\"/></tr><field name=\"g\" value=\"2\"/></section>");
        assertEquals("", parser.parse());
        assertEquals("s", parser.result().getSectionName());
        assertEquals(2, parser.result().getObjectList().size());
        assertEquals("1", ((Field) parser.result().getObjectList().get(0)).getFieldValue());
        assertEquals("2", ((Field) parser.result().getObjectList().get(1)).getFieldValue());
    }

    @Test
    void emptyRowOutsideTableIsDropped() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\"><field name=\"f\" value=\"1\"/><tr/></section>");
        assertEquals("", parser.parse());
        assertEquals(1, parser.result().getObjectList().size());
        assertEquals("1", ((Field) parser.result().getObjectList().get(0)).getFieldValue());
    }

    @Test
    void cellOutsideRowIsDropped() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\"><field name=\"f\" value=\"1\"/>"
                + "<table><td value=\"x\"/><tr><td value=\"a\"/></tr></table></section>");
        assertEquals("", parser.parse());
        assertEquals(2, parser.result().getObjectList().size());
        assertEquals("1", ((Field) parser.result().getObjectList().get(0)).getFieldValue());
        Table table = (Table) parser.result().getObjectList().get(1);
        assertEquals(1, table.getTrList().size());
        assertEquals(1, table.getTrList().get(0).getTdList().size());
        assertEquals("a", table.getTrList().get(0).getTdList().get(0).getTdValue());
    }

    @Test
    void rowAfterClosedTableIsNotAddedToThatTable() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\"><table><tr><td value=\"a\"/></tr></table>"
                + "<tr><td value=\"x\"/></tr></section>");
        assertEquals("", parser.parse());
        assertEquals(1, parser.result().getObjectList().size());
        Table table = (Table) parser.result().getObjectList().get(0);
        assertEquals(1, table.getTrList().size());
        assertEquals("a", table.getTrList().get(0).getTdList().get(0).getTdValue());
    }

    @Test
    void cellAfterClosedRowIsNotAddedToThatRow() throws Exception {
        ParserXml parser =
                parserFor("<section name=\"s\"><table><tr><td value=\"a\"/></tr><td value=\"x\"/></table></section>");
        assertEquals("", parser.parse());
        Table table = (Table) parser.result().getObjectList().get(0);
        assertEquals(1, table.getTrList().size());
        assertEquals(1, table.getTrList().get(0).getTdList().size());
        assertEquals("a", table.getTrList().get(0).getTdList().get(0).getTdValue());
    }

    @Test
    void normalTableKeepsItsRowsAndCells() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\"><table>" + TABLE_ROW + TABLE_ROW + "</table></section>");
        assertEquals("", parser.parse());
        assertEquals(1, parser.result().getObjectList().size());
        Table table = (Table) parser.result().getObjectList().get(0);
        assertEquals(2, table.getTrList().size());
        for (Tr row : table.getTrList()) {
            assertEquals(2, row.getTdList().size());
            assertEquals("value1", row.getTdList().get(0).getTdValue());
            assertEquals("value2", row.getTdList().get(1).getTdValue());
        }
    }

    @Test
    void textDeliveredInSeveralChunksIsJoined() throws Exception {
        ParserXml.Analyse handler = new ParserXml.Analyse();
        handler.startElement("", "", "section", new AttributesImpl());
        handler.startElement("", "", "field", new AttributesImpl());
        handler.characters("a".toCharArray(), 0, 1);
        handler.characters(" ".toCharArray(), 0, 1);
        handler.characters("b".toCharArray(), 0, 1);
        handler.endElement("", "", "field");
        handler.endElement("", "", "section");
        assertEquals("a b", ((Field) handler.getSection().getObjectList().get(0)).getCdata());
    }
}

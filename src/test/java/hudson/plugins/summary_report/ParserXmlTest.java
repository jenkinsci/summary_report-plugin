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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import hudson.plugins.summary_report.report.Accordion;
import hudson.plugins.summary_report.report.Card;
import hudson.plugins.summary_report.report.Field;
import hudson.plugins.summary_report.report.Section;
import hudson.plugins.summary_report.report.Table;
import hudson.plugins.summary_report.report.Tabs;
import hudson.plugins.summary_report.report.Td;
import hudson.plugins.summary_report.report.Tr;
import java.io.CharConversionException;
import java.io.IOException;
import java.io.StringReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.xml.XMLConstants;
import javax.xml.parsers.SAXParserFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.ext.EntityResolver2;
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

    @Test
    void fieldDeltaAttributesAreRead() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\"><field name=\"Warnings\" value=\"3\" delta=\"true\""
                + " higher-is-better=\"false\"/></section>");
        assertEquals("", parser.parse());
        Field field = (Field) parser.result().getObjectList().get(0);
        assertTrue(field.isDelta());
        assertFalse(field.isHigherIsBetter());
    }

    @Test
    void sectionOrderIsRead() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\" order=\"-2\"/>");
        assertEquals("", parser.parse());
        assertEquals(-2, parser.result().getOrder());
    }

    @Test
    void malformedXmlErrorHasThePositionAndNotThePath() throws Exception {
        Path file = tmp.resolve("broken.xml");
        Files.writeString(
                file, "<section name=\"s\">\n  <field name=\"f\" value=\"v\"/>\n</sec", StandardCharsets.UTF_8);
        ParserXml parser = new ParserXml(file.toString());
        String error = parser.parse();
        assertTrue(error.matches("line 3, column \\d+: .+"), error);
        assertFalse(error.contains("systemId"), error);
        assertFalse(error.contains("SAXParseException"), error);
        assertFalse(error.contains("broken.xml"), error);
        assertFalse(error.contains(tmp.toString()), error);
        assertFalse(error.contains(tmp.toUri().toString()), error);
        assertFalse(error.contains(tmp.getFileName().toString()), error);
        assertNull(parser.result());
    }

    @Test
    void missingFileErrorDoesNotHaveThePath() {
        ParserXml parser = new ParserXml(tmp.resolve("missing.xml").toString());
        String error = parser.parse();
        assertEquals("the file could not be read", error);
        assertFalse(error.contains("missing.xml"), error);
        assertFalse(error.contains(tmp.toString()), error);
        assertNull(parser.result());
    }

    @Test
    void invalidUtf8KeepsTheMessageOfTheParser() throws Exception {
        Path file = tmp.resolve("encoding.xml");
        byte[] content = "<section name=\"a?b\"/>".getBytes(StandardCharsets.UTF_8);
        content[16] = (byte) 0xFF;
        Files.write(file, content);
        ParserXml parser = new ParserXml(file.toString());
        String error = parser.parse();
        assertTrue(error.matches("line 1, column \\d+: .+"), error);
        assertFalse(error.contains("the file could not be read"), error);
        assertFalse(error.contains("encoding.xml"), error);
        assertFalse(error.contains(tmp.toString()), error);
        assertFalse(error.contains(tmp.getFileName().toString()), error);
        assertNull(parser.result());
    }

    @Test
    void onlyAnEncodingErrorKeepsTheMessageOfTheException() {
        assertEquals("bad byte", ParserXml.unreadable(new CharConversionException("bad byte")));
        assertEquals("Input length = 1", ParserXml.unreadable(new MalformedInputException(1)));
        assertEquals("the file is not valid UTF-8", ParserXml.unreadable(new CharConversionException()));
        assertEquals("the file is not valid UTF-8", ParserXml.unreadable(new CharConversionException(" ")));
        assertEquals("the file could not be read", ParserXml.unreadable(new IOException("C:\\secret\\report.xml")));
        assertEquals(
                "the file could not be read", ParserXml.unreadable(new NoSuchFileException("C:\\secret\\report.xml")));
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

    private static final String MARKER = "XXE-MARKER-7f3a9c";

    /** An external DTD that declares the entity used by the two documents below. */
    private static final String EXTERNAL_DTD = "<!ENTITY leaked \"" + MARKER + "\">";

    private static final String LEAKING_SECTION =
            "<section name=\"s\"><field name=\"f\" value=\"v\">&leaked;</field></section>";

    private static String withExternalDtd(String uri) {
        return "<?xml version=\"1.0\"?>\n<!DOCTYPE section SYSTEM \"" + uri + "\">\n" + LEAKING_SECTION;
    }

    private static String withExternalParameterEntity(String uri) {
        return "<?xml version=\"1.0\"?>\n<!DOCTYPE section [<!ENTITY % ext SYSTEM \"" + uri + "\"> %ext;]>\n"
                + LEAKING_SECTION;
    }

    private static String withExternalGeneralEntity(String uri) {
        return "<?xml version=\"1.0\"?>\n<!DOCTYPE section [<!ENTITY xxe SYSTEM \"" + uri + "\">]>\n"
                + "<section name=\"s\"><field name=\"f\" value=\"v\">&xxe;</field>"
                + "<table><tr><td>&xxe;</td></tr></table></section>";
    }

    /** Every text of the parsed model that these tests could leak into. */
    private static String modelText(Section section) {
        StringBuilder text = new StringBuilder();
        if (section != null) {
            text.append(section.getSectionName()).append('\n');
            for (Object object : section.getObjectList()) {
                if (object instanceof Field) {
                    Field field = (Field) object;
                    text.append(field.getFieldName()).append('\n');
                    text.append(field.getFieldValue()).append('\n');
                    text.append(field.getCdata()).append('\n');
                } else if (object instanceof Table) {
                    for (Tr row : ((Table) object).getTrList()) {
                        for (Td cell : row.getTdList()) {
                            text.append(cell.getTdValue()).append('\n');
                            text.append(cell.getCdata()).append('\n');
                        }
                    }
                }
            }
        }
        return text.toString();
    }

    private void assertRejectedWithoutLeak(String xml) throws IOException {
        ParserXml parser = parserFor(xml);
        String error = parser.parse();
        assertFalse(modelText(parser.result()).contains(MARKER), "the marker reached the parsed model");
        assertFalse(error.contains(MARKER), error);
        assertTrue(error.contains("DOCTYPE"), "expected the DOCTYPE to be refused, but got: " + error);
        assertNull(parser.result());
    }

    @Test
    void externalGeneralEntityInTextNeverReachesTheModel() throws Exception {
        Path secret = Files.writeString(tmp.resolve("secret.txt"), MARKER, StandardCharsets.UTF_8);
        assertRejectedWithoutLeak(withExternalGeneralEntity(secret.toUri().toString()));
    }

    @Test
    void externalDtdFileIsNotLoaded() throws Exception {
        Path dtd = Files.writeString(tmp.resolve("external.dtd"), EXTERNAL_DTD, StandardCharsets.UTF_8);
        assertRejectedWithoutLeak(withExternalDtd(dtd.toUri().toString()));
    }

    @Test
    void externalParameterEntityFileIsNotLoaded() throws Exception {
        Path dtd = Files.writeString(tmp.resolve("external.dtd"), EXTERNAL_DTD, StandardCharsets.UTF_8);
        assertRejectedWithoutLeak(withExternalParameterEntity(dtd.toUri().toString()));
    }

    @Test
    void externalDtdAndEntitiesAreNeverFetchedOverTheNetwork() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            byte[] body = EXTERNAL_DTD.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/external.dtd";
            assertRejectedWithoutLeak(withExternalDtd(url));
            assertRejectedWithoutLeak(withExternalParameterEntity(url));
            assertRejectedWithoutLeak(withExternalGeneralEntity(url));
            assertEquals(0, requests.get(), "the parser must not open a connection");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void entityResolverIsNeverAskedForAnExternalResource() throws Exception {
        Path dtd = Files.writeString(tmp.resolve("external.dtd"), EXTERNAL_DTD, StandardCharsets.UTF_8);
        String uri = dtd.toUri().toString();
        List<String> asked = new ArrayList<>();
        XMLReader reader = ParserXml.newSecureFactory().newSAXParser().getXMLReader();
        reader.setEntityResolver(new EntityResolver2() {
            @Override
            public InputSource getExternalSubset(String name, String baseURI) {
                return null;
            }

            @Override
            public InputSource resolveEntity(String name, String publicId, String baseURI, String systemId) {
                asked.add(systemId);
                return new InputSource(new StringReader(""));
            }

            @Override
            public InputSource resolveEntity(String publicId, String systemId) {
                asked.add(systemId);
                return new InputSource(new StringReader(""));
            }
        });
        for (String xml :
                List.of(withExternalDtd(uri), withExternalParameterEntity(uri), withExternalGeneralEntity(uri))) {
            assertThrows(SAXException.class, () -> reader.parse(new InputSource(new StringReader(xml))));
        }
        assertEquals(List.of(), asked, "no external resource may be looked up");
    }

    @Test
    void billionLaughsIsRefusedQuickly() throws Exception {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\"?>\n<!DOCTYPE section [<!ENTITY lol0 \"lol\">");
        for (int level = 1; level <= 9; level++) {
            xml.append("<!ENTITY lol").append(level).append(" \"");
            for (int i = 0; i < 10; i++) {
                xml.append("&lol").append(level - 1).append(';');
            }
            xml.append("\">");
        }
        xml.append("]>\n<section name=\"s\"><field name=\"f\" value=\"v\">&lol9;</field></section>");
        ParserXml parser = parserFor(xml.toString());
        String error = assertTimeoutPreemptively(Duration.ofSeconds(5), parser::parse);
        assertTrue(error.contains("DOCTYPE"), "expected the DOCTYPE to be refused, but got: " + error);
        assertNull(parser.result());
    }

    @Test
    void doctypeWithoutEntitiesIsRejected() throws Exception {
        ParserXml parser = parserFor("<?xml version=\"1.0\"?>\n<!DOCTYPE section>\n"
                + "<section name=\"s\"><field name=\"f\" value=\"v\"/></section>");
        String error = parser.parse();
        assertTrue(error.contains("DOCTYPE"), "expected the DOCTYPE to be refused, but got: " + error);
        assertNull(parser.result());
    }

    @Test
    void factoryIsHardened() throws Exception {
        SAXParserFactory factory = ParserXml.newSecureFactory();
        assertTrue(factory.getFeature(XMLConstants.FEATURE_SECURE_PROCESSING));
        assertTrue(factory.getFeature("http://apache.org/xml/features/disallow-doctype-decl"));
        assertFalse(factory.getFeature("http://xml.org/sax/features/external-general-entities"));
        assertFalse(factory.getFeature("http://xml.org/sax/features/external-parameter-entities"));
        assertFalse(factory.getFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd"));
        assertFalse(factory.isXIncludeAware());
        assertFalse(factory.isValidating());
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
    void statusIsReadOnFieldsAndCells() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\"><field name=\"Result\" value=\"PASSED\" status=\"success\"/>"
                + "<field name=\"Other\" value=\"?\" status=\"passed\"/>"
                + "<table><tr><td value=\"FAILED\" status=\"FAILURE\"/></tr></table></section>");
        String error = parser.parse();
        assertTrue(error.isEmpty(), error);
        List<Object> objects = parser.result().getObjectList();
        Field field = (Field) objects.get(0);
        assertEquals("success", field.getBuildStatus());
        assertEquals("field", field.getStatus());
        // an unknown status is not an error: it is ignored when the field is shown
        Field unknown = (Field) objects.get(1);
        assertEquals("passed", unknown.getBuildStatus());
        assertNull(unknown.getSafeBuildStatus());
        Td cell = ((Table) objects.get(2)).getTrList().get(0).getTdList().get(0);
        // as currentBuild.currentResult writes it
        assertEquals("FAILURE", cell.getBuildStatus());
        assertEquals("red", cell.getSafeBuildStatus().getIconName());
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
    void accordionOpenIsRead() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\"><accordion name=\"a\" open=\"yes\"/>"
                + "<accordion name=\"b\" open=\"true\"/><accordion name=\"c\" open=\" TRUE \"/>"
                + "<accordion name=\"d\"/><accordion name=\"e\" open=\"no\"/><accordion name=\"f\" open=\"\"/>"
                + "</section>");
        assertEquals("", parser.parse());
        List<Object> objects = parser.result().getObjectList();
        assertEquals(6, objects.size());
        assertTrue(((Accordion) objects.get(0)).isOpen());
        assertTrue(((Accordion) objects.get(1)).isOpen());
        assertTrue(((Accordion) objects.get(2)).isOpen());
        assertFalse(((Accordion) objects.get(3)).isOpen());
        assertFalse(((Accordion) objects.get(4)).isOpen());
        assertFalse(((Accordion) objects.get(5)).isOpen());
    }

    @Test
    void cardTitleAndFieldAreParsed() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\">"
                + "<card title=\"Build Information\">"
                + "<field name=\"Build Status\" value=\"Success\"/>"
                + "</card>"
                + "</section>");

        assertEquals("", parser.parse());

        Section section = parser.result();
        assertNotNull(section);
        assertEquals(1, section.getObjectList().size());

        Card card = (Card) section.getObjectList().get(0);
        assertEquals("Build Information", card.getTitle());
        assertEquals(1, card.getObjectList().size());

        Field field = (Field) card.getObjectList().get(0);
        assertEquals("Build Status", field.getFieldName());
        assertEquals("Success", field.getFieldValue());
    }

    @Test
    void tableInsideCardIsParsed() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\">"
                + "<card title=\"Build Information\">"
                + "<table><tr><td value=\"Build Status\"/>"
                + "<td value=\"Success\"/></tr></table>"
                + "</card>"
                + "</section>");

        assertEquals("", parser.parse());

        Section section = parser.result();
        Card card = (Card) section.getObjectList().get(0);

        assertEquals(1, card.getObjectList().size());

        Table table = (Table) card.getObjectList().get(0);
        assertEquals(1, table.getTrList().size());
        assertEquals(2, table.getTrList().get(0).getTdList().size());
        assertEquals("Build Status", table.getTrList().get(0).getTdList().get(0).getTdValue());
        assertEquals("Success", table.getTrList().get(0).getTdList().get(1).getTdValue());
    }

    @Test
    void tabsInsideCardAreParsed() throws Exception {
        ParserXml parser = parserFor("<section name=\"s\">"
                + "<card title=\"Build Information\">"
                + "<tabs>"
                + "<tab name=\"Details\">"
                + "<field name=\"Build Status\" value=\"Success\"/>"
                + "</tab>"
                + "</tabs>"
                + "</card>"
                + "</section>");

        assertEquals("", parser.parse());

        Section section = parser.result();
        Card card = (Card) section.getObjectList().get(0);

        assertEquals(1, card.getObjectList().size());

        Tabs tabs = (Tabs) card.getObjectList().get(0);
        assertEquals(1, tabs.getTabList().size());
        assertEquals("Details", tabs.getTabList().get(0).getTabName());

        Field field = (Field) tabs.getTabList().get(0).getObjectList().get(0);
        assertEquals("Build Status", field.getFieldName());
        assertEquals("Success", field.getFieldValue());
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

    @Test
    void invalidPathErrorDoesNotHaveThePath() {
        ParserXml parser = new ParserXml("secret\0report.xml");
        String error = parser.parse();
        assertEquals("the file could not be read", error);
        assertNull(parser.result());
    }

    private Path writeBytes(String name, String xml, long size) throws IOException {
        Path file = tmp.resolve(name);
        Files.writeString(file, xml + " ".repeat((int) size - xml.length()), StandardCharsets.UTF_8);
        assertEquals(size, Files.size(file));
        return file;
    }

    @Test
    void fileAtTheSizeLimitIsRead() throws Exception {
        assertEquals(1048576L, ParserTree.MAX_BYTES);
        Path file = writeBytes("at-limit.xml", "<section name=\"big\"/>", ParserTree.MAX_BYTES);
        ParserXml parser = new ParserXml(file.toString());

        assertEquals("", parser.parse());
        assertEquals("big", parser.result().getSectionName());
    }

    @Test
    void fileOverTheSizeLimitIsRefused() throws Exception {
        Path file = writeBytes("over-limit.xml", "<section name=\"big\"/>", ParserTree.MAX_BYTES + 1);
        ParserXml parser = new ParserXml(file.toString());

        assertEquals("the file is 1048577 bytes, the limit for an XML report is 1048576 bytes (1 MiB)", parser.parse());
        assertNull(parser.result());
    }

    @Test
    void fileOverTheSizeLimitIsRefusedBeforeItIsParsed() throws Exception {
        // the same broken XML in a small file is a parse error with a position
        String broken = "<section name=\"big\"><field name=\"f\" </sec";
        assertTrue(parserFor(broken).parse().startsWith("line 1, column "));

        Path file = writeBytes("over-limit-broken.xml", broken, ParserTree.MAX_BYTES + 1);
        ParserXml parser = new ParserXml(file.toString());

        assertEquals("the file is 1048577 bytes, the limit for an XML report is 1048576 bytes (1 MiB)", parser.parse());
        assertNull(parser.result());
    }

    /** A section with other elements nested in it, one in the other: {@code elements} elements in all. */
    private static String nested(int elements, String name) {
        return "<section name=\"deep\">" + ("<" + name + ">").repeat(elements - 1)
                + ("</" + name + ">").repeat(elements - 1) + "</section>";
    }

    @ParameterizedTest
    @ValueSource(strings = {"x", "accordion", "section"})
    void nestingUpToTheDepthLimitIsRead(String name) throws Exception {
        assertEquals(16, ParserTree.MAX_DEPTH);
        ParserXml parser = parserFor(nested(ParserTree.MAX_DEPTH, name));

        assertEquals("", parser.parse());
        assertNotNull(parser.result());
    }

    @ParameterizedTest
    @ValueSource(strings = {"x", "accordion", "section"})
    void nestingOverTheDepthLimitIsRefused(String name) throws Exception {
        ParserXml parser = parserFor(nested(ParserTree.MAX_DEPTH + 1, name));
        String error = parser.parse();

        assertTrue(error.matches("line 1, column \\d+: the report is nested deeper than 16 elements"), error);
        assertNull(parser.result());
    }

    @Test
    void veryDeepNestingIsRefused() throws Exception {
        ParserXml parser = parserFor(nested(5000, "x"));
        String error = assertTimeoutPreemptively(Duration.ofSeconds(5), parser::parse);

        assertTrue(error.matches("line 1, column \\d+: the report is nested deeper than 16 elements"), error);
        assertNull(parser.result());
    }

    @Test
    void closedElementsDoNotCountForTheDepthLimit() throws Exception {
        // 16 levels deep, many times: the count goes down when an element ends
        String siblings = "<x/>".repeat(100);
        String xml = "<section name=\"wide\">" + ("<a>".repeat(14) + siblings + "</a>".repeat(14)).repeat(20)
                + "<field name=\"f\" value=\"v\"/></section>";
        ParserXml parser = parserFor(xml);

        assertEquals("", parser.parse());
        assertEquals("wide", parser.result().getSectionName());
        assertEquals(1, parser.result().getObjectList().size());

        // one level more inside the same shape is refused
        String tooDeep =
                "<section name=\"wide\">" + "<a>".repeat(14) + "<x/><x><y/></x>" + "</a>".repeat(14) + "</section>";
        String error = parserFor(tooDeep).parse();
        assertTrue(error.matches("line 1, column \\d+: the report is nested deeper than 16 elements"), error);
    }

    @Test
    void depthLimitWithoutLocatorGivesThePlainMessage() throws Exception {
        ParserXml.Analyse handler = new ParserXml.Analyse();
        for (int i = 0; i < ParserTree.MAX_DEPTH; i++) {
            handler.startElement("", "", "x", new AttributesImpl());
        }
        SAXException refused =
                assertThrows(SAXException.class, () -> handler.startElement("", "", "x", new AttributesImpl()));
        assertEquals(SAXException.class, refused.getClass());
        assertEquals("the report is nested deeper than 16 elements", refused.getMessage());
    }
}

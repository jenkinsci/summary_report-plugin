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
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.plugins.summary_report.report.Field;
import hudson.plugins.summary_report.report.Section;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
}

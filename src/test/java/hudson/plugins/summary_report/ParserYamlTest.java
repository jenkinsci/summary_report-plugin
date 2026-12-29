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
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for {@link ParserYaml}: the model it builds, the documents it refuses and the limits it applies.
 *
 * <p>The format is the one of {@link ParserJson}, so the cases of {@link ParserJsonTest} are repeated here.
 * Where a case does not depend on the layout it is written in flow style with single quotes, which is close to
 * the JSON of that test. Expected messages are written with single quotes and converted by {@link #q(String)}.
 */
class ParserYamlTest {

    /** The documented examples, relative to the project directory (the working directory of the tests). */
    private static final Path YAML_EXAMPLE = Path.of("docs", "examples", "summary-report.yaml");

    private static final Path JSON_EXAMPLE = Path.of("docs", "examples", "summary-report.json");

    private static final Path XML_EXAMPLE = Path.of("docs", "examples", "summary-report.xml");

    /** Where an error was found, as it ends a message. */
    private static final String POSITION = " \\(line \\d+, column \\d+\\)";

    @TempDir
    Path tmp;

    private static String q(String message) {
        return message.replace('\'', '"');
    }

    private Path write(String content) throws IOException {
        Path file = Files.createTempFile(tmp, "report", ".yaml");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private static Section parseFile(Path file) {
        ParserYaml parser = new ParserYaml(file.toString());
        String error = parser.parse();
        assertTrue(error.isEmpty(), error);
        assertNotNull(parser.result());
        return parser.result();
    }

    private Section parse(String yaml) throws IOException {
        return parseFile(write(yaml));
    }

    /** Parse a file that must be refused, and check the contract for errors. */
    private static String errorOfFile(Path file) {
        ParserYaml parser = new ParserYaml(file.toString());
        String error = parser.parse();
        assertNotNull(error);
        assertFalse(error.isEmpty(), "an error was expected");
        assertNull(parser.result(), "no result after an error");
        return error;
    }

    private String errorOf(String yaml) throws IOException {
        return errorOfFile(write(yaml));
    }

    /** The document is refused with exactly this message, followed by the position of the error. */
    private void assertError(String expected, String yaml) throws IOException {
        String error = errorOf(yaml);
        assertTrue(error.startsWith(q(expected) + " (line "), error);
        assertTrue(error.substring(q(expected).length()).matches(POSITION), error);
    }

    private static String content(String entries) {
        return "{'section':{'content':[" + entries + "]}}";
    }

    private static Field field(Object object) {
        return assertInstanceOf(Field.class, object);
    }

    private static Section parseXml(Path file) {
        ParserXml xml = new ParserXml(file.toString());
        assertEquals("", xml.parse());
        return xml.result();
    }

    private static Section parseJson(Path file) {
        ParserJson json = new ParserJson(file.toString());
        assertEquals("", json.parse());
        return json.result();
    }

    // ---- the model
    @Test
    void cardWithFieldIsParsed() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - type: card
                      title: Build Information
                      content:
                        - type: field
                          name: Build
                          value: Successful
                """);

        assertEquals(1, section.getObjectList().size());
        Card card = assertInstanceOf(Card.class, section.getObjectList().get(0));
        assertEquals("Build Information", card.getTitle());
        assertEquals(1, card.getObjectList().size());

        Field field = field(card.getObjectList().get(0));
        assertEquals("Build", field.getFieldName());
        assertEquals("Successful", field.getFieldValue());
    }

    @Test
    void exampleGivesTheSameModelAsTheJsonAndXmlExamples() {
        String expected = ParserJsonTest.describe(parseXml(XML_EXAMPLE));
        // the comparison would be worthless if the description left the content out
        assertTrue(expected.contains("cell|UNSTABLE|#fef9c3|#854d0e|bold|2 tests failed|null|center|null"));
        assertTrue(expected.contains("field|field|SpotBugs|0 issues|null|null|green|null"));
        assertTrue(expected.contains("Compiled 128 classes in 14.2 s\nPackaged summary_report.hpi (212 KB)"));

        String yaml = ParserJsonTest.describe(parseFile(YAML_EXAMPLE));
        assertEquals(expected, yaml);
        assertEquals(ParserJsonTest.describe(parseJson(JSON_EXAMPLE)), yaml);
    }

    @Test
    void contentOrderIsKept() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - type: field
                      name: a
                    - type: accordion
                      name: b
                    - type: table
                      rows: []
                    - type: tabs
                      tabs: []
                    - type: field
                      name: c
                """);

        List<Object> objects = section.getObjectList();
        assertEquals(5, objects.size());
        assertEquals("a", field(objects.get(0)).getFieldName());
        assertEquals("b", assertInstanceOf(Accordion.class, objects.get(1)).getAccordionName());
        assertTrue(assertInstanceOf(Table.class, objects.get(2)).getTrList().isEmpty());
        assertTrue(assertInstanceOf(Tabs.class, objects.get(3)).getTabList().isEmpty());
        assertEquals("c", field(objects.get(4)).getFieldName());
    }

    @Test
    void typeMayBeTheLastKey() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - name: acc
                      content:
                        - value: v
                          type: field
                      type: accordion
                """);

        Accordion accordion =
                assertInstanceOf(Accordion.class, section.getObjectList().get(0));
        assertEquals("acc", accordion.getAccordionName());
        assertEquals("v", field(accordion.getObjectList().get(0)).getFieldValue());
    }

    @Test
    void sectionAttributesAreRead() throws Exception {
        Section section = parse("""
                section:
                  name: Summary
                  fontcolor: "#1d4ed8"
                  order: -2
                """);

        assertEquals("Summary", section.getSectionName());
        assertEquals("#1d4ed8", section.getfontColor());
        assertEquals(-2, section.getOrder());
        assertEquals(3, parse("section:\n  order: \"3\"\n").getOrder());
        assertNull(section.getLine());
        assertNull(section.getColumn());
        // the file name is set by the build action, not by the parser
        assertNull(section.getFileName());
        assertTrue(section.getObjectList().isEmpty());
    }

    @Test
    void fieldAttributesAndTextAreRead() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - type: field
                      name: n
                      value: v
                      href: h
                      titlecolor: red
                      detailcolor: blue
                      status: success
                      delta: true
                      higher-is-better: false
                      text: " two\\nlines "
                """);

        Field field = field(section.getObjectList().get(0));
        assertEquals("n", field.getFieldName());
        assertEquals("v", field.getFieldValue());
        assertEquals("h", field.getHref());
        assertEquals("red", field.getTitleColor());
        assertEquals("blue", field.getDetailColor());
        assertEquals("success", field.getBuildStatus());
        assertTrue(field.isDelta());
        assertFalse(field.isHigherIsBetter());
        // the text is taken as it is written
        assertEquals(" two\nlines ", field.getCdata());
    }

    @Test
    void blockScalarsAreText() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - type: field
                      name: literal
                      text: |
                        first line
                          second line
                    - type: field
                      name: stripped
                      text: |-
                        first line
                        second line
                    - type: field
                      name: folded
                      text: >-
                        one
                        line
                    - type: field
                      name: plain
                      value: continued on
                        the next line
                """);

        assertEquals(
                "first line\n  second line\n",
                field(section.getObjectList().get(0)).getCdata());
        assertEquals(
                "first line\nsecond line", field(section.getObjectList().get(1)).getCdata());
        assertEquals("one line", field(section.getObjectList().get(2)).getCdata());
        assertEquals(
                "continued on the next line",
                field(section.getObjectList().get(3)).getFieldValue());
    }

    @Test
    void cellAttributesAndTextAreRead() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - type: table
                      sorttable: yes
                      rows:
                        - - value: v
                            bgcolor: b
                            fontcolor: f
                            fontattribute: bold
                            title: t
                            href: h
                            align: right
                            width: 50
                            status: failure
                            text: cell text
                          - { value: second }
                        - []
                """);

        Table table = assertInstanceOf(Table.class, section.getObjectList().get(0));
        assertEquals("yes", table.getSorttable());
        assertTrue(table.isSortable());
        assertEquals(2, table.getTrList().size());
        assertTrue(table.getTrList().get(1).getTdList().isEmpty());
        List<Td> cells = table.getTrList().get(0).getTdList();
        assertEquals(2, cells.size());
        Td cell = cells.get(0);
        assertEquals("v", cell.getTdValue());
        assertEquals("b", cell.getBgColor());
        assertEquals("f", cell.getFontColor());
        assertEquals("bold", cell.getFontAttribute());
        assertEquals("t", cell.getTitle());
        assertEquals("h", cell.getHref());
        assertEquals("right", cell.getAlign());
        assertEquals("50", cell.getWidth());
        assertEquals("failure", cell.getBuildStatus());
        assertEquals("cell text", cell.getCdata());
        assertEquals("second", cells.get(1).getTdValue());
    }

    @Test
    void emptyTextIsNoText() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - { type: field, text: "" }
                    - { type: table, rows: [[{ text: '' }]] }
                    - type: field
                      text: |
                """);

        assertNull(field(section.getObjectList().get(0)).getCdata());
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(1));
        assertNull(table.getTrList().get(0).getTdList().get(0).getCdata());
        assertNull(field(section.getObjectList().get(2)).getCdata());
    }

    @Test
    void tabsAndAccordionTakeFieldsAndTables() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - type: tabs
                      tabs:
                        - name: one
                          content:
                            - { type: field, name: f }
                            - type: table
                              rows:
                                - - { value: c }
                        - name: two
                    - type: accordion
                      name: acc
                      content:
                        - { type: table, rows: [] }
                        - { type: field, name: g }
                    - { type: field, name: after }
                """);

        assertEquals(3, section.getObjectList().size());
        Tabs tabs = assertInstanceOf(Tabs.class, section.getObjectList().get(0));
        assertEquals(2, tabs.getTabList().size());
        Tab one = tabs.getTabList().get(0);
        assertEquals("one", one.getTabName());
        assertEquals(2, one.getObjectList().size());
        assertEquals("f", field(one.getObjectList().get(0)).getFieldName());
        assertInstanceOf(Table.class, one.getObjectList().get(1));
        assertEquals("two", tabs.getTabList().get(1).getTabName());
        assertTrue(tabs.getTabList().get(1).getObjectList().isEmpty());

        Accordion accordion =
                assertInstanceOf(Accordion.class, section.getObjectList().get(1));
        assertEquals(2, accordion.getObjectList().size());
        assertInstanceOf(Table.class, accordion.getObjectList().get(0));
        assertEquals("g", field(accordion.getObjectList().get(1)).getFieldName());

        // a field after an accordion belongs to the section again
        assertEquals("after", field(section.getObjectList().get(2)).getFieldName());
    }

    @Test
    void absentAttributesStayNull() throws Exception {
        Section section = parse(content(
                "{'type':'field'},{'type':'table','rows':[[{}]]},{'type':'tabs','tabs':[{}]},{'type':'accordion'}"));

        assertNull(section.getSectionName());
        assertNull(section.getfontColor());
        assertEquals(4, section.getObjectList().size());

        Field field = field(section.getObjectList().get(0));
        assertNull(field.getFieldName());
        assertNull(field.getFieldValue());
        assertNull(field.getHref());
        assertNull(field.getTitleColor());
        assertNull(field.getDetailColor());
        assertNull(field.getCdata());
        assertNull(field.getBuildStatus());

        Table table = assertInstanceOf(Table.class, section.getObjectList().get(1));
        assertNull(table.getSorttable());
        Td cell = table.getTrList().get(0).getTdList().get(0);
        assertNull(cell.getTdValue());
        assertNull(cell.getBgColor());
        assertNull(cell.getFontColor());
        assertNull(cell.getFontAttribute());
        assertNull(cell.getTitle());
        assertNull(cell.getHref());
        assertNull(cell.getAlign());
        assertNull(cell.getWidth());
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
    void headerDoesNotEnableSorting() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - type: table
                      header: true
                      rows:
                        - - value: Title
                """);
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(0));
        assertTrue(table.isHeader());
        assertFalse(table.isSortable());
    }

    @Test
    void accordionOpenIsRead() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - type: accordion
                      open: yes
                    - type: accordion
                      open: true
                    - type: accordion
                      open: " TRUE "
                    - type: accordion
                    - type: accordion
                      open: no
                    - type: accordion
                      open: false
                """);

        List<Object> objects = section.getObjectList();
        assertEquals(6, objects.size());
        assertTrue(assertInstanceOf(Accordion.class, objects.get(0)).isOpen());
        assertTrue(assertInstanceOf(Accordion.class, objects.get(1)).isOpen());
        assertTrue(assertInstanceOf(Accordion.class, objects.get(2)).isOpen());
        assertFalse(assertInstanceOf(Accordion.class, objects.get(3)).isOpen());
        assertFalse(assertInstanceOf(Accordion.class, objects.get(4)).isOpen());
        assertFalse(assertInstanceOf(Accordion.class, objects.get(5)).isOpen());
    }

    @Test
    void numbersAndBooleansBecomeTheirSourceText() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - { type: field, name: 412, value: 1.50, text: false }
                    - type: table
                      sorttable: true
                      rows:
                        - - { value: -1e3, width: 200 }
                          - { value: 1_000, title: 0x1F, href: 012, align: +5, width: .inf }
                          - { value: True, title: FALSE }
                """);

        Field field = field(section.getObjectList().get(0));
        assertEquals("412", field.getFieldName());
        assertEquals("1.50", field.getFieldValue());
        assertEquals("false", field.getCdata());
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(1));
        assertEquals("true", table.getSorttable());
        assertTrue(table.isSortable());
        List<Td> cells = table.getTrList().get(0).getTdList();
        assertEquals("-1e3", cells.get(0).getTdValue());
        assertEquals("200", cells.get(0).getWidth());
        // the forms that only YAML has are not converted either
        assertEquals("1_000", cells.get(1).getTdValue());
        assertEquals("0x1F", cells.get(1).getTitle());
        assertEquals("012", cells.get(1).getHref());
        assertEquals("+5", cells.get(1).getAlign());
        assertEquals(".inf", cells.get(1).getWidth());
        assertEquals("True", cells.get(2).getTdValue());
        assertEquals("FALSE", cells.get(2).getTitle());
    }

    @Test
    void yesNoOnOffStayAsWritten() throws Exception {
        Section section = parse("""
                section:
                  content:
                    - { type: field, name: yes, value: no, href: on, titlecolor: off, detailcolor: Yes, text: NO }
                    - { type: field, name: y, value: n }
                    - { type: table, sorttable: yes, rows: [] }
                """);

        Field words = field(section.getObjectList().get(0));
        assertEquals("yes", words.getFieldName());
        assertEquals("no", words.getFieldValue());
        assertEquals("on", words.getHref());
        assertEquals("off", words.getTitleColor());
        assertEquals("Yes", words.getDetailColor());
        assertEquals("NO", words.getCdata());
        Field letters = field(section.getObjectList().get(1));
        assertEquals("y", letters.getFieldName());
        assertEquals("n", letters.getFieldValue());
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(2));
        assertEquals("yes", table.getSorttable());
        assertTrue(table.isSortable());
    }

    @Test
    void stringsThatLookLikeOtherTypesStayStrings() throws Exception {
        Section section = parse("""
                section:
                  name: 2026-12-11
                  content:
                    - { type: field, name: "null", value: "~", href: 'true', titlecolor: "1.50", text: 1:30 }
                    - { type: field, name: "", value: '' }
                """);

        assertEquals("2026-12-11", section.getSectionName());
        Field field = field(section.getObjectList().get(0));
        assertEquals("null", field.getFieldName());
        assertEquals("~", field.getFieldValue());
        assertEquals("true", field.getHref());
        assertEquals("1.50", field.getTitleColor());
        assertEquals("1:30", field.getCdata());
        // a quoted empty string is a string, not null
        Field empty = field(section.getObjectList().get(1));
        assertEquals("", empty.getFieldName());
        assertEquals("", empty.getFieldValue());
    }

    @Test
    void schemaKeyIsAllowedAtTheRoot() throws Exception {
        Section section = parse("""
                $schema: https://example.org/schema.json
                section:
                  name: s
                """);
        assertEquals("s", section.getSectionName());

        assertError("$schema: expected a string, found a number", "{'$schema':1,'section':{}}");
        assertError(
                "section: unknown key '$schema'. Allowed keys: name, fontcolor, order, content",
                "{'section':{'$schema':'https://example.org/schema.json'}}");
    }

    @Test
    void commentsDirectivesAndDocumentMarkersAreRead() throws Exception {
        Section section = parse("""
                %YAML 1.2
                ---
                # a report
                section:
                  name: s # the name
                ...
                """);
        assertEquals("s", section.getSectionName());
    }

    @Test
    void jsonDocumentIsReadAsYaml() throws Exception {
        Section section = parse("{\"section\":{\"name\":\"s\",\"content\":[{\"type\":\"field\",\"value\":1.50}]}}");
        assertEquals("s", section.getSectionName());
        assertEquals("1.50", field(section.getObjectList().get(0)).getFieldValue());
    }

    @Test
    void utf8WithByteOrderMarkIsRead() throws Exception {
        Path file = write("\uFEFFsection:\n  name: \u00e9t\u00e9 \u2713\n");
        assertEquals("\u00e9t\u00e9 \u2713", parseFile(file).getSectionName());
    }

    @Test
    void utf16IsRefused() throws Exception {
        Path file = Files.createTempFile(tmp, "report", ".yaml");
        Files.writeString(file, "section:\n  name: s\n", StandardCharsets.UTF_16);
        errorOfFile(file);
    }

    // ---- the documents that are refused, as for JSON

    @Test
    void rootMustBeAMappingWithASection() throws Exception {
        String message = q("the report must be a YAML mapping with a 'section' key");
        assertEquals(message, errorOf(""));
        assertEquals(message, errorOf("  \n "));
        assertEquals(message, errorOf("# only a comment\n"));
        assertError(message, "[]");
        assertError(message, "- section\n");
        assertError(message, "section");
        assertError(message, "{}");
        assertError(message, "{'$schema':'s'}");
        assertError(message, "<section name='xml'/>");
        assertError("section: expected an object, found an array", "{'section':[]}");
        assertError("section: expected an object, found a string", "section: name\n");
        assertError("section: expected an object, found null", "{'section':null}");
        assertError("section: expected an object, found null", "section:\n");
    }

    @Test
    void unknownKeyIsAnErrorAtEveryLevel() throws Exception {
        assertError("unknown key 'sections'. Allowed keys: $schema, section", "{'section':{},'sections':{}}");
        assertError(
                "section: unknown key 'line'. Allowed keys: name, fontcolor, order, content",
                "{'section':{'line':'1'}}");
        assertError(
                "section.content[0]: unknown key 'colour'. "
                        + "Allowed keys: type, name, value, href, titlecolor, detailcolor, status, delta, "
                        + "higher-is-better, text",
                content("{'type':'field','colour':'red'}"));
        assertError(
                "section.content[1]: unknown key 'tr'. Allowed keys: type, sorttable, header, rows",
                content("{'type':'field'},{'type':'table','rows':[],'tr':[]}"));
        assertError(
                "section.content[0].rows[1][2]: unknown key 'colspan'. "
                        + "Allowed keys: value, bgcolor, fontcolor, fontattribute, title, href, align, width, status, text",
                content("{'type':'table','rows':[[],[{},{},{'colspan':2}]]}"));
        assertError(
                "section.content[0]: unknown key 'name'. Allowed keys: type, tabs",
                content("{'type':'tabs','tabs':[],'name':'x'}"));
        assertError(
                "section.content[0].tabs[1]: unknown key 'type'. Allowed keys: name, content",
                content("{'type':'tabs','tabs':[{},{'type':'tab'}]}"));
        assertError(
                "section.content[0]: unknown key 'rows'. Allowed keys: type, name, open, content",
                content("{'type':'accordion','rows':[]}"));
        assertError(
                "section.content[0].content[0]: unknown key 'rows'. "
                        + "Allowed keys: type, name, value, href, titlecolor, detailcolor, status, delta, "
                        + "higher-is-better, text",
                content("{'type':'accordion','content':[{'type':'field','rows':[]}]}"));
    }

    @Test
    void unknownKeyIsAnErrorInBlockStyle() throws Exception {
        assertError("section.content[1]: unknown key 'tr'. Allowed keys: type, sorttable, header, rows", """
                section:
                  content:
                    - type: field
                    - type: table
                      rows: []
                      tr: []
                """);
    }

    @Test
    void keysAreCaseSensitive() throws Exception {
        assertError("unknown key 'Section'. Allowed keys: $schema, section", "{'Section':{}}");
        assertError(
                "section.content[0].type: unknown type 'Field'. Expected one of: field, table, tabs, accordion, card",
                content("{'type':'Field'}"));
    }

    @Test
    void keysThatAreNotStringsAreUnknownKeys() throws Exception {
        assertError("unknown key '1'. Allowed keys: $schema, section", "1: a\n");
        assertError("unknown key 'true'. Allowed keys: $schema, section", "true: a\n");
        assertError("section: unknown key '~'. Allowed keys: name, fontcolor, order, content", "section:\n  ~: a\n");
    }

    @Test
    void keyMustBeAScalar() throws Exception {
        assertError("a key must be a plain value, not a list, a mapping or an alias", "? [a, b]\n: c\n");
        assertError("a key must be a plain value, not a list, a mapping or an alias", "? {a: b}\n: c\n");
    }

    @Test
    void wrongTypeIsAnError() throws Exception {
        assertError("section.content: expected an array, found an object", "{'section':{'content':{}}}");
        assertError("section.content[1]: expected an object, found a string", content("{'type':'field'},'field'"));
        assertError(
                "section.content[0].rows: expected an array, found a string", content("{'type':'table','rows':'x'}"));
        assertError(
                "section.content[0].rows[0]: expected an array, found an object",
                content("{'type':'table','rows':[{'value':'x'}]}"));
        assertError(
                "section.content[0].rows[0][1]: expected an object, found a number",
                content("{'type':'table','rows':[[{},5]]}"));
        assertError(
                "section.content[0].tabs: expected an array, found a boolean", content("{'type':'tabs','tabs':true}"));
        assertError(
                "section.content[0].tabs: expected an array, found a boolean", content("{'type':'tabs','tabs':yes}"));
        assertError(
                "section.content[0].tabs[0]: expected an object, found an array",
                content("{'type':'tabs','tabs':[[]]}"));
        assertError(
                "section.content[0].tabs[0].content: expected an array, found a string",
                content("{'type':'tabs','tabs':[{'content':'x'}]}"));
        assertError(
                "section.content[0].content: expected an array, found a number",
                content("{'type':'accordion','content':1}"));
        assertError(
                "section.content[0].value: expected a string, number or boolean, found an array",
                content("{'type':'field','value':['v']}"));
        assertError("section.name: expected a string, number or boolean, found an object", "{'section':{'name':{}}}");
    }

    @Test
    void nullIsAnError() throws Exception {
        assertError(
                "section.fontcolor: expected a string, number or boolean, found null",
                "{'section':{'fontcolor':null}}");
        assertError(
                "section.content[0].value: expected a string, number or boolean, found null",
                content("{'type':'field','value':null}"));
        assertError(
                "section.content[0].text: expected a string, number or boolean, found null",
                content("{'type':'field','text':null}"));
        assertError(
                "section.content[0].rows[0][0].width: expected a string, number or boolean, found null",
                content("{'type':'table','rows':[[{'width':null}]]}"));
        assertError("section.content: expected an array, found null", "{'section':{'content':null}}");
        assertError("section.content[0]: expected an object, found null", content("null"));
        assertError("section.content[0].type: expected a string, found null", content("{'type':null}"));
        assertError("$schema: expected a string, found null", "{'$schema':null,'section':{}}");
    }

    @Test
    void everyWayToWriteNullIsAnError() throws Exception {
        String expected = "section.name: expected a string, number or boolean, found null";
        assertError(expected, "section:\n  name: null\n");
        assertError(expected, "section:\n  name: Null\n");
        assertError(expected, "section:\n  name: NULL\n");
        assertError(expected, "section:\n  name: ~\n");
    }

    @Test
    void emptyValueIsNull() throws Exception {
        assertError(
                "section.name: expected a string, number or boolean, found null",
                "section:\n  name:\n  fontcolor: red\n");
        assertError("section.name: expected a string, number or boolean, found null", "section: { name: }\n");
        assertError("section.content: expected an array, found null", "section:\n  content:\n");
        assertError("section.content[0]: expected an object, found null", "section:\n  content:\n    -\n");
        assertError(
                "section.content[0].text: expected a string, number or boolean, found null",
                "section:\n  content:\n    - type: field\n      text:\n");
        // a comment is not a value: the colour is missing here
        assertError(
                "section.fontcolor: expected a string, number or boolean, found null",
                "section:\n  fontcolor: #1d4ed8\n");
    }

    @Test
    void missingOrUnknownTypeIsAnError() throws Exception {
        assertError(
                "section.content[0]: missing 'type'. Expected one of: field, table, tabs, accordion, card",
                content("{'name':'n','value':'v'}"));
        assertError(
                "section.content[2].type: unknown type 'chart'. Expected one of: field, table, tabs, accordion, card",
                content("{'type':'field'},{'type':'field'},{'type':'chart'}"));
        assertError("section.content[0].type: expected a string, found a number", content("{'type':1}"));
        assertError(
                "section.content[0].tabs[0].content[0]: missing 'type'. Expected one of: field, table",
                content("{'type':'tabs','tabs':[{'content':[{}]}]}"));
        assertError(
                "section.content[0].content[0].type: unknown type 'tab'. Expected one of: field, table",
                content("{'type':'accordion','content':[{'type':'tab'}]}"));
    }

    @Test
    void missingRowsOrTabsIsAnError() throws Exception {
        assertError("section.content[0]: missing 'rows'", content("{'type':'table','sorttable':'yes'}"));
        assertError("section.content[0]: missing 'tabs'", content("{'type':'tabs'}"));
    }

    @Test
    void tabsAndAccordionCannotBeNested() throws Exception {
        assertError(
                "section.content[0].tabs[0].content[1].type: 'accordion' is not allowed inside a tab. "
                        + "Allowed: field, table",
                content("{'type':'tabs','tabs':[{'content':[{'type':'field'},{'type':'accordion'}]}]}"));
        assertError(
                "section.content[0].tabs[0].content[0].type: 'tabs' is not allowed inside a tab. "
                        + "Allowed: field, table",
                content("{'type':'tabs','tabs':[{'content':[{'type':'tabs','tabs':[]}]}]}"));
        assertError(
                "section.content[0].content[0].type: 'tabs' is not allowed inside an accordion. "
                        + "Allowed: field, table",
                content("{'type':'accordion','content':[{'type':'tabs','tabs':[]}]}"));
        assertError(
                "section.content[0].content[0].type: 'accordion' is not allowed inside an accordion. "
                        + "Allowed: field, table",
                content("{'type':'accordion','content':[{'type':'accordion'}]}"));
    }

    @Test
    void onlyTheFirstErrorIsReported() throws Exception {
        String error = errorOf(content("{'type':'field','colour':'red'},{'type':'chart'},{'type':'field','x':1}"));
        assertTrue(error.startsWith("section.content[0]: unknown key"), error);
        assertFalse(error.contains("content[1]"), error);
        assertFalse(error.contains("content[2]"), error);
    }

    @Test
    void errorCarriesThePositionInTheFile() throws Exception {
        assertEquals(
                q("section.content[0]: unknown key 'colour'. "
                        + "Allowed keys: type, name, value, href, titlecolor, detailcolor, status, delta, "
                        + "higher-is-better, text (line 3, column 22)"),
                errorOf("section:\n  content:\n    - { type: field, colour: red }\n"));
        assertEquals(
                q("section.content[0]: unknown key 'colour'. "
                        + "Allowed keys: type, name, value, href, titlecolor, detailcolor, status, delta, "
                        + "higher-is-better, text (line 4, column 7)"),
                errorOf("section:\n  content:\n    - type: field\n      colour: red\n"));
    }

    @Test
    void duplicateKeyIsAnError() throws Exception {
        String block = errorOf("section:\n  name: a\n  name: b\n");
        assertTrue(block.contains("Duplicate field 'name'"), block);
        assertTrue(block.matches(".*" + POSITION), block);

        String flow = errorOf("{'section':{'name':'a',\n'name':'b'}}");
        assertTrue(flow.contains("Duplicate field 'name'"), flow);
        assertTrue(flow.matches(".*" + POSITION), flow);

        // the same key, whatever its quotes
        String quoted = errorOf("section:\n  name: a\n  \"name\": b\n");
        assertTrue(quoted.contains("Duplicate field 'name'"), quoted);

        String entry = errorOf("section:\n  content:\n    - type: field\n      value: a\n      value: b\n");
        assertTrue(entry.contains("Duplicate field 'value'"), entry);
    }

    // ---- what YAML has and a report must not use

    @Test
    void severalDocumentsAreRefused() throws Exception {
        assertError("unexpected content after the report", "section: {}\n---\nsection: {}\n");
        assertError("unexpected content after the report", "---\nsection: {}\n---\n- a\n");
        assertError("unexpected content after the report", "section: {}\n--- text\n");
        // an empty second document is a second document
        assertError("unexpected content after the report", "section: {}\n---\n");
        assertTrue(errorOf("section: {}\n...\nsection: {}\n").matches("(?s).+" + POSITION));
    }

    @Test
    void aliasIsRefused() throws Exception {
        assertError("section.fontcolor: aliases (*name) are not allowed", """
                section:
                  name: &n Build
                  fontcolor: *n
                """);
        assertError("section.content[1].value: aliases (*name) are not allowed", """
                section:
                  content:
                    - { type: field, value: &v text }
                    - { type: field, value: *v }
                """);
        // an alias is refused even if nothing has its name
        assertError("section.name: aliases (*name) are not allowed", "section:\n  name: *nothing\n");
        assertError("aliases (*name) are not allowed", "*root\n");
    }

    @Test
    void anchorIsRefused() throws Exception {
        assertError("section: anchors (&name) are not allowed", "section: &s\n  name: a\n");
        assertError("section.content: anchors (&name) are not allowed", "section:\n  content: &c []\n");
        assertError(
                "section.content[0]: anchors (&name) are not allowed",
                "section:\n  content:\n    - &f { type: field }\n    - *f\n");
        assertError("section.name: anchors (&name) are not allowed", "section:\n  &k name: a\n");
        assertError("anchors (&name) are not allowed", "&root\nsection: {}\n");
    }

    @Test
    void mergeKeyIsRefused() throws Exception {
        assertError("section.content[0].<<: aliases (*name) are not allowed", """
                section:
                  content:
                    - { <<: *base, type: field }
                """);
        assertError("base: anchors (&name) are not allowed", """
                base: &base { type: field, name: a }
                section:
                  content:
                    - { <<: *base, value: v }
                """);
    }

    @Test
    void aliasAsKeyIsRefused() throws Exception {
        assertError(
                "a key must be a plain value, not a list, a mapping or an alias", "section:\n  name: &n a\n  *n : b\n");
    }

    @Test
    void billionLaughsIsRefusedAtTheFirstAnchor() throws Exception {
        StringBuilder yaml = new StringBuilder("a: &a [lol, lol, lol, lol, lol, lol, lol, lol, lol]\n");
        for (char name = 'b'; name <= 'j'; name++) {
            char previous = (char) (name - 1);
            yaml.append(name).append(": &").append(name).append(" [");
            yaml.append(("*" + previous + ", ").repeat(8))
                    .append('*')
                    .append(previous)
                    .append("]\n");
        }
        yaml.append("section:\n  name: *j\n");

        assertError("a: anchors (&name) are not allowed", yaml.toString());
    }

    @Test
    void tagIsRefused() throws Exception {
        assertError("section.name: tags (!name) are not allowed", "section:\n  name: !!str 1\n");
        assertError("section.name: tags (!name) are not allowed", "section:\n  name: !custom x\n");
        assertError("section.name: tags (!name) are not allowed", "section:\n  name: ! x\n");
        assertError("section.name: tags (!name) are not allowed", "section:\n  name: !!binary aGk=\n");
        assertError("section.name: tags (!name) are not allowed", "section:\n  name: !!java.util.Date 1\n");
        assertError("section.name: tags (!name) are not allowed", "section:\n  name: !!null\n");
        assertError("section: tags (!name) are not allowed", "section: !!map\n  name: a\n");
        assertError("section.content: tags (!name) are not allowed", "section:\n  content: !!seq []\n");
        assertError("section.content[0]: tags (!name) are not allowed", "section:\n  content:\n    - !!map {}\n");
        assertError("tags (!name) are not allowed", "!!map\nsection: {}\n");
        assertError("tags (!name) are not allowed", "--- !report\nsection: {}\n");
    }

    @Test
    void malformedYamlIsAnErrorWithoutTheContentOfTheFile() throws Exception {
        String unterminated = errorOf("section:\n  name: \"secret-value\n  other: x\n");
        assertTrue(unterminated.matches("(?s).+" + POSITION), unterminated);
        assertFalse(unterminated.contains("secret"), unterminated);
        assertFalse(unterminated.contains("\n"), unterminated);

        String indent = errorOf("section:\n  name: secret-value\n bad: secret-two\n");
        assertTrue(indent.matches("(?s).+" + POSITION), indent);
        assertFalse(indent.contains("secret"), indent);
        assertFalse(indent.contains("\n"), indent);
        assertTrue(indent.endsWith(" (line 3, column 2)"), indent);

        String tab = errorOf("section:\n\tname: secret-value\n");
        assertTrue(tab.matches("(?s).+" + POSITION), tab);
        assertFalse(tab.contains("secret"), tab);
        assertTrue(tab.endsWith(" (line 2, column 1)"), tab);

        String flow = errorOf("section: {name: secret-value\n");
        assertTrue(flow.matches("(?s).+" + POSITION), flow);
        assertFalse(flow.contains("secret"), flow);

        String list = errorOf("section:\n  name: a\n  - secret-item\n");
        assertTrue(list.matches("(?s).+" + POSITION), list);
        assertFalse(list.contains("secret"), list);
    }

    @Test
    void controlCharacterIsAnError() throws Exception {
        errorOf("section:\n  name: a\u0007b\n");
    }

    // ---- the limits

    @Test
    void fileAtTheSizeLimitIsRead() throws Exception {
        String yaml = "section:\n  name: big\n#";
        Path file = write(yaml + " ".repeat((int) ParserYaml.MAX_BYTES - yaml.length()));
        assertEquals(ParserYaml.MAX_BYTES, Files.size(file));

        assertEquals("big", parseFile(file).getSectionName());
    }

    @Test
    void fileOverTheSizeLimitIsRefused() throws Exception {
        String yaml = "section:\n  name: big\n#";
        Path file = write(yaml + " ".repeat((int) ParserYaml.MAX_BYTES - yaml.length() + 1));

        assertEquals(
                "the file is 1048577 bytes, the limit for a YAML report is 1048576 bytes (1 MiB)", errorOfFile(file));
    }

    @Test
    void theLimitsAreTheOnesOfJson() {
        assertEquals(ParserJson.MAX_BYTES, ParserYaml.MAX_BYTES);
        assertEquals(ParserJson.MAX_DEPTH, ParserYaml.MAX_DEPTH);
        assertEquals(1024L * 1024L, ParserYaml.MAX_BYTES);
        assertEquals(16, ParserYaml.MAX_DEPTH);
    }

    @Test
    void nestingUpToTheDepthLimitIsRead() throws Exception {
        // the root mapping and the lists are 16 levels, so the reader sees the document and reports its shape
        int lists = ParserYaml.MAX_DEPTH - 1;
        assertError(
                "section: expected an object, found an array",
                "{'section':" + "[".repeat(lists) + "]".repeat(lists) + "}");
    }

    @Test
    void nestingOverTheDepthLimitIsRefused() throws Exception {
        int lists = ParserYaml.MAX_DEPTH;
        String error = errorOf("{'section':" + "[".repeat(lists) + "]".repeat(lists) + "}");
        assertTrue(error.contains("nesting depth (17) exceeds the maximum allowed (16"), error);

        String deep = errorOf("{'section':" + "[".repeat(5000) + "]".repeat(5000) + "}");
        assertTrue(deep.contains("nesting depth (17) exceeds the maximum allowed (16"), deep);

        StringBuilder block = new StringBuilder();
        for (int level = 0; level < 40; level++) {
            block.append(" ".repeat(level)).append("k:\n");
        }
        String mappings = errorOf(block.toString());
        assertTrue(mappings.contains("nesting depth (17) exceeds the maximum allowed (16"), mappings);
    }

    @Test
    void tooManyTokensAreRefused() throws Exception {
        String error = errorOf(content("1" + ",1".repeat(300_000)));
        assertTrue(error.contains("Token count"), error);
    }

    @Test
    void tooLongKeyIsRefusedWithoutTheKey() throws Exception {
        String error = errorOf("section:\n  " + "k".repeat(257) + ": v\n");
        assertTrue(error.startsWith("section: Name length (257) exceeds the maximum allowed (256)"), error);
        assertTrue(error.matches(".+" + POSITION), error);
        assertFalse(error.contains("kkkk"), error);

        // a key of the longest length is read, and refused for what it is
        String longest = errorOf("section:\n  " + "k".repeat(256) + ": v\n");
        assertTrue(longest.startsWith(q("section: unknown key 'kkkk")), longest);

        String duplicate = errorOf("section:\n  " + "k".repeat(5000) + ": v\n  " + "k".repeat(5000) + ": v\n");
        assertFalse(duplicate.contains("k".repeat(300)), duplicate);
    }

    @Test
    void tooLongNumberIsRefused() throws Exception {
        String error = errorOf("section:\n  name: " + "1".repeat(101) + "\n");
        assertTrue(
                error.startsWith("section.name: Number value length (101) exceeds the maximum allowed (100)"), error);
        assertTrue(error.matches(".+" + POSITION), error);

        assertEquals(
                "1".repeat(100),
                parse("section:\n  name: " + "1".repeat(100) + "\n").getSectionName());
        // quoted, it is a string
        assertEquals(
                "1".repeat(101),
                parse("section:\n  name: '" + "1".repeat(101) + "'\n").getSectionName());
    }

    // ---- files that cannot be read

    @Test
    void missingFileIsAnError() {
        String error = errorOfFile(tmp.resolve("missing.yaml"));
        assertEquals("the file could not be read", error);
        assertFalse(error.contains("missing.yaml"), error);
        assertFalse(error.contains(tmp.toString()), error);
    }

    @Test
    void directoryIsAnError() {
        errorOfFile(tmp);
    }

    @Test
    void invalidPathIsAnError() {
        // not a path at all: Path.of refuses it with an unchecked exception
        ParserYaml parser = new ParserYaml("\u0000");
        assertFalse(parser.parse().isEmpty());
        assertNull(parser.result());
    }
}

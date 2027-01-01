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
import hudson.plugins.summary_report.report.Tr;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for {@link ParserJson}: the model it builds, the documents it refuses and the limits it applies.
 *
 * <p>JSON is written with single quotes in these tests and converted by {@link #q(String)}.
 */
class ParserJsonTest {

    /** The documented examples, relative to the project directory (the working directory of the tests). */
    private static final Path JSON_EXAMPLE = Path.of("docs", "examples", "summary-report.json");

    private static final Path XML_EXAMPLE = Path.of("docs", "examples", "summary-report.xml");

    /** Where an error was found, as it ends a message. */
    private static final String POSITION = " \\(line \\d+, column \\d+\\)";

    @TempDir
    Path tmp;

    private static String q(String json) {
        return json.replace('\'', '"');
    }

    private Path write(String content) throws IOException {
        Path file = Files.createTempFile(tmp, "report", ".json");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private static Section parseFile(Path file) {
        ParserJson parser = new ParserJson(file.toString());
        String error = parser.parse();
        assertTrue(error.isEmpty(), error);
        assertNotNull(parser.result());
        return parser.result();
    }

    private Section parse(String json) throws IOException {
        return parseFile(write(q(json)));
    }

    @Test
    void cardWithFieldIsParsed() throws Exception {
        Section section = parse(content("{'type':'card','title':'Build Information','content':["
                + "{'type':'field','name':'Status','value':'Successful'}"
                + "]}"));

        Card card = assertInstanceOf(Card.class, section.getObjectList().get(0));
        assertEquals("Build Information", card.getTitle());
        assertEquals(1, card.getObjectList().size());

        Field field = assertInstanceOf(Field.class, card.getObjectList().get(0));
        assertEquals("Status", field.getFieldName());
        assertEquals("Successful", field.getFieldValue());
    }

    /** Parse a file that must be refused, and check the contract for errors. */
    private static String errorOfFile(Path file) {
        ParserJson parser = new ParserJson(file.toString());
        String error = parser.parse();
        assertNotNull(error);
        assertFalse(error.isEmpty(), "an error was expected");
        assertNull(parser.result(), "no result after an error");
        return error;
    }

    private String errorOf(String json) throws IOException {
        return errorOfFile(write(q(json)));
    }

    /** The document is refused with exactly this message, followed by the position of the error. */
    private void assertError(String expected, String json) throws IOException {
        String error = errorOf(json);
        assertTrue(error.startsWith(q(expected) + " (line "), error);
        assertTrue(error.substring(q(expected).length()).matches(POSITION), error);
    }

    private static String content(String entries) {
        return "{'section':{'content':[" + entries + "]}}";
    }

    private static void describe(StringBuilder out, String indent, List<Object> objects) {
        for (Object object : objects) {
            out.append(indent);
            if (object instanceof Field) {
                Field field = (Field) object;
                out.append(String.join(
                        "|",
                        "field",
                        field.getStatus(),
                        field.getFieldName(),
                        field.getFieldValue(),
                        field.getHref(),
                        field.getTitleColor(),
                        field.getDetailColor(),
                        field.getCdata(),
                        field.getBuildStatus()));
                out.append('\n');
            } else if (object instanceof Table) {
                Table table = (Table) object;
                out.append(String.join("|", "table", table.getStatus(), table.getSorttable()));
                out.append('\n');
                for (Tr row : table.getTrList()) {
                    out.append(indent).append("  row\n");
                    for (Td cell : row.getTdList()) {
                        out.append(indent).append("    ");
                        out.append(String.join(
                                "|",
                                "cell",
                                cell.getTdValue(),
                                cell.getBgColor(),
                                cell.getFontColor(),
                                cell.getFontAttribute(),
                                cell.getTitle(),
                                cell.getHref(),
                                cell.getAlign(),
                                cell.getWidth(),
                                cell.getCdata(),
                                cell.getBuildStatus()));
                        out.append('\n');
                    }
                }
            } else if (object instanceof Tabs) {
                Tabs tabs = (Tabs) object;
                out.append(String.join("|", "tabs", tabs.getStatus())).append('\n');
                for (Tab tab : tabs.getTabList()) {
                    out.append(indent).append("  ");
                    out.append(String.join("|", "tab", tab.getStatus(), tab.getTabName()));
                    out.append('\n');
                    describe(out, indent + "    ", tab.getObjectList());
                }
            } else if (object instanceof Accordion) {
                Accordion accordion = (Accordion) object;
                out.append(String.join("|", "accordion", accordion.getStatus(), accordion.getAccordionName()));
                out.append('\n');
                describe(out, indent + "  ", accordion.getObjectList());
            } else if (object instanceof Card) {
                Card card = (Card) object;
                out.append(String.join("|", "card", card.getStatus(), card.getTitle()));
                out.append('\n');
                describe(out, indent + "  ", card.getObjectList());
            } else {
                out.append("unexpected ").append(object).append('\n');
            }
        }
    }

    /** Every value of the model, one object per line, so that two models can be compared. */
    static String describe(Section section) {
        StringBuilder out = new StringBuilder();
        out.append(String.join(
                "|",
                "section",
                section.getSectionName(),
                section.getLine(),
                section.getColumn(),
                section.getfontColor(),
                section.getFileName()));
        out.append('\n');
        describe(out, "  ", section.getObjectList());
        return out.toString();
    }

    private static Field field(Object object) {
        return assertInstanceOf(Field.class, object);
    }

    @Test
    void exampleGivesTheSameModelAsTheXmlExample() {
        ParserXml xml = new ParserXml(XML_EXAMPLE.toString());
        assertEquals("", xml.parse());
        Section expected = xml.result();
        // the comparison would be worthless if the description left the content out
        assertEquals(8, expected.getObjectList().size());
        assertTrue(describe(expected).contains("cell|UNSTABLE|#fef9c3|#854d0e|bold|2 tests failed|null|center|null"));
        assertTrue(describe(expected).contains("field|field|SpotBugs|0 issues|null|null|green|null"));

        assertEquals(describe(expected), describe(parseFile(JSON_EXAMPLE)));
    }

    @Test
    void contentOrderIsKept() throws Exception {
        Section section = parse(content("{'type':'field','name':'a'},{'type':'accordion','name':'b'},"
                + "{'type':'table','rows':[]},{'type':'tabs','tabs':[]},{'type':'field','name':'c'}"));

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
        Section section = parse(content("{'name':'acc','content':[{'value':'v','type':'field'}],'type':'accordion'}"));

        Accordion accordion =
                assertInstanceOf(Accordion.class, section.getObjectList().get(0));
        assertEquals("acc", accordion.getAccordionName());
        assertEquals("v", field(accordion.getObjectList().get(0)).getFieldValue());
    }

    @Test
    void sectionAttributesAreRead() throws Exception {
        Section section = parse("{'section':{'name':'Summary','fontcolor':'#1d4ed8','order':-2}}");

        assertEquals("Summary", section.getSectionName());
        assertEquals("#1d4ed8", section.getfontColor());
        assertEquals(-2, section.getOrder());
        assertEquals(3, parse("{'section':{'order':'3'}}").getOrder());
        assertNull(section.getLine());
        assertNull(section.getColumn());
        // the file name is set by the build action, not by the parser
        assertNull(section.getFileName());
        assertTrue(section.getObjectList().isEmpty());
    }

    @Test
    void fieldAttributesAndTextAreRead() throws Exception {
        Section section = parse(content("{'type':'field','name':'n','value':'v','href':'h','titlecolor':'red',"
                + "'detailcolor':'blue','status':'success','delta':true,'higher-is-better':false,"
                + "'text':' two\\nlines '}"));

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
    void unknownStatusIsReadAndIgnoredWhenShown() throws Exception {
        Section section = parse(content("{'type':'field','status':'passed'},{'type':'table','rows':[[{'status':1}]]}"));

        Field field = field(section.getObjectList().get(0));
        assertEquals("passed", field.getBuildStatus());
        assertNull(field.getSafeBuildStatus());
        Td cell = assertInstanceOf(Table.class, section.getObjectList().get(1))
                .getTrList()
                .get(0)
                .getTdList()
                .get(0);
        assertEquals("1", cell.getBuildStatus());
        assertNull(cell.getSafeBuildStatus());

        assertError(
                "section.content[0].status: expected a string, number or boolean, found null",
                content("{'type':'field','status':null}"));
    }

    @Test
    void headerDoesNotEnableSorting() throws Exception {
        Section section = parse(content("{'type':'table','header':true,'rows':[[{'value':'Title'}]]}"));
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(0));
        assertTrue(table.isHeader());
        assertFalse(table.isSortable());
    }

    @Test
    void cellAttributesAndTextAreRead() throws Exception {
        Section section = parse(content("{'type':'table','sorttable':'yes','rows':[[{'value':'v','bgcolor':'b',"
                + "'fontcolor':'f','fontattribute':'bold','title':'t','href':'h','align':'right','width':'50',"
                + "'status':'failure','text':'cell text'},{'value':'second'}],[]]}"));

        Table table = assertInstanceOf(Table.class, section.getObjectList().get(0));
        assertEquals("yes", table.getSorttable());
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
        Section section = parse(content("{'type':'field','text':''},{'type':'table','rows':[[{'text':''}]]}"));

        assertNull(field(section.getObjectList().get(0)).getCdata());
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(1));
        assertNull(table.getTrList().get(0).getTdList().get(0).getCdata());
    }

    @Test
    void tabsAndAccordionTakeFieldsAndTables() throws Exception {
        Section section = parse(content("{'type':'tabs','tabs':[{'name':'one','content':[{'type':'field','name':'f'},"
                + "{'type':'table','rows':[[{'value':'c'}]]}]},{'name':'two'}]},"
                + "{'type':'accordion','name':'acc','content':[{'type':'table','rows':[]},"
                + "{'type':'field','name':'g'}]},{'type':'field','name':'after'}"));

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
    void accordionOpenIsRead() throws Exception {
        Section section = parse(content("{'type':'accordion','open':'yes'},{'type':'accordion','open':true},"
                + "{'type':'accordion','open':' TRUE '},{'type':'accordion'},{'type':'accordion','open':'no'},"
                + "{'type':'accordion','open':false}"));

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
        Section section = parse(content("{'type':'field','name':412,'value':1.50,'text':false},"
                + "{'type':'table','sorttable':true,'rows':[[{'value':-1e3,'width':200}]]}"));

        Field field = field(section.getObjectList().get(0));
        assertEquals("412", field.getFieldName());
        assertEquals("1.50", field.getFieldValue());
        assertEquals("false", field.getCdata());
        Table table = assertInstanceOf(Table.class, section.getObjectList().get(1));
        assertEquals("true", table.getSorttable());
        assertTrue(table.isSortable());
        Td cell = table.getTrList().get(0).getTdList().get(0);
        assertEquals("-1e3", cell.getTdValue());
        assertEquals("200", cell.getWidth());
    }

    @Test
    void schemaKeyIsAllowedAtTheRoot() throws Exception {
        Section section = parse("{'$schema':'https://example.org/schema.json','section':{'name':'s'}}");
        assertEquals("s", section.getSectionName());

        assertError("$schema: expected a string, found a number", "{'$schema':1,'section':{}}");
        assertError(
                "section: unknown key '$schema'. Allowed keys: name, fontcolor, order, content",
                "{'section':{'$schema':'https://example.org/schema.json'}}");
    }

    @Test
    void utf8WithByteOrderMarkIsRead() throws Exception {
        Path file = write("﻿" + q("{'section':{'name':'été ✓'}}"));
        assertEquals("été ✓", parseFile(file).getSectionName());
    }

    @Test
    void rootMustBeAnObjectWithASection() throws Exception {
        String message = q("the report must be a JSON object with a 'section' key");
        assertEquals(message, errorOf(""));
        assertEquals(message, errorOf("  \n "));
        assertError(message, "[]");
        assertError(message, "'section'");
        assertError(message, "{}");
        assertError(message, "{'$schema':'s'}");
        assertError("section: expected an object, found an array", "{'section':[]}");
        assertError("section: expected an object, found null", "{'section':null}");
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
                content("{'type':'tabs','tabs':[{}, {'type':'tab'}]}"));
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
    void keysAreCaseSensitive() throws Exception {
        assertError("unknown key 'Section'. Allowed keys: $schema, section", "{'Section':{}}");
        assertError(
                "section.content[0].type: unknown type 'Field'. Expected one of: field, table, tabs, accordion, card",
                content("{'type':'Field'}"));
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
        String json = "{\n  'section': {\n    'content': [\n      { 'type': 'field', 'colour': 'red' }\n    ]\n  }\n}";
        assertEquals(
                q("section.content[0]: unknown key 'colour'. "
                        + "Allowed keys: type, name, value, href, titlecolor, detailcolor, status, delta, "
                        + "higher-is-better, text (line 4, column 26)"),
                errorOf(json));
    }

    @Test
    void duplicateKeyIsAnError() throws Exception {
        String error = errorOf("{'section':{'name':'a',\n'name':'b'}}");
        assertTrue(error.contains("Duplicate field 'name'"), error);
        assertTrue(error.matches(".*" + POSITION), error);
    }

    @Test
    void trailingContentIsAnError() throws Exception {
        assertError("unexpected content after the report", "{'section':{}} {'section':{}}");
        assertError("unexpected content after the report", "{'section':{}}\n[]");
    }

    @Test
    void malformedJsonIsAnErrorWithoutTheContentOfTheFile() throws Exception {
        String error = errorOf("{'section':{'name':'secret-value',}}");
        assertTrue(error.matches("(?s).+" + POSITION), error);
        assertFalse(error.contains("secret-value"), error);

        assertTrue(errorOf("{'section':{'name':'unterminated").matches("(?s).+" + POSITION));
        assertTrue(errorOf("{'section':").matches("(?s).+" + POSITION));
        assertTrue(errorOf("<section name='xml'/>").matches("(?s).+" + POSITION));
    }

    @Test
    void lenientJsonIsNotAccepted() throws Exception {
        // comments, single quotes, unquoted names and trailing commas are not JSON
        assertFalse(errorOf("{'section':{} /* comment */}").isEmpty());
        assertFalse(errorOfFile(write("{'section':{}}")).isEmpty());
        assertFalse(errorOf("{section:{}}").isEmpty());
        assertFalse(errorOf(content("{'type':'field'},")).isEmpty());
        assertFalse(errorOf("{'section':{'name':NaN}}").isEmpty());
    }

    @Test
    void fileAtTheSizeLimitIsRead() throws Exception {
        String json = q("{'section':{'name':'big'}}");
        Path file = write(json + " ".repeat((int) ParserJson.MAX_BYTES - json.length()));
        assertEquals(ParserJson.MAX_BYTES, Files.size(file));

        assertEquals("big", parseFile(file).getSectionName());
    }

    @Test
    void fileOverTheSizeLimitIsRefused() throws Exception {
        String json = q("{'section':{'name':'big'}}");
        Path file = write(json + " ".repeat((int) ParserJson.MAX_BYTES - json.length() + 1));

        assertEquals(
                "the file is 1048577 bytes, the limit for a JSON report is 1048576 bytes (1 MiB)", errorOfFile(file));
    }

    @Test
    void nestingUpToTheDepthLimitIsRead() throws Exception {
        // the root object and the arrays are 16 levels, so the reader sees the document and reports its shape
        int arrays = ParserJson.MAX_DEPTH - 1;
        assertError(
                "section: expected an object, found an array",
                "{'section':" + "[".repeat(arrays) + "]".repeat(arrays) + "}");
    }

    @Test
    void nestingOverTheDepthLimitIsRefused() throws Exception {
        int arrays = ParserJson.MAX_DEPTH;
        String error = errorOf("{'section':" + "[".repeat(arrays) + "]".repeat(arrays) + "}");
        assertTrue(error.contains("nesting depth (17) exceeds the maximum allowed (16"), error);

        String deep = errorOf("{'section':" + "[".repeat(5000) + "]".repeat(5000) + "}");
        assertTrue(deep.contains("nesting depth (17) exceeds the maximum allowed (16"), deep);
    }

    @Test
    void tooManyTokensAreRefused() throws Exception {
        String error = errorOf(content("1" + ",1".repeat(300_000)));
        assertTrue(error.contains("Token count"), error);
    }

    @Test
    void numberUpToTheLengthLimitIsRead() throws Exception {
        String number = "1".repeat(100);
        Section section = parse(content("{'type':'field','value':" + number + "}"));

        assertEquals(number, field(section.getObjectList().get(0)).getFieldValue());
    }

    @Test
    void numberOverTheLengthLimitIsRefused() throws Exception {
        String error = errorOf(content("{'type':'field','value':" + "1".repeat(101) + "}"));
        assertTrue(error.contains("Number value length (101) exceeds the maximum allowed (100"), error);
    }

    @Test
    void missingFileIsAnError() {
        String error = errorOfFile(tmp.resolve("missing.json"));
        assertEquals("the file could not be read", error);
        assertFalse(error.contains("missing.json"), error);
        assertFalse(error.contains(tmp.toString()), error);
    }

    /** The parser's message for a file that is readable, but not in a valid encoding, without its path. */
    private void assertEncodingError(String expectedStart, byte[] content) throws IOException {
        Path file = tmp.resolve("encoding.json");
        Files.write(file, content);
        String error = errorOfFile(file);
        assertTrue(error.startsWith(expectedStart), error);
        assertFalse(error.contains("the file could not be read"), error);
        assertFalse(error.contains("encoding.json"), error);
        assertFalse(error.contains(tmp.toString()), error);
        assertFalse(error.contains(tmp.getFileName().toString()), error);
    }

    @Test
    void invalidUtf8KeepsTheMessageOfTheParser() throws Exception {
        byte[] start = "{\"section\":{\"name\":\"a".getBytes(StandardCharsets.UTF_8);
        byte[] content = new byte[start.length + 4];
        System.arraycopy(start, 0, content, 0, start.length);
        content[start.length] = (byte) 0xFF;
        content[start.length + 1] = '"';
        content[start.length + 2] = '}';
        content[start.length + 3] = '}';
        assertEncodingError("Invalid UTF-8 start byte 0xff", content);
    }

    @Test
    void invalidUtf32KeepsTheMessageOfTheParser() throws Exception {
        // read as UTF-32BE, with a character above 0x10FFFF: not a JsonProcessingException, but an IOException
        byte[] content = {0, 0, 0, '{', 0, 0, 0, '"', 0x7F, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0, 0, 0, '"'};
        assertEncodingError("Invalid UTF-32 character", content);
    }

    @Test
    void pathWithNulCharacterIsNotRepeatedInTheError() {
        // Path.of refuses it with an InvalidPathException, whose message repeats the whole path
        ParserJson parser = new ParserJson(tmp.resolve("report") + "\u0000.json");
        assertEquals("the file could not be read", parser.parse());
        assertNull(parser.result());
    }

    @Test
    void directoryIsAnError() {
        errorOfFile(tmp);
    }

    @Test
    void invalidPathIsAnError() {
        // not a path at all: Path.of refuses it with an unchecked exception
        ParserJson parser = new ParserJson("\u0000");
        assertFalse(parser.parse().isEmpty());
        assertNull(parser.result());
    }
}

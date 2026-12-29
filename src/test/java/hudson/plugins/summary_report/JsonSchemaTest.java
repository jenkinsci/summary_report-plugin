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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests that the published JSON Schema describes what {@link ParserJson} reads.
 *
 * <p>The schema and the parser are written by hand, so each document of {@link #documents()} is given to both:
 * they must both accept it or both refuse it. What a schema cannot say (malformed JSON, a repeated key, the size
 * of the file) is tested in {@link ParserJsonTest} only.
 *
 * <p>A YAML report has the same structure, so the two documented YAML examples are checked against the schema
 * too, as a plain YAML reader gives them. What only {@link ParserYaml} refuses is tested in
 * {@link ParserYamlTest}.
 *
 * <p>JSON is written with single quotes in these tests.
 */
class JsonSchemaTest {

    /** Relative to the project directory (the working directory of the tests). */
    private static final Path SCHEMA = Path.of("docs", "schema", "summary-report.schema.json");

    private static final Path EXAMPLE = Path.of("docs", "examples", "summary-report.json");

    private static final Path YAML_EXAMPLE = Path.of("docs", "examples", "summary-report.yaml");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Reads YAML into the tree that the schema is checked against. */
    private static final ObjectMapper YAML_MAPPER = new ObjectMapper(new YAMLFactory());

    private static JsonNode schemaNode;
    private static Schema schema;

    @TempDir
    Path tmp;

    @BeforeAll
    static void loadSchema() throws IOException {
        schemaNode = MAPPER.readTree(Files.readString(SCHEMA, StandardCharsets.UTF_8));
        schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_7).getSchema(schemaNode);
        // a "$ref" that cannot be resolved is reported here, not when a document is validated
        schema.initializeValidators();
    }

    @Test
    void schemaIsDraft07() {
        assertEquals(
                "http://json-schema.org/draft-07/schema#",
                schemaNode.path("$schema").asText());
    }

    @Test
    void everyObjectOfTheSchemaRefusesUnknownKeys() {
        // the root, section, field, table, cell, tabs, tab, accordion and card
        assertEquals(9, countClosedObjects("#", schemaNode));
    }

    /** Count the schemas of an object, and check that each one has {@code "additionalProperties": false}. */
    private static int countClosedObjects(String pointer, JsonNode node) {
        int count = 0;
        if (node.isObject() && "object".equals(node.path("type").asText(null))) {
            JsonNode additional = node.path("additionalProperties");
            assertTrue(additional.isBoolean() && !additional.asBoolean(), pointer + " accepts unknown keys");
            count++;
        }
        if (node.isObject()) {
            for (String name : (Iterable<String>) node::fieldNames) {
                count += countClosedObjects(pointer + "/" + name, node.get(name));
            }
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                count += countClosedObjects(pointer + "/" + i, node.get(i));
            }
        }
        return count;
    }

    @Test
    void exampleIsValid() throws IOException {
        List<?> errors = schema.validate(MAPPER.readTree(Files.readString(EXAMPLE, StandardCharsets.UTF_8)));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void yamlExampleIsValid() throws IOException {
        JsonNode example = YAML_MAPPER.readTree(Files.readString(YAML_EXAMPLE, StandardCharsets.UTF_8));
        // the check would be worthless if the example was not read
        assertEquals(8, example.path("section").path("content").size());

        List<?> errors = schema.validate(example);
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void readmeExampleIsValid() throws IOException {
        String example = readmeExample("json");

        List<?> errors = schema.validate(MAPPER.readTree(example));
        assertTrue(errors.isEmpty(), errors.toString());
        Path file = Files.writeString(tmp.resolve("readme.json"), example, StandardCharsets.UTF_8);
        assertEquals("", new ParserJson(file.toString()).parse());
    }

    @Test
    void readmeYamlExampleIsValid() throws IOException {
        String example = readmeExample("yaml");

        JsonNode tree = YAML_MAPPER.readTree(example);
        assertEquals(5, tree.path("section").path("content").size());
        List<?> errors = schema.validate(tree);
        assertTrue(errors.isEmpty(), errors.toString());
        Path file = Files.writeString(tmp.resolve("readme.yaml"), example, StandardCharsets.UTF_8);
        assertEquals("", new ParserYaml(file.toString()).parse());
    }

    /** The first example of README.md that is written in this language. */
    private static String readmeExample(String language) throws IOException {
        String readme = Files.readString(Path.of("README.md"), StandardCharsets.UTF_8);
        int start = readme.indexOf("```" + language);
        assertTrue(start >= 0, "README.md has no " + language + " example");
        start = readme.indexOf('\n', start) + 1;
        return readme.substring(start, readme.indexOf("```", start));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("documents")
    void schemaAndParserAgree(String description, boolean valid, String json) throws IOException {
        String document = json.replace('\'', '"');

        List<?> schemaErrors = schema.validate(MAPPER.readTree(document));
        Path file = Files.writeString(tmp.resolve("report.json"), document, StandardCharsets.UTF_8);
        ParserJson parser = new ParserJson(file.toString());
        String parserError = parser.parse();

        String outcome = "schema: " + schemaErrors + ", ParserJson: '" + parserError + "'";
        assertEquals(schemaErrors.isEmpty(), parserError.isEmpty(), "they disagree. " + outcome);
        assertEquals(valid, parserError.isEmpty(), outcome);
        assertEquals(valid, parser.result() != null, outcome);
    }

    private static Arguments valid(String description, String json) {
        return Arguments.of(description, true, json);
    }

    private static Arguments invalid(String description, String json) {
        return Arguments.of(description, false, json);
    }

    private static String content(String entries) {
        return "{'section':{'content':[" + entries + "]}}";
    }

    /** A document with these entries inside a tab. */
    private static String tab(String entries) {
        return content("{'type':'tabs','tabs':[{'content':[" + entries + "]}]}");
    }

    /** A document with these entries inside an accordion. */
    private static String accordion(String entries) {
        return content("{'type':'accordion','content':[" + entries + "]}");
    }

    /** A document with a table of one row, which has this cell. */
    private static String cell(String cell) {
        return content("{'type':'table','rows':[[" + cell + "]]}");
    }

    static Stream<Arguments> documents() {
        return Stream.of(
                // ---- the root
                valid("empty section", "{'section':{}}"),
                valid("$schema at the root", "{'$schema':'https://example.org/s.json','section':{}}"),
                valid("$schema after the section", "{'section':{},'$schema':''}"),
                invalid("root is an array", "[]"),
                invalid("root is a string", "'section'"),
                invalid("root is null", "null"),
                invalid("no section", "{}"),
                invalid("$schema without a section", "{'$schema':'s'}"),
                invalid("unknown key at the root", "{'section':{},'sections':{}}"),
                invalid("key in another case at the root", "{'Section':{}}"),
                invalid("$schema is a number", "{'$schema':1,'section':{}}"),
                invalid("$schema is a boolean", "{'$schema':true,'section':{}}"),
                invalid("$schema is null", "{'$schema':null,'section':{}}"),
                invalid("section is an array", "{'section':[]}"),
                invalid("section is a string", "{'section':'s'}"),
                invalid("section is null", "{'section':null}"),

                // ---- $schema is a key of the root only
                invalid("$schema in the section", "{'section':{'$schema':'s'}}"),
                invalid("$schema in a field", content("{'type':'field','$schema':'s'}")),
                invalid("$schema in a table", content("{'type':'table','rows':[],'$schema':'s'}")),
                invalid("$schema in a cell", cell("{'$schema':'s'}")),
                invalid("$schema in tabs", content("{'type':'tabs','tabs':[],'$schema':'s'}")),
                invalid("$schema in a tab", content("{'type':'tabs','tabs':[{'$schema':'s'}]}")),
                invalid("$schema in an accordion", content("{'type':'accordion','$schema':'s'}")),

                // ---- the section
                valid("section attributes", "{'section':{'name':'n','fontcolor':'#1d4ed8'}}"),
                valid("section attributes as number and boolean", "{'section':{'name':1.50,'fontcolor':false}}"),
                valid("section order", "{'section':{'order':-1}}"),
                valid("section order as a string", "{'section':{'order':'2'}}"),
                invalid("section order is null", "{'section':{'order':null}}"),
                invalid("section order is an array", "{'section':{'order':[1]}}"),
                valid("empty content", content("")),
                invalid("unknown key in the section", "{'section':{'line':'1'}}"),
                invalid("section name is an object", "{'section':{'name':{}}}"),
                invalid("section name is an array", "{'section':{'name':['n']}}"),
                invalid("section fontcolor is null", "{'section':{'fontcolor':null}}"),
                invalid("content is an object", "{'section':{'content':{}}}"),
                invalid("content is a string", "{'section':{'content':'x'}}"),
                invalid("content is null", "{'section':{'content':null}}"),

                // ---- the entries of a content list and their type
                invalid("entry is a string", content("'field'")),
                invalid("entry is an array", content("[]")),
                invalid("entry is null", content("null")),
                invalid("entry without a type", content("{}")),
                invalid("field keys without a type", content("{'name':'n','value':'v'}")),
                invalid("unknown type", content("{'type':'chart'}")),
                invalid("type in another case", content("{'type':'Field'}")),
                invalid("type of a tab is not a type of an entry", content("{'type':'tab'}")),
                invalid("type is a number", content("{'type':1}")),
                invalid("type is a boolean", content("{'type':true}")),
                invalid("type is null", content("{'type':null}")),
                invalid("type is an array", content("{'type':['field']}")),
                invalid("valid entry, then an invalid one", content("{'type':'field'},{'type':'chart'}")),

                // ---- field
                valid("field without attributes", content("{'type':'field'}")),
                valid(
                        "field with every key",
                        content("{'type':'field','name':'n','value':'v','href':'h','titlecolor':'red',"
                                + "'detailcolor':'blue','status':'success','delta':true,'higher-is-better':false,"
                                + "'text':'t'}")),
                valid("field with number and boolean", content("{'type':'field','name':412,'value':-1e3,'text':true}")),
                valid("field with an empty text", content("{'type':'field','text':''}")),
                // like a color, a status that is not known is ignored when the report is shown
                valid("field with an unknown status", content("{'type':'field','status':'passed'}")),
                valid("field with a status as a number", content("{'type':'field','status':1}")),
                invalid("field status is null", content("{'type':'field','status':null}")),
                invalid("field status is an array", content("{'type':'field','status':['success']}")),
                valid("type is the last key", content("{'name':'n','type':'field'}")),
                invalid("unknown key in a field", content("{'type':'field','colour':'red'}")),
                invalid("key of a table in a field", content("{'type':'field','rows':[]}")),
                invalid("key of a cell in a field", content("{'type':'field','bgcolor':'red'}")),
                invalid("field value is an array", content("{'type':'field','value':['v']}")),
                invalid("field value is an object", content("{'type':'field','value':{}}")),
                invalid("field value is null", content("{'type':'field','value':null}")),
                invalid("field text is null", content("{'type':'field','text':null}")),

                // ---- table
                valid("table without rows in the list", content("{'type':'table','rows':[]}")),
                valid("table with an empty row", content("{'type':'table','sorttable':'yes','rows':[[]]}")),
                valid("table with a header", content("{'type':'table','header':true,'rows':[[{'value':'Title'}]]}")),
                valid("table with sorttable as a boolean", content("{'type':'table','sorttable':true,'rows':[]}")),
                valid("rows before the type", content("{'rows':[[{'value':'v'}]],'type':'table'}")),
                invalid("table without rows", content("{'type':'table'}")),
                invalid("table with sorttable but without rows", content("{'type':'table','sorttable':'yes'}")),
                invalid("unknown key in a table", content("{'type':'table','rows':[],'tr':[]}")),
                invalid("key of a field in a table", content("{'type':'table','rows':[],'name':'n'}")),
                invalid("rows is a string", content("{'type':'table','rows':'x'}")),
                invalid("rows is an object", content("{'type':'table','rows':{}}")),
                invalid("rows is null", content("{'type':'table','rows':null}")),
                invalid("row is an object", content("{'type':'table','rows':[{'value':'x'}]}")),
                invalid("row is null", content("{'type':'table','rows':[null]}")),
                invalid("sorttable is null", content("{'type':'table','sorttable':null,'rows':[]}")),
                invalid("sorttable is an array", content("{'type':'table','sorttable':[],'rows':[]}")),

                // ---- cell
                valid("cell without attributes", cell("{}")),
                valid(
                        "cell with every key",
                        cell("{'value':'v','bgcolor':'b','fontcolor':'f','fontattribute':'bold','title':'t',"
                                + "'href':'h','align':'right','width':'50','status':'failure','text':'t'}")),
                valid("cell with number and boolean", cell("{'value':58,'width':200,'fontattribute':700,'text':true}")),
                valid("cell with an unknown status", cell("{'status':'FAILED'}")),
                invalid("cell status is null", cell("{'status':null}")),
                invalid("cell status is an object", cell("{'status':{}}")),
                invalid("status in a table", content("{'type':'table','rows':[],'status':'success'}")),
                invalid("unknown key in a cell", cell("{'colspan':2}")),
                invalid("type in a cell", cell("{'type':'cell'}")),
                invalid("key of a field in a cell", cell("{'name':'n'}")),
                invalid("cell is a number", cell("5")),
                invalid("cell is a string", cell("'v'")),
                invalid("cell is an array", cell("[]")),
                invalid("cell is null", cell("null")),
                invalid("cell width is null", cell("{'width':null}")),
                invalid("cell value is an object", cell("{'value':{}}")),
                invalid("invalid cell in the second row", content("{'type':'table','rows':[[],[{},{'x':1}]]}")),

                // ---- tabs and tab
                valid("tabs without a tab", content("{'type':'tabs','tabs':[]}")),
                valid("tab without keys", content("{'type':'tabs','tabs':[{}]}")),
                valid("tab with a name and no entries", content("{'type':'tabs','tabs':[{'name':1,'content':[]}]}")),
                valid("tab with field and table", tab("{'type':'field','name':'f'},{'type':'table','rows':[[{}]]}")),
                valid("two tabs", content("{'type':'tabs','tabs':[{'name':'one'},{'name':'two'}]}")),
                invalid("tabs without the list", content("{'type':'tabs'}")),
                invalid("unknown key in tabs", content("{'type':'tabs','tabs':[],'name':'x'}")),
                invalid("content in tabs", content("{'type':'tabs','tabs':[],'content':[]}")),
                invalid("tabs is a boolean", content("{'type':'tabs','tabs':true}")),
                invalid("tabs is an object", content("{'type':'tabs','tabs':{}}")),
                invalid("tabs is null", content("{'type':'tabs','tabs':null}")),
                invalid("tab is an array", content("{'type':'tabs','tabs':[[]]}")),
                invalid("tab is a string", content("{'type':'tabs','tabs':['one']}")),
                invalid("tab is null", content("{'type':'tabs','tabs':[null]}")),
                invalid("type in a tab", content("{'type':'tabs','tabs':[{}, {'type':'tab'}]}")),
                invalid("unknown key in a tab", content("{'type':'tabs','tabs':[{'title':'t'}]}")),
                invalid("tab name is null", content("{'type':'tabs','tabs':[{'name':null}]}")),
                invalid("tab name is an array", content("{'type':'tabs','tabs':[{'name':[]}]}")),
                invalid("tab content is a string", content("{'type':'tabs','tabs':[{'content':'x'}]}")),
                invalid("tab content is null", content("{'type':'tabs','tabs':[{'content':null}]}")),
                invalid("entry without a type in a tab", tab("{}")),
                invalid("unknown type in a tab", tab("{'type':'chart'}")),
                invalid("unknown key in a field of a tab", tab("{'type':'field','rows':[]}")),
                invalid("table without rows in a tab", tab("{'type':'table'}")),
                invalid("accordion inside a tab", tab("{'type':'field'},{'type':'accordion'}")),
                invalid("tabs inside a tab", tab("{'type':'tabs','tabs':[]}")),

                // ---- accordion
                valid("accordion without keys", content("{'type':'accordion'}")),
                valid("accordion with a name and no entries", content("{'type':'accordion','name':'a','content':[]}")),
                valid("accordion with a table and a field", accordion("{'type':'table','rows':[]},{'type':'field'}")),
                valid("accordion with the type last", content("{'content':[{'type':'field'}],'type':'accordion'}")),
                valid("accordion that starts open", content("{'type':'accordion','name':'a','open':'yes'}")),
                valid("accordion with open as a boolean", content("{'type':'accordion','open':true}")),
                invalid("unknown key in an accordion", content("{'type':'accordion','rows':[]}")),
                invalid("accordion open is null", content("{'type':'accordion','open':null}")),
                invalid("accordion open is an array", content("{'type':'accordion','open':[]}")),
                invalid("accordion name is null", content("{'type':'accordion','name':null}")),
                invalid("accordion name is an object", content("{'type':'accordion','name':{}}")),
                invalid("accordion content is a number", content("{'type':'accordion','content':1}")),
                invalid("accordion content is null", content("{'type':'accordion','content':null}")),
                invalid("entry without a type in an accordion", accordion("{'name':'n'}")),
                invalid("type of a tab in an accordion", accordion("{'type':'tab'}")),
                invalid("unknown key in a field of an accordion", accordion("{'type':'field','rows':[]}")),
                invalid("cell with an unknown key in an accordion", accordion("{'type':'table','rows':[[{'x':1}]]}")),
                invalid("tabs inside an accordion", accordion("{'type':'tabs','tabs':[]}")),
                invalid("accordion inside an accordion", accordion("{'type':'accordion'}")),

                // ---- every kind together
                valid(
                        "every kind of entry",
                        content("{'type':'field','name':'a'},{'type':'accordion','name':'b'},"
                                + "{'type':'table','rows':[]},{'type':'tabs','tabs':[]},{'type':'field','name':'c'}")));
    }
}

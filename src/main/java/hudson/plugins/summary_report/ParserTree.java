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

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import hudson.plugins.summary_report.report.Section;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Reader of a report that is a tree of objects, arrays and scalars: the base of {@link ParserJson} and of
 * {@link ParserYaml}, which only differ in the Jackson factory that reads the file.
 *
 * <p>A report is an object with a {@code section}, which has the attributes of the XML {@code section}
 * element and an ordered {@code content} list. Each entry of the list has a {@code type} ({@code field},
 * {@code table}, {@code tabs}, {@code accordion} or {@code card}) and the attributes of the XML element of that name; the
 * text of a field or of a table cell is given as {@code text}. The same {@link SectionBuilder} calls are made
 * as for an XML report, so all formats give the same model.
 *
 * <p>Unlike {@link ParserXml}, this reader is strict: an unknown key, a value of the wrong type, a
 * {@code null} or a duplicate key is an error, and only the first error is reported. Report files come from
 * builds and are untrusted, so the size of the file and the nesting depth are limited.
 */
abstract class ParserTree {

    private static final Logger LOGGER = Logger.getLogger(ParserTree.class.getName());

    /** Largest report that is read, in bytes (1 MiB). */
    static final long MAX_BYTES = 1024L * 1024L;

    /** Deepest nesting of objects and arrays that is read. A valid report needs 11 levels. */
    static final int MAX_DEPTH = 16;

    /** Longest key that is read. */
    static final int MAX_NAME_LENGTH = 256;

    /** Longest number that is read. A longer value can be given as a string. */
    static final int MAX_NUMBER_LENGTH = 100;

    private static final long MAX_TOKENS = 250_000L;

    private static final List<String> ROOT_KEYS = List.of("$schema", "section");
    private static final List<String> SECTION_KEYS = List.of("name", "fontcolor", "order", "content");
    private static final List<String> FIELD_KEYS = List.of(
            "type",
            "name",
            "value",
            "href",
            "titlecolor",
            "detailcolor",
            "status",
            "delta",
            "higher-is-better",
            "text");
    private static final List<String> TABLE_KEYS = List.of("type", "sorttable", "header", "rows");
    private static final List<String> CELL_KEYS = List.of(
            "value", "bgcolor", "fontcolor", "fontattribute", "title", "href", "align", "width", "status", "text");
    private static final List<String> TABS_KEYS = List.of("type", "tabs");
    private static final List<String> TAB_KEYS = List.of("name", "content");
    private static final List<String> ACCORDION_KEYS = List.of("type", "name", "open", "content");
    private static final List<String> CARD_KEYS = List.of("type", "title", "content");

    /** The types of the entries of the section content. */
    private static final List<String> TYPES = List.of("field", "table", "tabs", "accordion", "card");
    /** The types of the entries of the content of a tab or of an accordion. */
    private static final List<String> NESTED_TYPES = List.of("field", "table");

    /** The types of the entries of the content of a card. */
    private static final List<String> CARD_NESTED_TYPES = List.of("field", "table", "tabs");

    private final String path;
    private final JsonFactory factory;
    private final String format;
    private final String rootMessage;
    private Section resultat;

    /**
     * Reader of one report file.
     *
     * @param file access path to the report file
     * @param factory the Jackson factory that reads the file, set up with {@link #constraints()}
     * @param format the name of the format, as it is written in a message: {@code JSON} or {@code YAML}
     * @param rootKind what the format calls an object: {@code object} or {@code mapping}
     */
    ParserTree(final String file, final JsonFactory factory, final String format, final String rootKind) {
        this.path = file;
        this.factory = factory;
        this.format = format;
        this.rootMessage = "the report must be a " + format + " " + rootKind + " with a \"section\" key";
    }

    /** The limits of a report, for the factory of a format. */
    static StreamReadConstraints constraints() {
        return StreamReadConstraints.builder()
                .maxNestingDepth(MAX_DEPTH)
                .maxDocumentLength(MAX_BYTES)
                .maxTokenCount(MAX_TOKENS)
                .maxNameLength(MAX_NAME_LENGTH)
                .maxNumberLength(MAX_NUMBER_LENGTH)
                .build();
    }

    /**
     * Parsing entry point. This method never throws.
     *
     * @return an empty string on success, otherwise the error message
     */
    public String parse() {
        resultat = null;
        try {
            final Path file = Path.of(path);
            final long size = Files.size(file);
            if (size > MAX_BYTES) {
                return "the file is " + size + " bytes, the limit for a " + format + " report is " + MAX_BYTES
                        + " bytes (1 MiB)";
            }
            final Node root = read(file);
            final SectionBuilder builder = new SectionBuilder();
            walkRoot(root, builder);
            resultat = builder.build();
        } catch (ReportFormatException rfe) {
            return rfe.getMessage();
        } catch (JsonProcessingException jpe) {
            return describe(jpe);
        } catch (IOException ioe) {
            // the message of the exception has the absolute path of the file
            LOGGER.log(Level.FINE, ioe, () -> "Cannot read the report " + path);
            return ParserXml.unreadable(ioe);
        } catch (InvalidPathException ipe) {
            // the message of the exception repeats the path it was given
            LOGGER.log(Level.FINE, ipe, () -> "Cannot read the report " + path);
            return ParserXml.UNREADABLE;
        } catch (RuntimeException re) {
            // parse() must not throw, whatever the file contains
            return re.toString();
        }
        return "";
    }

    /**
     * Return result of the section.
     *
     * @return the section, or {@code null} if {@link #parse()} was not called or returned an error
     */
    public Section result() {
        return resultat;
    }

    static String position(final JsonLocation location) {
        if (location == null) {
            return "";
        }
        return " (line " + location.getLineNr() + ", column " + location.getColumnNr() + ")";
    }

    // ---- what a format may do differently

    /**
     * The message for a file that the Jackson parser refused. The content of the file must not be copied
     * into it.
     */
    String describe(final JsonProcessingException jpe) {
        return jpe.getOriginalMessage() + position(jpe.getLocation());
    }

    /**
     * Called for each key of an object, before its value is read, to refuse what the format allows and a
     * report must not use.
     *
     * @param parser the parser, at the key
     * @param objectPath the path of the object that has the key
     * @param keyPath the path of the value of the key
     */
    void checkKey(final JsonParser parser, final String objectPath, final String keyPath)
            throws IOException, ReportFormatException {
        // nothing to refuse, unless the format says so
    }

    /**
     * Called for each value, before it is read, to refuse what the format allows and a report must not use.
     *
     * @param parser the parser, at the first token of the value
     * @param token that token
     * @param valuePath the path of the value
     */
    void checkValue(final JsonParser parser, final JsonToken token, final String valuePath)
            throws IOException, ReportFormatException {
        // nothing to refuse, unless the format says so
    }

    // ---- reading the file into a tree; "type" may come after "content", so the tree is needed

    private enum Kind {
        OBJECT("an object"),
        ARRAY("an array"),
        STRING("a string"),
        NUMBER("a number"),
        BOOLEAN("a boolean"),
        NULL("null");

        private final String label;

        Kind(final String label) {
            this.label = label;
        }
    }

    /** A value with its position. A scalar keeps the text it was written with, an object where its keys are. */
    private static final class Node {
        private final Kind kind;
        private final JsonLocation location;
        private final String text;
        private final Map<String, Node> members;
        private final Map<String, JsonLocation> keyLocations;
        private final List<Node> items;

        Node(final Kind kind, final JsonLocation location, final String text) {
            this.kind = kind;
            this.location = location;
            this.text = text;
            this.members = kind == Kind.OBJECT ? new LinkedHashMap<>() : null;
            this.keyLocations = kind == Kind.OBJECT ? new HashMap<>() : null;
            this.items = kind == Kind.ARRAY ? new ArrayList<>() : null;
        }
    }

    /** A report that is not what it must be: where, what and at which position of the file. */
    static final class ReportFormatException extends Exception {
        private static final long serialVersionUID = 1L;

        ReportFormatException(final String path, final String problem, final JsonLocation location) {
            super((path.isEmpty() ? "" : path + ": ") + problem + position(location));
        }
    }

    private Node read(final Path file) throws IOException, ReportFormatException {
        try (InputStream in = Files.newInputStream(file);
                JsonParser parser = factory.createParser(in)) {
            final JsonToken first = parser.nextToken();
            if (first == null) {
                throw new ReportFormatException("", rootMessage, null);
            }
            final Node root = readValue(parser, first, "");
            if (parser.nextToken() != null) {
                throw new ReportFormatException(
                        "", "unexpected content after the report", parser.currentTokenLocation());
            }
            return root;
        }
    }

    /**
     * Read the value that starts at the current token. The recursion is bounded by {@link #MAX_DEPTH}.
     *
     * @param valuePath the path of the value, as it is written in a message; empty for the root
     */
    private Node readValue(final JsonParser parser, final JsonToken token, final String valuePath)
            throws IOException, ReportFormatException {
        final JsonLocation location = parser.currentTokenLocation();
        checkValue(parser, token, valuePath);
        switch (token) {
            case START_OBJECT:
                final Node object = new Node(Kind.OBJECT, location, null);
                while (parser.nextToken() == JsonToken.FIELD_NAME) {
                    final String name = parser.currentName();
                    final String keyPath = valuePath.isEmpty() ? name : valuePath + "." + name;
                    checkKey(parser, valuePath, keyPath);
                    object.keyLocations.put(name, parser.currentTokenLocation());
                    object.members.put(name, readValue(parser, parser.nextToken(), keyPath));
                }
                return object;
            case START_ARRAY:
                final Node array = new Node(Kind.ARRAY, location, null);
                for (JsonToken next = parser.nextToken(); next != JsonToken.END_ARRAY; next = parser.nextToken()) {
                    array.items.add(readValue(parser, next, valuePath + "[" + array.items.size() + "]"));
                }
                return array;
            case VALUE_STRING:
                return new Node(Kind.STRING, location, parser.getText());
            case VALUE_NUMBER_INT:
            case VALUE_NUMBER_FLOAT:
                return new Node(Kind.NUMBER, location, parser.getText());
            case VALUE_TRUE:
            case VALUE_FALSE:
                return new Node(Kind.BOOLEAN, location, parser.getText());
            case VALUE_NULL:
                return new Node(Kind.NULL, location, null);
            default:
                // not reachable with a report file: the parser reports malformed input itself
                throw new IOException("unexpected " + format + " token " + token + position(location));
        }
    }

    // ---- checking the tree and building the section

    private void walkRoot(final Node root, final SectionBuilder builder) throws ReportFormatException {
        if (root.kind != Kind.OBJECT) {
            throw new ReportFormatException("", rootMessage, root.location);
        }
        checkKeys("", root, ROOT_KEYS);
        final Node schema = root.members.get("$schema");
        if (schema != null && schema.kind != Kind.STRING) {
            throw wrongType("$schema", "a string", schema);
        }
        final Node section = root.members.get("section");
        if (section == null) {
            throw new ReportFormatException("", rootMessage, root.location);
        }
        require("section", Kind.OBJECT, section);
        checkKeys("section", section, SECTION_KEYS);
        builder.startSection(
                attribute("section", section, "name"),
                null,
                null,
                attribute("section", section, "fontcolor"),
                attribute("section", section, "order"));
        walkContent("section.content", section.members.get("content"), null, builder);
        builder.endSection();
    }

    /**
     * Walk a {@code content} list.
     *
     * @param container {@code "a tab"} or {@code "an accordion"} for content that takes fields and tables,
     *     {@code "a card"} for content that takes fields, tables and tabs, or {@code null} for section content
     */
    private static void walkContent(
            final String path, final Node content, final String container, final SectionBuilder builder)
            throws ReportFormatException {
        if (content == null) {
            return;
        }
        require(path, Kind.ARRAY, content);
        for (int i = 0; i < content.items.size(); i++) {
            walkEntry(path + "[" + i + "]", content.items.get(i), container, builder);
        }
    }

    private static void walkEntry(
            final String path, final Node entry, final String container, final SectionBuilder builder)
            throws ReportFormatException {
        require(path, Kind.OBJECT, entry);

        final List<String> allowed;
        if (container == null) {
            allowed = TYPES;
        } else if ("a card".equals(container)) {
            allowed = CARD_NESTED_TYPES;
        } else {
            allowed = NESTED_TYPES;
        }

        final Node type = entry.members.get("type");
        if (type == null) {
            throw new ReportFormatException(
                    path, "missing \"type\". Expected one of: " + String.join(", ", allowed), entry.location);
        }

        final String typePath = path + ".type";
        if (type.kind != Kind.STRING) {
            throw wrongType(typePath, "a string", type);
        }

        if (!allowed.contains(type.text)) {
            if (TYPES.contains(type.text)) {
                throw new ReportFormatException(
                        typePath,
                        "\"" + type.text + "\" is not allowed inside " + container + ". Allowed: "
                                + String.join(", ", allowed),
                        type.location);
            }
            throw new ReportFormatException(
                    typePath,
                    "unknown type \"" + type.text + "\". Expected one of: " + String.join(", ", allowed),
                    type.location);
        }

        switch (type.text) {
            case "field":
                checkKeys(path, entry, FIELD_KEYS);
                builder.startField(
                        attribute(path, entry, "name"),
                        attribute(path, entry, "value"),
                        attribute(path, entry, "href"),
                        attribute(path, entry, "titlecolor"),
                        attribute(path, entry, "detailcolor"),
                        attribute(path, entry, "status"),
                        attribute(path, entry, "delta"),
                        attribute(path, entry, "higher-is-better"));
                builder.endField(text(path, entry));
                break;
            case "table":
                checkKeys(path, entry, TABLE_KEYS);
                walkTable(path, entry, builder);
                break;
            case "tabs":
                checkKeys(path, entry, TABS_KEYS);
                walkTabs(path, entry, builder);
                break;
            case "card":
                checkKeys(path, entry, CARD_KEYS);
                builder.startCard(attribute(path, entry, "title"));
                walkContent(path + ".content", entry.members.get("content"), "a card", builder);
                builder.endCard();
                break;
            default:
                checkKeys(path, entry, ACCORDION_KEYS);
                builder.startAccordion(attribute(path, entry, "name"), attribute(path, entry, "open"));
                walkContent(path + ".content", entry.members.get("content"), "an accordion", builder);
                builder.endAccordion();
                break;
        }
    }

    private static void walkTable(final String path, final Node table, final SectionBuilder builder)
            throws ReportFormatException {
        final Node rows = required(path, table, "rows");
        final String rowsPath = path + ".rows";
        require(rowsPath, Kind.ARRAY, rows);
        builder.startTable(attribute(path, table, "sorttable"), attribute(path, table, "header"));
        for (int r = 0; r < rows.items.size(); r++) {
            final Node row = rows.items.get(r);
            final String rowPath = rowsPath + "[" + r + "]";
            require(rowPath, Kind.ARRAY, row);
            builder.startRow();
            for (int c = 0; c < row.items.size(); c++) {
                final Node cell = row.items.get(c);
                final String cellPath = rowPath + "[" + c + "]";
                require(cellPath, Kind.OBJECT, cell);
                checkKeys(cellPath, cell, CELL_KEYS);
                builder.startCell(
                        attribute(cellPath, cell, "value"),
                        attribute(cellPath, cell, "bgcolor"),
                        attribute(cellPath, cell, "fontcolor"),
                        attribute(cellPath, cell, "fontattribute"),
                        attribute(cellPath, cell, "title"),
                        attribute(cellPath, cell, "href"),
                        attribute(cellPath, cell, "align"),
                        attribute(cellPath, cell, "width"),
                        attribute(cellPath, cell, "status"));
                builder.endCell(text(cellPath, cell));
            }
            builder.endRow();
        }
        builder.endTable();
    }

    private static void walkTabs(final String path, final Node entry, final SectionBuilder builder)
            throws ReportFormatException {
        final Node tabs = required(path, entry, "tabs");
        final String tabsPath = path + ".tabs";
        require(tabsPath, Kind.ARRAY, tabs);
        builder.startTabs();
        for (int i = 0; i < tabs.items.size(); i++) {
            final Node tab = tabs.items.get(i);
            final String tabPath = tabsPath + "[" + i + "]";
            require(tabPath, Kind.OBJECT, tab);
            checkKeys(tabPath, tab, TAB_KEYS);
            builder.startTab(attribute(tabPath, tab, "name"));
            walkContent(tabPath + ".content", tab.members.get("content"), "a tab", builder);
            builder.endTab();
        }
        builder.endTabs();
    }

    /** Refuse the first key of the object, in the order of the file, that is not allowed. */
    private static void checkKeys(final String path, final Node object, final List<String> allowed)
            throws ReportFormatException {
        for (Map.Entry<String, Node> member : object.members.entrySet()) {
            if (!allowed.contains(member.getKey())) {
                throw new ReportFormatException(
                        path,
                        "unknown key \"" + member.getKey() + "\". Allowed keys: " + String.join(", ", allowed),
                        object.keyLocations.get(member.getKey()));
            }
        }
    }

    private static void require(final String path, final Kind kind, final Node node) throws ReportFormatException {
        if (node.kind != kind) {
            throw wrongType(path, kind.label, node);
        }
    }

    private static Node required(final String path, final Node object, final String key) throws ReportFormatException {
        final Node value = object.members.get(key);
        if (value == null) {
            throw new ReportFormatException(path, "missing \"" + key + "\"", object.location);
        }
        return value;
    }

    private static ReportFormatException wrongType(final String path, final String expected, final Node found) {
        return new ReportFormatException(path, "expected " + expected + ", found " + found.kind.label, found.location);
    }

    /**
     * Read an optional attribute. A number or a boolean is taken as the text it was written with.
     *
     * @return the value, or {@code null} if the key is absent
     */
    private static String attribute(final String path, final Node object, final String key)
            throws ReportFormatException {
        final Node value = object.members.get(key);
        if (value == null) {
            return null;
        }
        if (value.kind != Kind.STRING && value.kind != Kind.NUMBER && value.kind != Kind.BOOLEAN) {
            throw wrongType(path + "." + key, "a string, number or boolean", value);
        }
        return value.text;
    }

    /** Read the optional {@code text}. As in XML, an empty text is no text. */
    private static String text(final String path, final Node object) throws ReportFormatException {
        final String text = attribute(path, object, "text");
        return text == null || text.isEmpty() ? null : text;
    }
}

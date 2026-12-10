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
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLParser;
import java.io.IOException;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;

/**
 * YAML Parser Class.
 *
 * <p>A YAML report is the report of {@link ParserJson} written in YAML: a mapping with a {@code section};
 * {@link ParserTree} describes it and reads it, with the same checks and the same limits as for JSON. A
 * number or a boolean is taken as the text it was written with, so {@code 1.50} stays {@code 1.50} and
 * {@code yes} stays {@code yes}. A value that is left empty is {@code null}, which is an error as in JSON;
 * an empty string is written {@code ""}.
 *
 * <p>The file holds one document. What YAML has and JSON has not is refused: an alias ({@code *name}), an
 * anchor ({@code &name}) on a mapping, a list or a key, a merge key ({@code <<}), which needs an alias, and
 * an explicit tag ({@code !name}) on a value. The parser does not show an anchor on a scalar value or a tag
 * on a key, so these two are not seen; neither has an effect, since nothing can refer to the anchor and a key
 * is always read as its text.
 */
public class ParserYaml extends ParserTree {

    /** Longest message that is taken from the YAML parser. */
    private static final int MAX_MESSAGE_LENGTH = 200;

    private static final String KEY_MESSAGE = "a key must be a plain value, not a list, a mapping or an alias";

    /**
     * The limits and the duplicate key check of JSON. Jackson reads the events of the YAML parser and never
     * replaces an alias by what it refers to, so a small file cannot grow in memory.
     */
    private static final JsonFactory FACTORY = YAMLFactory.builder()
            .streamReadConstraints(constraints())
            .loaderOptions(loaderOptions())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .disable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION)
            // not set by the builder, unlike by the constructor of the factory: an empty value is null
            .enable(YAMLParser.Feature.EMPTY_STRING_AS_NULL)
            .build();

    /**
     * YAML Parser.
     *
     * @param yamlFile
     * 		Access path to the YAML file
     */
    public ParserYaml(final String yamlFile) {
        super(yamlFile, FACTORY, "YAML", "mapping");
    }

    private static LoaderOptions loaderOptions() {
        final LoaderOptions options = new LoaderOptions();
        options.setCodePointLimit((int) MAX_BYTES);
        return options;
    }

    /**
     * {@inheritDoc}
     *
     * <p>A message of the YAML parser quotes the line of the file where it stopped. Only what it found and
     * where is kept.
     */
    @Override
    String describe(final JsonProcessingException jpe) {
        if (jpe.getCause() instanceof MarkedYAMLException marked) {
            final StringBuilder message = new StringBuilder();
            if (marked.getContext() != null) {
                message.append(marked.getContext());
            }
            if (marked.getProblem() != null) {
                message.append(message.length() == 0 ? "" : ": ").append(marked.getProblem());
            }
            if (message.length() == 0) {
                message.append("the file is not valid YAML");
            }
            final Mark mark = marked.getProblemMark();
            final String position = mark == null
                    ? position(jpe.getLocation())
                    : " (line " + (mark.getLine() + 1) + ", column " + (mark.getColumn() + 1) + ")";
            return shorten(message.toString()) + position;
        }
        final String message = jpe.getOriginalMessage();
        if (message != null && message.startsWith("Expected a field name")) {
            // the message of Jackson names a class of the YAML parser
            return KEY_MESSAGE + position(jpe.getLocation());
        }
        return shorten(String.valueOf(message)) + position(jpe.getLocation());
    }

    /** A message of a parser may repeat a name of the file, which is not limited as it is for JSON. */
    private static String shorten(final String message) {
        final String line = message.replace('\r', ' ').replace('\n', ' ');
        return line.length() <= MAX_MESSAGE_LENGTH ? line : line.substring(0, MAX_MESSAGE_LENGTH) + "...";
    }

    /** {@inheritDoc} */
    @Override
    void checkKey(final JsonParser parser, final String objectPath, final String keyPath)
            throws IOException, ReportFormatException {
        // the parser does not apply these two limits to YAML
        final int length = parser.currentName().length();
        if (length > MAX_NAME_LENGTH) {
            throw new ReportFormatException(
                    objectPath,
                    "Name length (" + length + ") exceeds the maximum allowed (" + MAX_NAME_LENGTH + ")",
                    parser.currentTokenLocation());
        }
        if (parser.getObjectId() != null) {
            throw new ReportFormatException(keyPath, "anchors (&name) are not allowed", parser.currentTokenLocation());
        }
    }

    /** {@inheritDoc} */
    @Override
    void checkValue(final JsonParser parser, final JsonToken token, final String valuePath)
            throws IOException, ReportFormatException {
        final String refused;
        if (parser instanceof YAMLParser yaml && yaml.isCurrentAlias()) {
            refused = "aliases (*name) are not allowed";
        } else if (parser.getObjectId() != null) {
            refused = "anchors (&name) are not allowed";
        } else if (parser.getTypeId() != null) {
            refused = "tags (!name) are not allowed";
        } else if (token.isNumeric() && parser.getTextLength() > MAX_NUMBER_LENGTH) {
            refused = "Number value length (" + parser.getTextLength() + ") exceeds the maximum allowed ("
                    + MAX_NUMBER_LENGTH + ")";
        } else {
            return;
        }
        throw new ReportFormatException(valuePath, refused, parser.currentTokenLocation());
    }
}

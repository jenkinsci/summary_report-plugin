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
import com.fasterxml.jackson.core.StreamReadFeature;

/**
 * JSON Parser Class.
 *
 * <p>A JSON report is an object with a {@code section}; {@link ParserTree} describes it and reads it. The
 * same {@link SectionBuilder} calls are made as for an XML report, so both formats give the same model.
 *
 * <p>Unlike {@link ParserXml}, this reader is strict: an unknown key, a value of the wrong type, a
 * {@code null} or a duplicate key is an error, and only the first error is reported. Report files come from
 * builds and are untrusted, so the size of the file and the nesting depth are limited.
 */
public class ParserJson extends ParserTree {

    /** Strict JSON only; the content of the file is never copied into an error message. */
    private static final JsonFactory FACTORY = JsonFactory.builder()
            .streamReadConstraints(constraints())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .disable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION)
            .build();

    /**
     * JSON Parser.
     *
     * @param jsonFile
     * 		Access path to the JSON file
     */
    public ParserJson(final String jsonFile) {
        super(jsonFile, FACTORY, "JSON", "object");
    }
}

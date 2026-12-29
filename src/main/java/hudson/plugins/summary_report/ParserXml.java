/*
 * The MIT License
 *
 * Copyright (c) 2012, Thomas Deruyter, Raynald Briand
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

import hudson.plugins.summary_report.report.Section;
import java.io.CharConversionException;
import java.io.File;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.Locator;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * XML Parser Class.
 *
 * <p>Report files come from builds and are untrusted. The parser therefore refuses DOCTYPE
 * declarations, which disables external entities (XXE) and entity expansion attacks. As for a JSON or YAML
 * report, the size of the file is limited to {@link ParserTree#MAX_BYTES} (1 MiB) and the nesting of the
 * elements, known or not, to {@link ParserTree#MAX_DEPTH} (16). A larger file is not parsed.
 */
public class ParserXml {

    private static final Logger LOGGER = Logger.getLogger(ParserXml.class.getName());

    /** The error for a file that cannot be read. The path of the file is only logged. */
    static final String UNREADABLE = "the file could not be read";

    private final String xmlPath;
    private Section resultat;

    /**
     * XML Parser.
     *
     * @param xmlFile
     * 		Access path to the xml file
     */
    public ParserXml(final String xmlFile) {
        this.xmlPath = xmlFile;
    }

    /**
     * Create a SAX parser factory hardened against XXE.
     */
    static SAXParserFactory newSecureFactory()
            throws ParserConfigurationException, SAXNotRecognizedException, SAXNotSupportedException {
        final SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setValidating(false);
        factory.setXIncludeAware(false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        return factory;
    }

    /**
     * Parsing entry point.
     *
     * @return an empty string on success, otherwise the error message
     */
    public String parse() {
        try {
            final long size = Files.size(Path.of(xmlPath));
            if (size > ParserTree.MAX_BYTES) {
                return "the file is " + size + " bytes, the limit for an XML report is " + ParserTree.MAX_BYTES
                        + " bytes (1 MiB)";
            }
            final SAXParser parseur = newSecureFactory().newSAXParser();
            final Analyse gestionnaire = new Analyse();
            parseur.parse(new File(xmlPath), gestionnaire);
            resultat = gestionnaire.getSection();
        } catch (ParserConfigurationException pce) {
            return pce.toString();
        } catch (SAXParseException spe) {
            // toString() has the systemId, which is the absolute path of the file on the controller
            LOGGER.log(Level.FINE, spe, () -> "Cannot parse the report " + xmlPath);
            return "line " + spe.getLineNumber() + ", column " + spe.getColumnNumber() + ": " + message(spe);
        } catch (SAXException sax) {
            LOGGER.log(Level.FINE, sax, () -> "Cannot parse the report " + xmlPath);
            return message(sax);
        } catch (IOException ioe) {
            // the message of the exception has the absolute path of the file
            LOGGER.log(Level.FINE, ioe, () -> "Cannot read the report " + xmlPath);
            return unreadable(ioe);
        } catch (InvalidPathException ipe) {
            // the message of the exception repeats the path it was given
            LOGGER.log(Level.FINE, ipe, () -> "Cannot read the report " + xmlPath);
            return UNREADABLE;
        }
        return "";
    }

    /**
     * The error for a file that could not be read. The message of the exception is only kept for a
     * character-encoding error, where the file was read and the message does not name it.
     */
    static String unreadable(final IOException ioe) {
        if (ioe instanceof CharConversionException || ioe instanceof CharacterCodingException) {
            final String message = ioe.getMessage();
            return message == null || message.isBlank() ? "the file is not valid UTF-8" : message;
        }
        return UNREADABLE;
    }

    /** The message of the parser. It is never empty, which would mean success. */
    private static String message(final SAXException sax) {
        final String message = sax.getMessage();
        return message == null || message.isBlank() ? "the file is not valid XML" : message;
    }

    /**
     * Return result of the section.
     */
    public Section result() {
        return resultat;
    }

    /**
     * Sub class for xml analysis.
     */
    static class Analyse extends DefaultHandler {

        private final SectionBuilder builder = new SectionBuilder();
        private final StringBuilder tmpText = new StringBuilder();
        private final StringBuilder pendingSpace = new StringBuilder();

        /** The number of elements that are open, known or not. */
        private int depth;

        /** Where the parser is in the file, or {@code null} if the parser did not say. */
        private Locator locator;

        /**
         * Main entry point.
         */
        public Analyse() {
            super();
        }

        @Override
        public void setDocumentLocator(final Locator documentLocator) {
            this.locator = documentLocator;
        }

        /** The error for an element that is nested deeper than {@link ParserTree#MAX_DEPTH}. */
        private SAXException tooDeep() {
            final String message = "the report is nested deeper than " + ParserTree.MAX_DEPTH + " elements";
            return locator == null ? new SAXException(message) : new SAXParseException(message, locator);
        }

        @Override
        public void characters(final char[] ch, final int start, final int length) throws SAXException {

            // SAX may deliver one text node in several chunks: collect them, the text is used in endElement
            if (builder.expectsText()) {
                if (new String(ch, start, length).isBlank()) {
                    // kept only if real text follows, and never before the first real text
                    if (tmpText.length() > 0) {
                        pendingSpace.append(ch, start, length);
                    }
                } else {
                    tmpText.append(pendingSpace).append(ch, start, length);
                    pendingSpace.setLength(0);
                }
            }
        }

        /**
         * Return the text collected for the current field or cell and reset the buffers.
         *
         * @return the text, or {@code null} if no chunk contained anything but empty characters
         */
        private String collectedText() {
            final String lecture = tmpText.toString();
            tmpText.setLength(0);
            pendingSpace.setLength(0);
            return lecture.isEmpty() ? null : lecture;
        }

        Section getSection() {
            return builder.build();
        }

        @Override
        public void endElement(final String uri, final String localName, final String qName) throws SAXException {
            depth--;
            switch (qName) {
                case "section":
                    builder.endSection();
                    break;
                case "tabs":
                    builder.endTabs();
                    break;
                case "tab":
                    builder.endTab();
                    break;
                case "accordion":
                    builder.endAccordion();
                    break;

                case "card":
                    builder.endCard();
                    break;
                case "field":
                    // without an open field the collected text is left for the open cell
                    if (builder.fieldOpen()) {
                        builder.endField(collectedText());
                    }
                    break;
                case "table":
                    builder.endTable();
                    break;
                case "tr":
                    builder.endRow();
                    break;
                case "td":
                    // without an open cell the collected text is left for the open field
                    if (builder.cellOpen()) {
                        builder.endCell(collectedText());
                    }
                    break;
                default:
                    break;
            }
        }

        @Override
        public void startElement(
                final String uri, final String localName, final String qName, final Attributes attributes)
                throws SAXException {
            if (depth >= ParserTree.MAX_DEPTH) {
                throw tooDeep();
            }
            depth++;
            switch (qName) {
                case "section":
                    builder.startSection(
                            attributes.getValue("name"),
                            attributes.getValue("line"),
                            attributes.getValue("column"),
                            attributes.getValue("fontcolor"),
                            attributes.getValue("order"));
                    break;
                case "tabs":
                    builder.startTabs();
                    break;
                case "tab":
                    builder.startTab(attributes.getValue("name"));
                    break;
                case "accordion":
                    builder.startAccordion(attributes.getValue("name"), attributes.getValue("open"));
                    break;
                case "card":
                    builder.startCard(attributes.getValue("title"));
                    break;
                case "field":
                    tmpText.setLength(0);
                    builder.startField(
                            attributes.getValue("name"),
                            attributes.getValue("value"),
                            attributes.getValue("href"),
                            attributes.getValue("titlecolor"),
                            attributes.getValue("detailcolor"),
                            attributes.getValue("status"),
                            attributes.getValue("delta"),
                            attributes.getValue("higher-is-better"));
                    break;
                case "table":
                    builder.startTable(attributes.getValue("sorttable"), attributes.getValue("header"));
                    break;
                case "tr":
                    builder.startRow();
                    break;
                case "td":
                    tmpText.setLength(0);
                    builder.startCell(
                            attributes.getValue("value"),
                            attributes.getValue("bgcolor"),
                            attributes.getValue("fontcolor"),
                            attributes.getValue("fontattribute"),
                            attributes.getValue("title"),
                            attributes.getValue("href"),
                            attributes.getValue("align"),
                            attributes.getValue("width"),
                            attributes.getValue("status"));
                    break;
                default:
                    break;
            }
        }
    }
}

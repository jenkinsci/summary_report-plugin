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

import hudson.plugins.summary_report.report.Accordion;
import hudson.plugins.summary_report.report.Field;
import hudson.plugins.summary_report.report.Section;
import hudson.plugins.summary_report.report.Tab;
import hudson.plugins.summary_report.report.Table;
import hudson.plugins.summary_report.report.Tabs;
import hudson.plugins.summary_report.report.Td;
import hudson.plugins.summary_report.report.Tr;
import java.io.File;
import java.io.IOException;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * XML Parser Class.
 *
 * <p>Report files come from builds and are untrusted. The parser therefore refuses DOCTYPE
 * declarations, which disables external entities (XXE) and entity expansion attacks.
 */
public class ParserXml {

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
            final SAXParser parseur = newSecureFactory().newSAXParser();
            final Analyse gestionnaire = new Analyse();
            parseur.parse(new File(xmlPath), gestionnaire);
            resultat = gestionnaire.getSection();
        } catch (ParserConfigurationException pce) {
            return pce.toString();
        } catch (SAXException sax) {
            return sax.toString();
        } catch (IOException ioe) {
            return ioe.toString();
        }
        return "";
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

        private Section section;
        private Tabs tmpTabs;
        private Tab tmpTab;
        private Field tmpField;
        private Table tmpTable;
        private Tr tmpTr;
        private Td tmpTd;
        private Accordion tmpAccordion;
        private final StringBuilder tmpText = new StringBuilder();
        private final StringBuilder pendingSpace = new StringBuilder();

        /**
         * FLAGS
         */
        private boolean fSection = false;

        private boolean fTabs = false;
        private boolean fTab = false;
        private boolean fField = false;
        private boolean fTable = false;
        private boolean fTr = false;
        private boolean fTd = false;
        private boolean fAccordion = false;

        /**
         * Main entry point.
         */
        public Analyse() {
            super();
            section = new Section();
        }

        @Override
        public void characters(final char[] ch, final int start, final int length) throws SAXException {

            // SAX may deliver one text node in several chunks: collect them, the text is used in endElement
            if (fField || fTd) {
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
            return section;
        }

        @Override
        public void endElement(final String uri, final String localName, final String qName) throws SAXException {

            if (qName.equals("field") && fField) {
                final String lecture = collectedText();
                if (lecture != null) {
                    tmpField.setCdata(lecture);
                }
            } else if (qName.equals("td") && fTd) {
                final String lecture = collectedText();
                if (lecture != null) {
                    tmpTd.setCdata(lecture);
                }
            }

            if (qName.equals("section") && fSection) {
                fSection = false;
            } else if (qName.equals("accordion") && fAccordion) {
                fAccordion = false;
                section.addObject(tmpAccordion);
            } else if (qName.equals("field") && fAccordion && fField) {
                fField = false;
                tmpAccordion.addObject(tmpField);
            } else if (qName.equals("table") && fAccordion && fTable) {
                fTable = false;
                tmpAccordion.addObject(tmpTable);
            } else if (qName.equals("tabs") && fTabs) {
                fTabs = false;
                section.addObject(tmpTabs);
            } else if (qName.equals("tab") && fTabs && fTab) {
                fTab = false;
                tmpTabs.addTab(tmpTab);
            } else if (qName.equals("field") && fTabs && fTab && fField) {
                fField = false;
                tmpTab.addObject(tmpField);
            } else if (qName.equals("table") && fTabs && fTab && fTable) {
                fTable = false;
                tmpTab.addObject(tmpTable);
            } else if (qName.equals("field") && fField) {
                fField = false;
                section.addObject(tmpField);
            } else if (qName.equals("table") && fTable) {
                fTable = false;
                section.addObject(tmpTable);
            } else if (qName.equals("tr") && fTr) {
                fTr = false;
                // a row outside a table is dropped, like an unknown element
                if (fTable) {
                    tmpTable.addTr(tmpTr);
                }
            } else if (qName.equals("td") && fTd) {
                fTd = false;
                // a cell outside a row is dropped, like an unknown element
                if (fTr) {
                    tmpTr.addTd(tmpTd);
                }
            }
        }

        @Override
        public void startElement(
                final String uri, final String localName, final String qName, final Attributes attributes)
                throws SAXException {
            if (qName.equals("section")) {
                fSection = true;
                section.setSectionName(attributes.getValue("name"));
                section.setLine(attributes.getValue("line"));
                section.setColumn(attributes.getValue("column"));
                section.setFontColor(attributes.getValue("fontcolor"));
            } else if (qName.equals("tabs")) {
                fTabs = true;
                tmpTabs = new Tabs();
            } else if (qName.equals("tab")) {
                fTab = true;
                tmpTab = new Tab();
                tmpTab.setTabName(attributes.getValue("name"));
            } else if (qName.equals("accordion")) {
                fAccordion = true;
                tmpAccordion = new Accordion();
                tmpAccordion.setAccordionName(attributes.getValue("name"));
            } else if (qName.equals("field")) {
                fField = true;
                tmpText.setLength(0);
                tmpField = new Field();
                tmpField.setFieldName(attributes.getValue("name"));
                tmpField.setFieldValue(attributes.getValue("value"));
                tmpField.setHref(attributes.getValue("href"));
                tmpField.setTitleColor(attributes.getValue("titlecolor"));
                tmpField.setDetailColor(attributes.getValue("detailcolor"));
            } else if (qName.equals("table")) {
                fTable = true;
                tmpTable = new Table();
                tmpTable.setSorttable(attributes.getValue("sorttable"));
            } else if (qName.equals("tr")) {
                fTr = true;
                tmpTr = new Tr();
            } else if (qName.equals("td")) {
                fTd = true;
                tmpText.setLength(0);
                tmpTd = new Td();
                tmpTd.setTdValue(attributes.getValue("value"));
                tmpTd.setBgColor(attributes.getValue("bgcolor"));
                tmpTd.setFontColor(attributes.getValue("fontcolor"));
                tmpTd.setFontAttribute(attributes.getValue("fontattribute"));
                tmpTd.setTitle(attributes.getValue("title"));
                tmpTd.setHref(attributes.getValue("href"));
                tmpTd.setAlign(attributes.getValue("align"));
                tmpTd.setWidth(attributes.getValue("width"));
            }
        }
    }
}

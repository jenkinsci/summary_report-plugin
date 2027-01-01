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
package hudson.plugins.summary_report.report;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.kohsuke.stapler.export.Exported;
import org.kohsuke.stapler.export.ExportedBean;

/**
 * This class represents one report for one build.
 *
 */
@ExportedBean
public class Report {

    private ArrayList<Section> reportSection;

    /**
     * Initialize the section.
     */
    public Report() {
        reportSection = new ArrayList<Section>();
    }

    /**
     * Return the current list of section.
     *
     * @return section
     *      the current section list
     */
    @Exported(name = "sections", inline = true)
    public ArrayList<Section> getSection() {
        return reportSection;
    }

    /**
     * Assign a section list to the report.
     *
     * @param section
     *      the section list to set
     */
    public void setSection(final ArrayList<Section> section) {
        this.reportSection = section;
    }

    /**
     * Add a new section to the report, after every section with the same or a lower order.
     *
     * @param section
     *      The section to add in the list of sections
     */
    public void addSection(final Section section) {
        int index = this.reportSection.size();
        while (index > 0 && this.reportSection.get(index - 1).getOrder() > section.getOrder()) {
            index--;
        }
        this.reportSection.add(index, section);
    }

    /**
     * The changes of the fields of a section that set {@code delta}, against the matching fields of this report,
     * which is the report of an earlier build. The matching section comes from the same report file and has the
     * same name, so sections of builds from before file names were stored match nothing. In it, a field matches
     * the field with the same name in the accordion, card, or tab of the same name, at the same position among
     * the fields there with that name. All fields of the section are paired in one pass, so a section with many
     * fields stays cheap.
     *
     * @param section
     *      a section of the later report
     * @return the change of each field of the section that has one
     */
    public Map<Field, Field.Change> changesOf(final Section section) {
        Map<Field, Field.Change> changes = new IdentityHashMap<>();
        Section match = null;
        for (Section candidate : reportSection) {
            if (Objects.equals(candidate.getFileName(), section.getFileName())
                    && Objects.equals(candidate.getSectionName(), section.getSectionName())) {
                match = candidate;
                break;
            }
        }
        if (match == null) {
            return changes;
        }
        Map<List<String>, List<Field>> earlier = fieldsOf(match);
        for (Map.Entry<List<String>, List<Field>> named : fieldsOf(section).entrySet()) {
            List<Field> before = earlier.getOrDefault(named.getKey(), List.of());
            List<Field> now = named.getValue();
            for (int i = 0; i < now.size(); i++) {
                Field.Change change = now.get(i).changeFrom(i < before.size() ? before.get(i) : null);
                if (change != null) {
                    changes.put(now.get(i), change);
                }
            }
        }
        return changes;
    }

    /**
     * Whether a field of a section sets {@code delta}.
     *
     * @param section
     *      the section
     * @return {@code true} if a field of the section, also in an accordion, card, or tab, sets {@code delta}
     */
    public static boolean hasDelta(final Section section) {
        return hasDelta(section.getObjectList());
    }

    private static boolean hasDelta(final List<Object> objects) {
        for (Object object : objects) {
            if (object instanceof Field && ((Field) object).isDelta()) {
                return true;
            } else if (object instanceof Accordion && hasDelta(((Accordion) object).getObjectList())) {
                return true;
            } else if (object instanceof Card && hasDelta(((Card) object).getObjectList())) {
                return true;
            } else if (object instanceof Tabs) {
                for (Tab tab : ((Tabs) object).getTabList()) {
                    if (hasDelta(tab.getObjectList())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * The fields of a section, including those in accordions, cards, and tabs, grouped by where they are: the key
     * holds the names of the containers around a field, then its own name. Each group is in document order.
     */
    private static Map<List<String>, List<Field>> fieldsOf(final Section section) {
        Map<List<String>, List<Field>> fields = new HashMap<>();
        addFields(section.getObjectList(), List.of(), fields);
        return fields;
    }

    private static void addFields(
            final List<Object> objects, final List<String> path, final Map<List<String>, List<Field>> fields) {
        for (Object object : objects) {
            if (object instanceof Field) {
                Field field = (Field) object;
                fields.computeIfAbsent(inside(path, field.getFieldName()), key -> new ArrayList<>())
                        .add(field);
            } else if (object instanceof Accordion) {
                Accordion accordion = (Accordion) object;
                addFields(accordion.getObjectList(), inside(path, accordion.getAccordionName()), fields);
            } else if (object instanceof Card) {
                Card card = (Card) object;
                addFields(card.getObjectList(), inside(path, card.getTitle()), fields);
            } else if (object instanceof Tabs) {
                for (Tab tab : ((Tabs) object).getTabList()) {
                    addFields(tab.getObjectList(), inside(path, tab.getTabName()), fields);
                }
            }
        }
    }

    /** The path with one more name at the end, which may be {@code null}. */
    private static List<String> inside(final List<String> path, final String name) {
        List<String> longer = new ArrayList<>(path);
        longer.add(name);
        return longer;
    }
}

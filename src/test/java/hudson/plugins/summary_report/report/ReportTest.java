package hudson.plugins.summary_report.report;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 *
 * @author br80
 */
public class ReportTest {

    public ReportTest() {}

    /**
     * Test of Section methods, of class Report.
     */
    @Test
    public void testSection() {

        Report instance = new Report();

        ArrayList<Section> section = new ArrayList<Section>();

        Section section1 = new Section();
        Section section2 = new Section();

        assertNotSame(section1, section2);

        /**************/
        /** Phase 1  **/
        /**************/
        // Test of getter
        assertEquals(section, instance.getSection());

        /**************/
        /** Phase 2  **/
        /**************/
        section.add(section1);
        section.add(section2);

        instance.setSection(section);

        // Test of setter
        assertEquals(section, instance.getSection());

        /**************/
        /** Phase 3  **/
        /**************/
        Report instance2 = new Report();

        instance2.addSection(section1);
        instance2.addSection(section2);

        assertEquals(section, instance.getSection());
    }

    @Test
    void sectionsAreOrderedByOrderThenByArrival() {
        Report report = new Report();
        report.addSection(section("details", null));
        report.addSection(section("last", 5));
        report.addSection(section("summary", -1));
        report.addSection(section("later", null));
        report.addSection(section("also last", 5));

        List<String> names = new ArrayList<>();
        for (Section s : report.getSection()) {
            names.add(s.getSectionName());
        }
        assertEquals(List.of("summary", "details", "later", "last", "also last"), names);
    }

    private static Section section(String name, Integer order) {
        Section section = new Section();
        section.setSectionName(name);
        section.setOrder(order);
        return section;
    }

    @Test
    void changesOfMatchesSectionAndFieldName() {
        Report previous = new Report();
        Section other = section("Other", null);
        other.addObject(field("Unit tests", "1"));
        previous.addSection(other);
        Section tests = section("Tests", null);
        tests.addObject(field("Unit tests", "10"));
        tests.addObject(tabs(tab("Linux", field("Duration", "30")), tab("Windows", field("Duration", "45"))));
        tests.addObject(accordion("Details", field("Skipped", "2")));
        tests.addObject(card("Summary", field("Coverage", "80")));
        tests.addObject(field("Plain", "4"));
        previous.addSection(tests);

        Section current = section("Tests", null);
        Field unitTests = delta(field("Unit tests", "12"));
        Field linuxDuration = delta(field("Duration", "31"));
        Field windowsDuration = delta(field("Duration", "44"));
        Field skipped = delta(field("Skipped", "3"));
        Field coverage = delta(field("Coverage", "85"));
        Field added = delta(field("New", "1"));
        Field plain = field("Plain", "5");
        Field outside = delta(field("Duration", "40"));

        current.addObject(unitTests);
        current.addObject(tabs(tab("Linux", linuxDuration), tab("Windows", windowsDuration)));
        current.addObject(accordion("Details", skipped));
        current.addObject(card("Summary", coverage));

        for (Field field : List.of(added, plain, outside)) {
            current.addObject(field);
        }

        Map<Field, Field.Change> changes = previous.changesOf(current);
        assertEquals("+2", changes.get(unitTests).getText());
        // A field in a tab, accordion, or card matches the same named container.
        assertEquals("+1", changes.get(linuxDuration).getText());
        assertEquals("-1", changes.get(windowsDuration).getText());
        assertEquals("+1", changes.get(skipped).getText());
        assertEquals("+5", changes.get(coverage).getText());

        // A new field, a field outside a matching container, or a field without delta has no change.
        assertEquals(5, changes.size());
        assertTrue(Report.hasDelta(current));

        Section missing = section("Missing", null);
        missing.addObject(delta(field("Unit tests", "12")));
        assertTrue(previous.changesOf(missing).isEmpty());

        Section withoutDelta = section("Tests", null);
        withoutDelta.addObject(field("Unit tests", "12"));
        assertFalse(Report.hasDelta(withoutDelta));
    }

    @Test
    void changesOfMatchesTheTabOfTheSameName() {
        Report previous = new Report();
        Section tests = section("Tests", null);
        tests.addObject(tabs(
                tab("Linux", field("Duration", "30")),
                tab("Windows", field("Duration", "45"), field("Duration", "50"))));
        previous.addSection(tests);

        // The Linux stage did not run in this build.
        Section current = section("Tests", null);
        Field first = delta(field("Duration", "44"));
        Field second = delta(field("Duration", "52"));
        current.addObject(tabs(tab("Windows", first, second)));

        Map<Field, Field.Change> changes = previous.changesOf(current);
        assertEquals("-1", changes.get(first).getText());
        // A repeated name matches the field at the same position in the same tab.
        assertEquals("+2", changes.get(second).getText());
    }

    @Test
    void changesOfUsesTheSectionOfTheSameFile() {
        Report previous = new Report();
        Section integration = section("Tests", null);
        integration.setFileName("it/summary.xml");
        integration.addObject(field("Passed", "40"));
        previous.addSection(integration);

        Section unit = section("Tests", null);
        unit.setFileName("unit/summary.xml");
        unit.addObject(field("Passed", "1000"));
        previous.addSection(unit);

        Section current = section("Tests", null);
        current.setFileName("unit/summary.xml");
        Field passed = delta(field("Passed", "1001"));
        current.addObject(passed);
        assertEquals("+1", previous.changesOf(current).get(passed).getText());

        // A file that is new in this build is not compared with another file.
        current.setFileName("new/summary.xml");
        assertTrue(previous.changesOf(current).isEmpty());

        // Older plugin versions stored no file name, so the matching file is unknown.
        Report older = new Report();
        Section old = section("Tests", null);
        old.addObject(field("Passed", "999"));
        older.addSection(old);
        assertTrue(older.changesOf(current).isEmpty());
    }

    private static Tabs tabs(Tab... tabs) {
        Tabs all = new Tabs();
        for (Tab tab : tabs) {
            all.addTab(tab);
        }
        return all;
    }

    private static Tab tab(String name, Field... fields) {
        Tab tab = new Tab();
        tab.setTabName(name);
        for (Field field : fields) {
            tab.addObject(field);
        }
        return tab;
    }

    private static Accordion accordion(String name, Field field) {
        Accordion accordion = new Accordion();
        accordion.setAccordionName(name);
        accordion.addObject(field);
        return accordion;
    }

    private static Card card(String title, Field field) {
        Card card = new Card();
        card.setTitle(title);
        card.addObject(field);
        return card;
    }

    private static Field delta(Field field) {
        field.setDelta("true");
        return field;
    }

    private static Field field(String name, String value) {
        Field field = new Field();
        field.setFieldName(name);
        field.setFieldValue(value);
        return field;
    }
}

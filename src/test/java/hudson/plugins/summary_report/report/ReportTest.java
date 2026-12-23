package hudson.plugins.summary_report.report;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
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
}

package hudson.plugins.summary_report.report;

import static org.junit.jupiter.api.Assertions.*;

import hudson.model.BallColor;
import org.junit.jupiter.api.Test;

/**
 *
 * @author br80
 */
public class FieldTest {

    public FieldTest() {}

    /**
     * Test of Status methods, of class Field.
     */
    @Test
    public void testStatus() {
        String expResult = "fieldTest";
        Field instance = new Field();

        // Test of getter
        // In default value, status of new instance of Field is field
        assertEquals("field", instance.getStatus());

        instance.setStatus(expResult);

        // Test of setter
        assertEquals(expResult, instance.getStatus());
    }

    /**
     * Test of FieldName methods, of class Field.
     */
    @Test
    public void testFieldName() {
        String expResult = "FieldName";
        Field instance = new Field();

        // Test of getter
        assertEquals(null, instance.getFieldName());

        instance.setFieldName(expResult);

        // Test of setter
        assertEquals(expResult, instance.getFieldName());
    }

    /**
     * Test of FieldValue methods, of class Field.
     */
    @Test
    public void testFieldValue() {
        String expResult = "FieldValue";
        Field instance = new Field();

        // Test of getter
        assertEquals(null, instance.getFieldValue());

        instance.setFieldValue(expResult);

        // Test of setter
        assertEquals(expResult, instance.getFieldValue());
    }

    /**
     * Test of Cdata methods, of class Field.
     */
    @Test
    public void testCdata() {
        String expResult = "Cdata";
        Field instance = new Field();

        // Test of getter
        assertEquals(null, instance.getCdata());

        instance.setCdata(expResult);

        // Test of setter
        assertEquals(expResult, instance.getCdata());
    }

    /**
     * Test of Href methods, of class Field.
     */
    @Test
    public void testHref() {
        String expResult = "Href";
        Field instance = new Field();

        // Test of getter
        assertEquals(null, instance.getHref());

        instance.setHref(expResult);

        // Test of setter
        assertEquals(expResult, instance.getHref());
    }

    /**
     * Test of BuildStatus methods, of class Field.
     */
    @Test
    public void testBuildStatus() {
        Field instance = new Field();

        assertNull(instance.getBuildStatus());
        assertNull(instance.getSafeBuildStatus());

        instance.setBuildStatus("unstable");

        assertEquals("unstable", instance.getBuildStatus());
        assertEquals(BallColor.YELLOW, instance.getSafeBuildStatus());
        // the kind of object is a separate property
        assertEquals("field", instance.getStatus());

        instance.setBuildStatus("passed");
        assertNull(instance.getSafeBuildStatus());
    }

    @Test
    void changeIsShownWithItsSign() {
        assertChange("+12", "better", "1686", "1674");
        assertChange("-3", "worse", "7", "10");
        assertChange("0", "same", "5", "5");
        // the change keeps the decimals of the values and the percent sign
        assertChange("-0.69%", "worse", "96.09%", "96.78%");
        assertChange("+0.50", "better", " 2.50 ", "2");
        assertChange("+" + "9".repeat(49) + "8", "better", "9".repeat(50), "1");
    }

    @Test
    void lowerIsBetterFlipsTheDirection() {
        Field field = field("8", "true");
        field.setHigherIsBetter("false");
        assertEquals("worse", field.changeFrom(field("5", null)).getDirection());
        field.setHigherIsBetter("NO");
        assertEquals("better", field.changeFrom(field("10", null)).getDirection());
        field.setHigherIsBetter("true");
        assertTrue(field.isHigherIsBetter());
    }

    @Test
    void noChangeWithoutDeltaOrNumbers() {
        assertNull(field("5", null).changeFrom(field("3", null)), "delta is not set");
        assertNull(field("5", "false").changeFrom(field("3", null)), "delta is off");
        assertNull(field("5", "true").changeFrom(null), "no previous field");
        assertNull(field("5 ms", "true").changeFrom(field("3 ms", null)), "not a plain number");
        assertNull(field("1,686", "true").changeFrom(field("1,674", null)), "not a plain number");
        assertNull(field("50%", "true").changeFrom(field("40", null)), "a percentage and a number");
        assertNull(field(null, "true").changeFrom(field("3", null)), "no value");
        assertNull(field("9".repeat(51), "true").changeFrom(field("1", null)), "too long to compare");
    }

    private static void assertChange(String text, String direction, String value, String previousValue) {
        Field.Change change = field(value, "true").changeFrom(field(previousValue, null));
        assertEquals(text, change.getText());
        assertEquals(direction, change.getDirection());
    }

    private static Field field(String value, String delta) {
        Field field = new Field();
        field.setFieldValue(value);
        field.setDelta(delta);
        return field;
    }
}

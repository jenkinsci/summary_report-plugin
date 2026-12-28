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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.model.ParametersAction;
import hudson.model.ParametersDefinitionProperty;
import hudson.model.Result;
import hudson.model.StringParameterDefinition;
import hudson.model.StringParameterValue;
import hudson.plugins.summary_report.report.Section;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.htmlunit.html.DomElement;
import org.htmlunit.html.HtmlPage;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.cps.SnippetizerTester;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.jenkinsci.plugins.workflow.steps.CoreStep;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class PipelineTest {

    private JenkinsRule j;

    @BeforeEach
    void setUp(JenkinsRule rule) {
        j = rule;
    }

    private static String report(String file, String name) {
        return report(file, name, "");
    }

    /** A report whose section also has these attributes, for example {@code order="1"}. */
    private static String report(String file, String name, String attributes) {
        return "writeFile file: '" + file + "', text: '<section name=\"" + name + "\" " + attributes
                + "><field name=\"f\" value=\"v\"/>"
                + "<accordion name=\"acc\"><field name=\"a\" value=\"b\"/></accordion></section>'\n"
                + "archiveArtifacts '" + file + "'\n";
    }

    private WorkflowRun run(String name, String script) throws Exception {
        return run(name, script, Result.SUCCESS);
    }

    private WorkflowRun run(String name, String script, Result expected) throws Exception {
        WorkflowJob p = j.createProject(WorkflowJob.class, name);
        p.setDefinition(new CpsFlowDefinition(script, true));
        return j.assertBuildStatus(expected, p.scheduleBuild2(0));
    }

    @Test
    void missingArchiveStillFailsByDefault() throws Exception {
        WorkflowRun build = run("noArchive", "node { summaryReport 'missing.xml' }", Result.FAILURE);
        assertNull(build.getAction(SummaryReportBuildAction.class));
    }

    @Test
    void unmatchedPatternsAreOptionalByDefault() throws Exception {
        WorkflowRun build =
                run("optional", "node {\n" + report("other.xml", "Other") + "summaryReport 'missing.xml'\n}");
        j.assertLogContains("No archived artifact matches 'missing.xml'", build);
    }

    @Test
    void requiredReportMustMatch() throws Exception {
        WorkflowRun build = run(
                "required",
                "node {\n" + report("other.xml", "Other") + "summaryReport name: 'missing.xml', allowEmpty: false\n}",
                Result.FAILURE);
        j.assertLogContains("No archived artifact matches 'missing.xml'", build);
    }

    @Test
    void malformedReportCanFailBuildWithoutLosingValidSections() throws Exception {
        WorkflowRun build = run(
                "invalid",
                "node {\n" + report("valid.xml", "Valid")
                        + "writeFile file: 'bad.xml', text: '<section>'\n"
                        + "archiveArtifacts 'bad.xml'\n"
                        + "summaryReport name: '*.xml', failOnError: 'failure'\n}",
                Result.FAILURE);
        assertEquals(List.of("Valid"), sectionNames(build));
        assertEquals(
                1,
                build.getAction(SummaryReportBuildAction.class).getFileError().size());
    }

    @Test
    void laterPublicationIgnoresEarlierParseErrors() throws Exception {
        run(
                "separate",
                "node {\n" + report("valid.xml", "Valid")
                        + "writeFile file: 'bad.xml', text: '<section>'\n"
                        + "archiveArtifacts 'bad.xml'\n"
                        + "summaryReport name: 'bad.xml', failOnError: 'unstable'\n"
                        + "summaryReport name: 'missing.xml,valid.xml', allowEmpty: false, failOnError: 'failure'\n}",
                Result.UNSTABLE);
    }

    private static List<String> sectionNames(WorkflowRun b) {
        List<String> names = new ArrayList<>();
        for (Section s : b.getAction(SummaryReportBuildAction.class).getReport().getSection()) {
            names.add(s.getSectionName());
        }
        return names;
    }

    private static int occurrences(String text, String word) {
        return text.split(java.util.regex.Pattern.quote(word), -1).length - 1;
    }

    @Test
    void stagesAreMergedIntoOneSummaryWithoutDuplicates() throws Exception {
        WorkflowRun b = run(
                "stages",
                "pipeline {\n  agent any\n  stages {\n"
                        + "    stage('Build') { steps {\n" + report("build.xml", "Build stage")
                        + "      summaryReport 'build.xml'\n    } }\n"
                        + "    stage('Test') { steps {\n" + report("test.xml", "Test stage")
                        // overlapping pattern: build.xml must not be published twice
                        + "      summaryReport '*.xml'\n    } }\n"
                        + "  }\n}");

        assertEquals(1, b.getActions(SummaryReportBuildAction.class).size());
        assertEquals(List.of("Build stage", "Test stage"), sectionNames(b));

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            String text = wc.getPage(b).asNormalizedText();
            assertEquals(1, occurrences(text, "Build stage"), text);
            assertEquals(1, occurrences(text, "Test stage"), text);
        }

        b.reload();
        assertEquals(List.of("Build stage", "Test stage"), sectionNames(b));
    }

    @Test
    void sectionsAreShownInTheirOrder() throws Exception {
        WorkflowRun b = run(
                "ordered",
                "node {\n" + report("details.xml", "Details section") + report("end.xml", "End section", "order=\"5\"")
                        + report("summary.xml", "Summary section", "order=\"-1\"")
                        + "summaryReport '*.xml'\n"
                        // a later call without an order still comes before the section with order 5
                        + report("later.xml", "Later section") + "summaryReport 'later.xml'\n}");

        List<String> expected = List.of("Summary section", "Details section", "Later section", "End section");
        assertEquals(expected, sectionNames(b));

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            String text = wc.getPage(b).asNormalizedText();
            int previous = -1;
            for (String name : expected) {
                int index = text.indexOf(name);
                assertTrue(index > previous, name + " is out of order in: " + text);
                previous = index;
            }
        }

        b.reload();
        assertEquals(expected, sectionNames(b));
        // the order is saved too, so a section published after a restart still lands in the right place
        assertEquals(
                -1,
                b.getAction(SummaryReportBuildAction.class)
                        .getReport()
                        .getSection()
                        .get(0)
                        .getOrder());
    }

    @Test
    void republishingTheSameFileNameIsLogged() throws Exception {
        WorkflowRun b = run(
                "samename",
                "node {\n" + report("r.xml", "First content") + "summaryReport 'r.xml'\n"
                        + report("r.xml", "Second content") + "summaryReport 'r.xml'\n}");
        assertEquals(List.of("Second content"), sectionNames(b));
        j.assertLogContains("Skipping 'r.xml': a report with this name was already published in this build", b);
    }

    @Test
    void parallelStagesArePublished() throws Exception {
        WorkflowRun b = run(
                "parallel",
                "pipeline {\n  agent any\n  stages {\n    stage('Checks') { parallel {\n"
                        + "      stage('A') { steps {\n" + report("a.xml", "Branch A") + "summaryReport 'a.xml'\n } }\n"
                        + "      stage('B') { steps {\n" + report("b.xml", "Branch B") + "summaryReport 'b.xml'\n } }\n"
                        + "      stage('C') { steps {\n" + report("c.xml", "Branch C") + "summaryReport 'c.xml'\n } }\n"
                        + "    } }\n  }\n}");
        assertEquals(1, b.getActions(SummaryReportBuildAction.class).size());
        List<String> names = sectionNames(b);
        assertEquals(3, names.size(), names.toString());
        assertTrue(names.containsAll(List.of("Branch A", "Branch B", "Branch C")), names.toString());
    }

    @Test
    void publishOnceInPostSection() throws Exception {
        WorkflowRun b = run(
                "post",
                "pipeline {\n  agent any\n  stages {\n"
                        + "    stage('Build') { steps {\n" + report("reports/2-build.xml", "Build") + "    } }\n"
                        + "    stage('Test') { steps {\n" + report("reports/1-test.xml", "Test") + "    } }\n"
                        + "  }\n  post { always { summaryReport 'reports/*.xml' } }\n}");
        // sections are ordered by file name
        assertEquals(List.of("Test", "Build"), sectionNames(b));
    }

    @Test
    void withEnvVariableInPatternIsExpanded() throws Exception {
        WorkflowRun b = run(
                "withenv",
                "node {\n" + report("wanted.xml", "Wanted") + report("other.xml", "Other")
                        // single quotes: Groovy leaves ${REPORT} alone, the plugin has to expand it
                        + "withEnv(['REPORT=wanted']) { summaryReport '${REPORT}.xml' }\n}");
        assertEquals(List.of("Wanted"), sectionNames(b));
    }

    @Test
    void parameterInPatternIsExpanded() throws Exception {
        WorkflowJob p = j.createProject(WorkflowJob.class, "parameter");
        p.addProperty(new ParametersDefinitionProperty(new StringParameterDefinition("REPORT", "other")));
        p.setDefinition(new CpsFlowDefinition(
                "node {\n" + report("wanted.xml", "Wanted") + report("other.xml", "Other")
                        + "summaryReport '${REPORT}.xml'\n}",
                true));
        WorkflowRun b = j.assertBuildStatusSuccess(
                p.scheduleBuild2(0, new ParametersAction(new StringParameterValue("REPORT", "wanted"))));
        assertEquals(List.of("Wanted"), sectionNames(b));
    }

    @Test
    void summaryIsShownOnPipelineProjectPage() throws Exception {
        WorkflowRun b = run("project", "node {\n" + report("r.xml", "Pipeline summary") + "summaryReport 'r.xml'\n}");
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(b.getParent());
            String text = page.asNormalizedText();
            assertTrue(text.contains("Result of build #1"), text);
            assertEquals(1, occurrences(text, "Pipeline summary"), text);
            // in the main column as a summary row, not in the floating box next to the trend charts
            assertEquals(
                    1,
                    page.getByXPath("//tr[contains(@class,'app-summary')]"
                                    + "//*[contains(@class,'summary_report_section_title')]")
                            .size());
            assertTrue(page.getByXPath("//div[@style='float:right']//*[contains(@class,'summary_report_build')]")
                    .isEmpty());
            assertNotNull(page.getFirstByXPath("//h2//a[contains(@href,'/job/project/1/')]"));
        }
    }

    @Test
    void deltaShowsTheChangeAgainstThePreviousBuild() throws Exception {
        WorkflowJob p = j.createProject(WorkflowJob.class, "delta");
        p.setDefinition(new CpsFlowDefinition(deltaReport("1674", "5", "30"), true));
        WorkflowRun first = j.buildAndAssertSuccess(p);
        p.setDefinition(new CpsFlowDefinition(deltaReport("1686", "8", "28"), true));
        WorkflowRun second = j.buildAndAssertSuccess(p);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            // the first build has nothing to compare with
            assertTrue(wc.getPage(first)
                    .getByXPath("//*[contains(@class,'summary_report_delta')]")
                    .isEmpty());
            // the build page and the project page of the second build
            for (HtmlPage page : List.of(wc.getPage(second), wc.getPage(p))) {
                String text = page.asNormalizedText();
                assertTrue(text.contains("Unit tests: 1686 (+12)"), text);
                assertTrue(text.contains("Warnings: 8 (+3)"), text);
                assertNotNull(page.getFirstByXPath(
                        "//span[contains(@class,'summary_report_delta_better') and text()='(+12)']"));
                // fewer warnings are better, so more is worse
                assertNotNull(page.getFirstByXPath(
                        "//span[contains(@class,'summary_report_delta_worse') and text()='(+3)']"));
                // a field in a tab is compared too
                assertNotNull(page.getFirstByXPath(
                        "//span[contains(@class,'summary_report_delta_better') and text()='(-2)']"));
            }
        }
    }

    @Test
    void noChangeWhenThePreviousBuildHasNoReport() throws Exception {
        WorkflowJob p = j.createProject(WorkflowJob.class, "deltaAfterNoReport");
        p.setDefinition(new CpsFlowDefinition("echo 'no report'", true));
        j.buildAndAssertSuccess(p);
        p.setDefinition(new CpsFlowDefinition(deltaReport("1686", "8", "28"), true));
        WorkflowRun second = j.buildAndAssertSuccess(p);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(second);
            assertTrue(page.asNormalizedText().contains("Unit tests: 1686"));
            assertTrue(page.getByXPath("//*[contains(@class,'summary_report_delta')]")
                    .isEmpty());
        }
    }

    @Test
    void noChangeWhenThePreviousReportIsNoLongerArchived() throws Exception {
        WorkflowJob p = j.createProject(WorkflowJob.class, "deltaAfterDeletedReport");
        p.setDefinition(new CpsFlowDefinition(deltaReport("1674", "5", "30"), true));
        WorkflowRun first = j.buildAndAssertSuccess(p);
        // as when the job keeps the artifacts of fewer builds than it keeps builds
        Files.delete(first.getArtifactsDir().toPath().resolve("r.xml"));
        p.setDefinition(new CpsFlowDefinition(deltaReport("1686", "8", "28"), true));
        WorkflowRun second = j.buildAndAssertSuccess(p);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            for (HtmlPage page : List.of(wc.getPage(second), wc.getPage(p))) {
                String text = page.asNormalizedText();
                assertTrue(text.contains("Unit tests: 1686"), text);
                assertFalse(text.contains("Missing Report"), text);
                assertTrue(page.getByXPath("//*[contains(@class,'summary_report_delta')]")
                        .isEmpty());
            }
        }
    }

    @Test
    void deltaIsShownInEverySection() throws Exception {
        WorkflowJob p = j.createProject(WorkflowJob.class, "deltaSections");
        p.setDefinition(new CpsFlowDefinition(twoReports("10", "20"), true));
        j.buildAndAssertSuccess(p);
        p.setDefinition(new CpsFlowDefinition(twoReports("11", "25"), true));
        WorkflowRun second = j.buildAndAssertSuccess(p);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            String text = wc.getPage(second).asNormalizedText();
            assertTrue(text.contains("Passed: 11 (+1)"), text);
            assertTrue(text.contains("Coverage: 25% (+5%)"), text);
        }
    }

    private static String twoReports(String passed, String coverage) {
        return "node {\nwriteFile file: 'a.xml', text: '<section name=\"Tests\">"
                + "<field name=\"Passed\" value=\"" + passed + "\" delta=\"true\"/></section>'\n"
                + "writeFile file: 'b.xml', text: '<section name=\"Coverage\">"
                + "<field name=\"Coverage\" value=\"" + coverage + "%\" delta=\"true\"/></section>'\n"
                + "archiveArtifacts '*.xml'\nsummaryReport 'a.xml,b.xml'\n}";
    }

    private static String deltaReport(String tests, String warnings, String duration) {
        return "node {\nwriteFile file: 'r.xml', text: '<section name=\"Tests\">"
                + "<field name=\"Unit tests\" value=\"" + tests + "\" delta=\"true\"/>"
                + "<field name=\"Warnings\" value=\"" + warnings + "\" delta=\"true\" higher-is-better=\"false\"/>"
                + "<tabs><tab name=\"Linux\"><field name=\"Duration\" value=\"" + duration
                + "\" delta=\"true\" higher-is-better=\"false\"/></tab></tabs>"
                + "</section>'\narchiveArtifacts 'r.xml'\nsummaryReport 'r.xml'\n}";
    }

    @Test
    void summaryCanBeHiddenFromPipelineProjectPage() throws Exception {
        WorkflowRun b = run(
                "hidden",
                "node {\n" + report("r.xml", "Only on build page")
                        + "summaryReport name: 'r.xml', shownOnProjectPage: false\n}");
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            assertTrue(wc.getPage(b).asNormalizedText().contains("Only on build page"));
            assertFalse(wc.getPage(b.getParent()).asNormalizedText().contains("Only on build page"));
        }
    }

    @Test
    void jobsWithoutSummaryHaveNoProjectAction() throws Exception {
        WorkflowRun b = run("plain", "node { echo 'hello' }");
        assertNull(b.getParent().getAction(SummaryReportProjectAction.class));
    }

    @Test
    void eachSectionHasItsOwnRememberedState() throws Exception {
        WorkflowRun b = run(
                "keys", "node {\n" + report("one.xml", "One") + report("two.xml", "Two") + "summaryReport '*.xml'\n}");
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(b);
            Set<String> keys = new HashSet<>();
            for (Object o : page.getByXPath("//*[@data-summary-report-key]")) {
                assertTrue(keys.add(((DomElement) o).getAttribute("data-summary-report-key")), "duplicate key");
            }
            assertEquals(2, keys.size(), keys.toString());
        }
    }

    @Test
    void eachSectionIsACoreSummaryRow() throws Exception {
        WorkflowRun b = run(
                "rows", "node {\n" + report("one.xml", "One") + report("two.xml", "Two") + "summaryReport '*.xml'\n}");
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(b);
            List<String> titles = new ArrayList<>();
            for (Object o : page.getByXPath(
                    "//tr[contains(@class,'app-summary')]//*[contains(@class,'summary_report_section_title')]")) {
                titles.add(((DomElement) o).getTextContent().trim());
            }
            assertEquals(List.of("One", "Two"), titles);
            // each section row uses the plugin's own symbol (the clipboard is the only <rect> in it)
            assertEquals(
                    2,
                    page.getByXPath("//tr[contains(@class,'app-summary')][.//*[contains(@class,"
                                    + "'summary_report_section_title')]]/td[1]//*[local-name()='rect']")
                            .size());
            assertTrue(page.getByXPath("//div[contains(@class,'summary_report_build')]//h2")
                    .isEmpty());
            // the label separator is real text, so copying the report keeps "name: value"
            String text = page.asNormalizedText();
            assertTrue(text.contains("f: v"), text);
        }
    }

    @Test
    void snippetUsesSymbol() throws Exception {
        SnippetizerTester st = new SnippetizerTester(j);
        st.assertRoundTrip(new CoreStep(new SummaryReportPublisher("reports/*.xml")), "summaryReport 'reports/*.xml'");
        SummaryReportPublisher hidden = new SummaryReportPublisher("reports/*.xml");
        hidden.setShownOnProjectPage(false);
        st.assertRoundTrip(new CoreStep(hidden), "summaryReport name: 'reports/*.xml', shownOnProjectPage: false");
        assertNotNull(hidden.getName());
    }
}

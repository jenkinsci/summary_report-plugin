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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import hudson.Launcher;
import hudson.model.AbstractBuild;
import hudson.model.BuildListener;
import hudson.model.FreeStyleBuild;
import hudson.model.FreeStyleProject;
import hudson.model.ParametersAction;
import hudson.model.ParametersDefinitionProperty;
import hudson.model.Result;
import hudson.model.StringParameterDefinition;
import hudson.model.StringParameterValue;
import hudson.plugins.summary_report.report.Field;
import hudson.plugins.summary_report.report.Section;
import hudson.tasks.ArtifactArchiver;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import org.htmlunit.html.DomElement;
import org.htmlunit.html.HtmlAnchor;
import org.htmlunit.html.HtmlPage;
import org.htmlunit.xml.XmlPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.TestBuilder;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class SummaryReportPublisherTest {

    private JenkinsRule j;

    @BeforeEach
    void setUp(JenkinsRule rule) {
        j = rule;
    }

    private FreeStyleBuild buildWithReport(String name, String xml, boolean shownOnProjectPage) throws Exception {
        FreeStyleProject project = j.createFreeStyleProject(name);
        project.getBuildersList().add(new TestBuilder() {
            @Override
            public boolean perform(AbstractBuild<?, ?> build, Launcher launcher, BuildListener listener)
                    throws InterruptedException, java.io.IOException {
                build.getWorkspace().child("report.xml").write(xml, StandardCharsets.UTF_8.name());
                return true;
            }
        });
        project.getPublishersList().add(new ArtifactArchiver("*.xml", "", true));
        project.getPublishersList().add(new SummaryReportPublisher("*.xml", shownOnProjectPage));
        return j.buildAndAssertSuccess(project);
    }

    /** Build once with the given files, archived and published whatever their names are. */
    private FreeStyleBuild buildWithFiles(String name, String... namesAndContents) throws Exception {
        FreeStyleProject project = j.createFreeStyleProject(name);
        project.getBuildersList().add(new TestBuilder() {
            @Override
            public boolean perform(AbstractBuild<?, ?> build, Launcher launcher, BuildListener listener)
                    throws InterruptedException, java.io.IOException {
                for (int i = 0; i < namesAndContents.length; i += 2) {
                    build.getWorkspace()
                            .child(namesAndContents[i])
                            .write(namesAndContents[i + 1], StandardCharsets.UTF_8.name());
                }
                return true;
            }
        });
        project.getPublishersList().add(new ArtifactArchiver("*", "", true));
        project.getPublishersList().add(new SummaryReportPublisher("*", true));
        return j.buildAndAssertSuccess(project);
    }

    @Test
    void installedPluginsPageShowsSummaryReportDescription() throws Exception {
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            wc.getOptions().setJavaScriptEnabled(false);
            HtmlPage page = wc.goTo("manage/pluginManager/installed");
            DomElement row = page.querySelector("tr[data-plugin-id='summary_report']");
            assertNotNull(row, "Summary Display should appear in the installed plugins list");
            String text = row.asNormalizedText();
            assertTrue(text.contains("Shows a custom summary"), text);
        }
    }

    @Test
    void reportIsParsedAndStored() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "simple",
                "<section name=\"Session1\"><field name=\"Field1\" value=\"Field1 succeeded\"/></section>",
                true);

        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertNotNull(action);
        assertSame(build, action.getBuild());
        assertTrue(action.getFileError().isEmpty());

        List<Section> sections = action.getReport().getSection();
        assertEquals(1, sections.size());
        assertEquals("Session1", sections.get(0).getSectionName());

        Field field = (Field) sections.get(0).getObjectList().get(0);
        assertEquals("Field1", field.getFieldName());
        assertEquals("Field1 succeeded", field.getFieldValue());

        // The action persists its report data without serializing the build reference.
        Path buildFile = build.getRootDir().toPath().resolve("build.xml");
        String buildXml = Files.readString(buildFile);
        String actionTag = "<hudson.plugins.summary__report.SummaryReportBuildAction>";
        String actionEndTag = "</hudson.plugins.summary__report.SummaryReportBuildAction>";
        int actionStart = buildXml.indexOf(actionTag);
        int actionEnd = buildXml.indexOf(actionEndTag, actionStart);
        assertTrue(actionStart >= 0 && actionEnd > actionStart, "Persisted action not found");
        String actionXml = buildXml.substring(actionStart, actionEnd);
        assertFalse(actionXml.contains("<build"), "Build reference must not be serialized");

        // Simulate build.xml written by the previous plugin version.
        String legacyActionXml = actionTag
                + "\n    <result>legacy</result>"
                + "\n    <build class=\"build\" reference=\"../../..\"/>\n"
                + actionXml.substring(actionTag.length());

        String legacyBuildXml = buildXml.replace(actionXml + actionEndTag, legacyActionXml + actionEndTag);
        assertTrue(legacyBuildXml.contains("<build class=\"build\" reference=\"../../..\"/>"));

        Files.writeString(buildFile, legacyBuildXml);

        // Reload the persisted action, then exercise the RunAction2 load callback.
        // Clear the in-memory reference to verify that the legacy XML does not restore it.
        java.lang.reflect.Field buildField = SummaryReportBuildAction.class.getDeclaredField("build");
        buildField.setAccessible(true);
        buildField.set(action, null);
        build.reload();

        SummaryReportBuildAction reloadedAction = build.getAction(SummaryReportBuildAction.class);
        assertNotNull(reloadedAction);
        assertSame(build, reloadedAction.getBuild());
        build.save();
        assertTrue(Files.readString(buildFile).contains("<result>legacy</result>"));

        assertEquals("Session1", reloadedAction.getReport().getSection().get(0).getSectionName());
    }

    @Test
    void reportIsNotStoredInBuildXml() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "small-build-xml", "<section name=\"Session1\"><field name=\"Field1\" value=\"v\"/></section>", true);

        String buildXml = Files.readString(build.getRootDir().toPath().resolve("build.xml"));
        assertTrue(buildXml.contains("<string>report.xml</string>"), buildXml);
        assertFalse(buildXml.contains("Session1"), buildXml);
        assertFalse(buildXml.contains("hudson.plugins.summary__report.report"), buildXml);

        reloadFromDisk(build);
        assertEquals(List.of("Session1"), sectionNames(build));
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertSame(action.getReport(), action.getReport(), "the report of a completed build is kept in memory");
    }

    @Test
    void completedBuildWithABrokenReportIsKeptInMemory() throws Exception {
        FreeStyleBuild build =
                buildWithFiles("broken", "a.xml", "<section name=\"First\"/>", "b.xml", "<section name=\"broken\">");
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);

        assertEquals(1, action.getContents().getErrors().size());
        assertSame(action.getContents(), action.getContents());

        Files.writeString(build.getArtifactsDir().toPath().resolve("c.xml"), "<section name=\"Third\"/>");
        action.addFiles(List.of("c.xml"));
        assertEquals(List.of("First", "Third"), sectionNames(build));
    }

    @Test
    void unreadableReportIsReadAgain() throws Exception {
        FreeStyleBuild build = buildWithReport("unreadable", "<section name=\"Session1\"/>", true);
        reloadFromDisk(build);
        Path report = build.getArtifactsDir().toPath().resolve("report.xml");
        assumeTrue(report.toFile().setReadable(false) && !Files.isReadable(report), "needs file permissions");
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertEquals(1, action.getFileError().size());

        assertTrue(report.toFile().setReadable(true));
        assertEquals(List.of("Session1"), sectionNames(build));
        assertTrue(action.getFileError().isEmpty());
    }

    @Test
    void reportStoredByAnOlderVersionIsStillShown() throws Exception {
        FreeStyleBuild build = buildWithReport("older", "<section name=\"New\"/>", true);
        Path buildFile = build.getRootDir().toPath().resolve("build.xml");
        String storedReport = """
                <report>
                      <reportSection>
                        <hudson.plugins.summary__report.report.Section>
                          <sectionName>Old</sectionName>
                          <objectList/>
                          <fileName>report.xml</fileName>
                        </hudson.plugins.summary__report.report.Section>
                      </reportSection>
                    </report>
                    <fileErrors""";
        Files.writeString(buildFile, Files.readString(buildFile).replaceFirst("<fileErrors", storedReport));
        Files.delete(build.getArtifactsDir().toPath().resolve("report.xml"));
        reloadFromDisk(build);

        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertEquals(List.of("Old"), sectionNames(build));
        assertTrue(action.getFileError().isEmpty());

        // A Pipeline build that continues after the upgrade can still publish more files
        Files.writeString(build.getArtifactsDir().toPath().resolve("later.xml"), "<section name=\"Later\"/>");
        action.addFiles(List.of("later.xml"));
        assertEquals(List.of("Old", "Later"), sectionNames(build));
        build.save();
        reloadFromDisk(build);
        assertEquals(List.of("Old", "Later"), sectionNames(build));
    }

    @Test
    void deltaComparesWithAReportStoredByAnOlderVersion() throws Exception {
        FreeStyleBuild older = buildWithReport(
                "olderDelta",
                "<section name=\"Tests\"><field name=\"Passed\" value=\"12\" delta=\"true\"/></section>",
                true);
        Path buildFile = older.getRootDir().toPath().resolve("build.xml");
        String storedReport = """
                <report>
                      <reportSection>
                        <hudson.plugins.summary__report.report.Section>
                          <sectionName>Tests</sectionName>
                          <objectList>
                            <hudson.plugins.summary__report.report.Field>
                              <status>field</status>
                              <fieldName>Passed</fieldName>
                              <fieldValue>10</fieldValue>
                            </hudson.plugins.summary__report.report.Field>
                          </objectList>
                          <fileName>report.xml</fileName>
                        </hudson.plugins.summary__report.report.Section>
                      </reportSection>
                    </report>
                    <fileErrors""";
        Files.writeString(buildFile, Files.readString(buildFile).replaceFirst("<fileErrors", storedReport));
        Files.delete(older.getArtifactsDir().toPath().resolve("report.xml"));
        reloadFromDisk(older);

        // the first build after the upgrade is compared with the report kept in build.xml
        FreeStyleBuild build = j.buildAndAssertSuccess(older.getProject());
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            String text = wc.getPage(build).asNormalizedText();
            assertTrue(text.contains("Passed: 12 (+2)"), text);
        }
    }

    @Test
    void runningBuildShowsTheFileThatWasArchivedLast() throws Exception {
        FreeStyleProject project = j.createFreeStyleProject("running");
        List<String> shown = new ArrayList<>();
        project.getBuildersList().add(new TestBuilder() {
            @Override
            public boolean perform(AbstractBuild<?, ?> build, Launcher launcher, BuildListener listener)
                    throws java.io.IOException {
                Path report = Files.createDirectories(build.getArtifactsDir().toPath())
                        .resolve("report.xml");
                Files.writeString(report, "<section name=\"Broken\">");
                SummaryReportBuildAction action =
                        new SummaryReportBuildAction(build, new ArrayList<>(List.of("report.xml")));
                shown.add(action.getFileError().get(0).getFileName());
                Files.writeString(report, "<section name=\"First\"/>");
                assertTrue(action.getFileError().isEmpty());
                shown.add(action.getReport().getSection().get(0).getSectionName());
                Files.writeString(report, "<section name=\"Second\"/>");
                shown.add(action.getReport().getSection().get(0).getSectionName());
                return true;
            }
        });
        j.buildAndAssertSuccess(project);

        assertEquals(List.of("report.xml", "First", "Second"), shown);
    }

    @Test
    void deletedReportIsNamedOnTheBuildAndJobPages() throws Exception {
        // the page shows this name unchanged only if it is escaped
        String file = "a&amp;.xml";
        FreeStyleBuild build =
                buildWithFiles("deleted", file, "<section name=\"First\"/>", "b.xml", "<section name=\"Second\"/>");
        assertEquals(List.of("First", "Second"), sectionNames(build));
        Files.delete(build.getArtifactsDir().toPath().resolve(file));

        assertEquals(List.of("Second"), sectionNames(build));
        assertEquals(
                List.of(file),
                build.getAction(SummaryReportBuildAction.class).getContents().getMissingFiles());
        String message = "Missing Report: " + file + " is no longer in the archived artifacts";
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            for (HtmlPage page : List.of(wc.getPage(build), wc.getPage(build.getProject()))) {
                String text = page.asNormalizedText();
                assertTrue(text.contains(message), text);
                assertFalse(text.contains("Parsing File Error"), text);
                assertTrue(text.contains("Second"), text);
            }
        }

        Files.writeString(build.getArtifactsDir().toPath().resolve(file), "<section name=\"Restored\"/>");
        assertEquals(List.of("Restored", "Second"), sectionNames(build));
    }

    @Test
    void legacyFileErrorsSurviveReloadAndLinkToTheArchivedReport() throws Exception {
        FreeStyleBuild build = buildWithReport("legacy-errors", "<section name=\"broken\">", true);
        Path buildFile = build.getRootDir().toPath().resolve("build.xml");
        String legacy = """
                <report>
                  <reportSection/>
                </report>
                <fileError>
                  <list>
                    <string>#FF0000</string>
                    <string>Parsing File Error</string>
                    <string>#000000</string>
                    <string>1/artifact/report.xml</string>
                    <string>artifact/report.xml</string>
                    <string>Cause : legacy failure</string>
                  </list>
                  <list>
                    <string>#FF0000</string>
                    <string>Parsing File Error</string>
                    <string>#000000</string>
                    <string>1\\artifact\\dir\\report.xml</string>
                    <string>artifact\\dir\\report.xml</string>
                    <string>Windows failure</string>
                  </list>
                  <list>
                    <string>#FF0000</string>
                    <string>Parsing File Error</string>
                    <string>#000000</string>
                    <string>1/unknown</string>
                    <string>unknown</string>
                    <string>Unlinked failure</string>
                  </list>
                </fileError>""";
        Files.writeString(
                buildFile, Files.readString(buildFile).replaceFirst("<fileErrors/>", Matcher.quoteReplacement(legacy)));
        reloadFromDisk(build);
        assertEquals(
                3,
                build.getAction(SummaryReportBuildAction.class).getFileError().size());
        var error =
                build.getAction(SummaryReportBuildAction.class).getFileError().get(0);
        assertEquals("report.xml", error.getFileName());
        assertEquals("Cause : legacy failure", error.getMessage());

        build.save();
        assertFalse(Files.readString(buildFile).contains("<fileError>"));
        reloadFromDisk(build);
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage buildPage = wc.getPage(build);
            HtmlPage jobPage = wc.getPage(build.getParent());
            assertEquals(
                    "artifact/report.xml",
                    buildPage.getAnchorByText("Cause : legacy failure").getHrefAttribute());
            assertEquals(
                    "1/artifact/report.xml",
                    jobPage.getAnchorByText("Cause : legacy failure").getHrefAttribute());
            assertEquals(
                    "artifact/dir/report.xml",
                    buildPage.getAnchorByText("Windows failure").getHrefAttribute());
            assertEquals(
                    "1/artifact/dir/report.xml",
                    jobPage.getAnchorByText("Windows failure").getHrefAttribute());
            for (HtmlPage page : List.of(buildPage, jobPage)) {
                assertTrue(page.asNormalizedText().contains("Unlinked failure"));
                assertTrue(page.getByXPath("//a[normalize-space(.)='Unlinked failure']")
                        .isEmpty());
            }
        }
    }

    @Test
    void invalidReportIsShownAsError() throws Exception {
        FreeStyleBuild build = buildWithReport("broken", "<section name=\"x\">", true);
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertEquals(1, action.getFileError().size());
        assertEquals("artifact/report.xml", action.getFileError().get(0).resolveHref(null));

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            String text = wc.getPage(build).asNormalizedText();
            assertTrue(text.contains("Parsing File Error"), text);
        }
    }

    @Test
    void reportWithDoctypeIsShownAsErrorAndLeaksNothing() throws Exception {
        String marker = "XXE-MARKER-7f3a9c";
        Path secret = Files.createTempFile("summary-report-secret", ".txt");
        try {
            Files.writeString(secret, marker, StandardCharsets.UTF_8);
            FreeStyleBuild build = buildWithReport(
                    "xxe",
                    "<?xml version=\"1.0\"?>\n<!DOCTYPE section [<!ENTITY xxe SYSTEM \"" + secret.toUri() + "\">]>\n"
                            + "<section name=\"s\"><field name=\"f\" value=\"v\">&xxe;</field>"
                            + "<table><tr><td>&xxe;</td></tr></table></section>",
                    true);

            for (int pass = 0; pass < 2; pass++) {
                SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
                assertNotNull(action);
                assertTrue(action.getReport().getSection().isEmpty());
                assertEquals(1, action.getFileError().size());
                assertEquals("report.xml", action.getFileError().get(0).getFileName());
                assertEquals("artifact/report.xml", action.getFileError().get(0).resolveHref(null));
                String cause = action.getFileError().get(0).getMessage();
                assertTrue(cause.contains("DOCTYPE"), cause);
                assertFalse(cause.contains(marker), cause);

                try (JenkinsRule.WebClient wc = j.createWebClient()) {
                    HtmlPage buildPage = wc.getPage(build);
                    String text = buildPage.asNormalizedText();
                    assertTrue(text.contains("Parsing File Error"), text);
                    assertFalse(buildPage.getWebResponse().getContentAsString().contains(marker));
                    HtmlPage projectPage = wc.getPage(build.getParent());
                    assertFalse(
                            projectPage.getWebResponse().getContentAsString().contains(marker));
                }
                String stored = Files.readString(new File(build.getRootDir(), "build.xml").toPath());
                assertFalse(stored.contains(marker), "the marker was stored in build.xml");

                // the second pass checks the build as reloaded from disk (build.xml)
                reloadFromDisk(build);
            }
        } finally {
            Files.deleteIfExists(secret);
        }
    }

    private static final String SIMPLE_JSON = "{\"section\":{\"name\":\"JsonSection\",\"content\":["
            + "{\"type\":\"field\",\"name\":\"Field1\",\"value\":\"Field1 succeeded\"}]}}";

    private static final String SIMPLE_XML = "<section name=\"XmlSection\"><field name=\"f\" value=\"v\"/></section>";

    private static final String SIMPLE_YAML = "section:\n  name: YamlSection\n  content:\n"
            + "    - type: field\n      name: Field1\n      value: Field1 succeeded\n";

    @Test
    void jsonReportIsParsedRenderedAndStored() throws Exception {
        FreeStyleBuild build = buildWithFiles("json", "report.json", SIMPLE_JSON);

        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertNotNull(action);
        assertTrue(action.getFileError().isEmpty(), action.getFileError().toString());
        List<Section> sections = action.getReport().getSection();
        assertEquals(1, sections.size());
        assertEquals("JsonSection", sections.get(0).getSectionName());
        assertEquals("report.json", sections.get(0).getFileName());
        Field field = (Field) sections.get(0).getObjectList().get(0);
        assertEquals("Field1", field.getFieldName());
        assertEquals("Field1 succeeded", field.getFieldValue());

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            String text = wc.getPage(build).asNormalizedText();
            assertTrue(text.contains("JsonSection"), text);
            assertTrue(text.contains("Field1 succeeded"), text);
            assertFalse(text.contains("Parsing File Error"), text);
        }

        // the report survives a reload from disk (build.xml)
        reloadFromDisk(build);
        assertEquals(
                "JsonSection",
                build.getAction(SummaryReportBuildAction.class)
                        .getReport()
                        .getSection()
                        .get(0)
                        .getSectionName());
    }

    @Test
    void invalidJsonReportIsShownAsError() throws Exception {
        // well-formed JSON, but not a report: only the JSON reader refuses an unknown key
        FreeStyleBuild build = buildWithFiles("brokenjson", "report.json", "{\"section\":{\"colour\":\"red\"}}");
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertTrue(action.getReport().getSection().isEmpty());
        assertEquals(1, action.getFileError().size());
        assertEquals("1/artifact/report.json", action.getFileError().get(0).resolveHref("1/"));
        assertEquals("artifact/report.json", action.getFileError().get(0).resolveHref(null));
        String cause = action.getFileError().get(0).getMessage();
        assertTrue(cause.startsWith("Cause : section: unknown key \"colour\"."), cause);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(build);
            String text = page.asNormalizedText();
            assertTrue(text.contains("Parsing File Error"), text);
            assertTrue(text.contains("unknown key \"colour\""), text);
            assertNotNull(page.getAnchorByHref("artifact/report.json"));
        }
    }

    @Test
    void upperCaseJsonExtensionIsReadAsJson() throws Exception {
        FreeStyleBuild build = buildWithFiles("uppercase", "REPORT.JSON", SIMPLE_JSON);
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertTrue(action.getFileError().isEmpty(), action.getFileError().toString());
        assertEquals(1, action.getReport().getSection().size());
        assertEquals("JsonSection", action.getReport().getSection().get(0).getSectionName());
    }

    @Test
    void otherExtensionsAreStillReadAsXml() throws Exception {
        // XML is read whatever the file is called; JSON only from a file that ends with .json
        FreeStyleBuild build =
                buildWithFiles("otherext", "report.txt", SIMPLE_XML, "noext", SIMPLE_XML, "report.json5", SIMPLE_JSON);
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);

        List<Section> sections = action.getReport().getSection();
        assertEquals(2, sections.size());
        assertEquals("noext", sections.get(0).getFileName());
        assertEquals("XmlSection", sections.get(0).getSectionName());
        assertEquals("report.txt", sections.get(1).getFileName());
        assertEquals("XmlSection", sections.get(1).getSectionName());

        assertEquals(1, action.getFileError().size());
        assertEquals("artifact/report.json5", action.getFileError().get(0).resolveHref(null));
        String cause = action.getFileError().get(0).getMessage();
        assertTrue(cause.startsWith("Cause : line 1, column 1: "), cause);
    }

    @Test
    void yamlReportIsParsedRenderedAndStored() throws Exception {
        FreeStyleBuild build = buildWithFiles("yaml", "report.yaml", SIMPLE_YAML);

        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertNotNull(action);
        assertTrue(action.getFileError().isEmpty(), action.getFileError().toString());
        List<Section> sections = action.getReport().getSection();
        assertEquals(1, sections.size());
        assertEquals("YamlSection", sections.get(0).getSectionName());
        assertEquals("report.yaml", sections.get(0).getFileName());
        Field field = (Field) sections.get(0).getObjectList().get(0);
        assertEquals("Field1", field.getFieldName());
        assertEquals("Field1 succeeded", field.getFieldValue());

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            String text = wc.getPage(build).asNormalizedText();
            assertTrue(text.contains("YamlSection"), text);
            assertTrue(text.contains("Field1 succeeded"), text);
            assertFalse(text.contains("Parsing File Error"), text);
        }

        // the report survives a reload from disk (build.xml)
        reloadFromDisk(build);
        assertEquals(
                "YamlSection",
                build.getAction(SummaryReportBuildAction.class)
                        .getReport()
                        .getSection()
                        .get(0)
                        .getSectionName());
    }

    @Test
    void invalidYamlReportIsShownAsError() throws Exception {
        // well-formed YAML, but not a report: only the YAML reader refuses an unknown key
        FreeStyleBuild build = buildWithFiles("brokenyaml", "report.yml", "section:\n  colour: red\n");
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertTrue(action.getReport().getSection().isEmpty());
        assertEquals(1, action.getFileError().size());
        assertEquals("1/artifact/report.yml", action.getFileError().get(0).resolveHref("1/"));
        assertEquals("artifact/report.yml", action.getFileError().get(0).resolveHref(null));
        String cause = action.getFileError().get(0).getMessage();
        assertTrue(cause.startsWith("Cause : section: unknown key \"colour\"."), cause);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(build);
            String text = page.asNormalizedText();
            assertTrue(text.contains("Parsing File Error"), text);
            assertTrue(text.contains("unknown key \"colour\""), text);
            assertNotNull(page.getAnchorByHref("artifact/report.yml"));
        }
    }

    @Test
    void ymlAndYamlExtensionsInAnyCaseAreReadAsYaml() throws Exception {
        // the last two are YAML in a file that is not called .yml or .yaml: they are read as XML, as before
        FreeStyleBuild build = buildWithFiles(
                "yamlnames",
                "a.yml",
                SIMPLE_YAML,
                "b.yaml",
                SIMPLE_YAML,
                "C.YML",
                SIMPLE_YAML,
                "D.Yaml",
                SIMPLE_YAML,
                "e.yaml5",
                SIMPLE_YAML,
                "f.yml.txt",
                SIMPLE_YAML);
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);

        List<Section> sections = action.getReport().getSection();
        assertEquals(4, sections.size(), action.getFileError().toString());
        List<String> names = new ArrayList<>();
        for (Section section : sections) {
            assertEquals("YamlSection", section.getSectionName());
            names.add(section.getFileName());
        }
        // files are read in the order of their names, capitals first
        assertEquals(List.of("C.YML", "D.Yaml", "a.yml", "b.yaml"), names);

        assertEquals(2, action.getFileError().size());
        assertEquals("artifact/e.yaml5", action.getFileError().get(0).resolveHref(null));
        assertTrue(action.getFileError().get(0).getMessage().startsWith("Cause : line 1, column 1: "));
        assertEquals("artifact/f.yml.txt", action.getFileError().get(1).resolveHref(null));
        assertTrue(action.getFileError().get(1).getMessage().startsWith("Cause : line 1, column 1: "));
    }

    @Test
    void xmlAndJsonReportsInOneBuildGiveTwoSections() throws Exception {
        FreeStyleBuild build = buildWithFiles("both", "report.xml", SIMPLE_XML, "report.json", SIMPLE_JSON);
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertTrue(action.getFileError().isEmpty(), action.getFileError().toString());

        // files are read in the order of their names
        List<Section> sections = action.getReport().getSection();
        assertEquals(2, sections.size());
        assertEquals("report.json", sections.get(0).getFileName());
        assertEquals("JsonSection", sections.get(0).getSectionName());
        assertEquals("report.xml", sections.get(1).getFileName());
        assertEquals("XmlSection", sections.get(1).getSectionName());

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            String text = wc.getPage(build).asNormalizedText();
            assertTrue(text.contains("JsonSection"), text);
            assertTrue(text.contains("XmlSection"), text);
        }
    }

    private static final String MALICIOUS_REPORT = "<section name=\"&lt;img src=x onerror=alert(1)&gt;\""
            + " fontcolor=\"red;background:url(https://evil.example/s)\">"
            + "<field name=\"f\" value=\"click\" href=\"javascript:alert('field')\""
            + " titlecolor=\"red\" detailcolor=\"blue&quot; onmouseover=&quot;alert(1)\"/>"
            + "<field name=\"rel\" value=\"relative\" href=\"artifact/report.xml\"/>"
            + "<table sorttable=\"yes\">"
            + "<tr><td value=\"h1\"/><td value=\"h2\"/></tr>"
            + "<tr><td value=\"cell\" href=\" JaVaScRiPt:alert('td')\" bgcolor=\"#ff0000\""
            + " fontcolor=\"expression(alert(1))\" width=\"100;position:fixed\" align=\"left\"/>"
            + "<td value=\"ok\" href=\"https://www.jenkins.io/\"/></tr>"
            + "</table>"
            + "<accordion name=\"acc\"><field name=\"af\" value=\"accordion link\" href=\"data:text/html,x\"/></accordion>"
            + "<tabs><tab name=\"&lt;script&gt;alert(1)&lt;/script&gt;\">"
            + "<field name=\"tf\" value=\"tab link\" href=\"vbscript:x\"/></tab></tabs>"
            + "</section>";

    private static void assertNoUnsafeMarkup(HtmlPage page) {
        for (HtmlAnchor anchor : page.getAnchors()) {
            String href = anchor.getHrefAttribute().trim().toLowerCase(java.util.Locale.ROOT);
            assertFalse(
                    href.startsWith("javascript:") || href.startsWith("data:") || href.startsWith("vbscript:"),
                    "unsafe link rendered: " + href);
        }
        for (DomElement element : page.getDocumentElement().getElementsByTagName("*")) {
            String style = element.getAttribute("style");
            assertFalse(style.contains("evil.example"), style);
            assertFalse(style.contains("expression("), style);
            assertFalse(style.contains("position:fixed"), style);
            assertFalse(element.hasAttribute("onmouseover"), element.asXml());
            assertFalse(element.hasAttribute("onerror"), element.asXml());
        }
        String xml = page.asXml();
        assertFalse(xml.contains("<script>alert(1)</script>"), "tab name rendered as markup");
    }

    @Test
    void maliciousReportIsRenderedSafely() throws Exception {
        // a single quote would break out of a JavaScript string (SECURITY-3750); '"' is not allowed in
        // job names on Windows, because jobs are stored in directories named after them
        FreeStyleBuild build = buildWithReport("x'ss job", MALICIOUS_REPORT, true);
        assertTrue(
                build.getAction(SummaryReportBuildAction.class).getFileError().isEmpty());

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            // fails on any JavaScript error, so this also checks summary_report.js
            HtmlPage buildPage = wc.getPage(build);
            assertTrue(buildPage.asNormalizedText().contains("<img src=x onerror=alert(1)>"));
            assertNoUnsafeMarkup(buildPage);
            assertNotNull(buildPage.getAnchorByHref("artifact/report.xml"));
            assertNotNull(buildPage.getAnchorByHref("https://www.jenkins.io/"));

            HtmlPage projectPage = wc.getPage(build.getParent());
            assertTrue(projectPage.asNormalizedText().contains("Result of build #1"));
            assertNoUnsafeMarkup(projectPage);
            // relative links on the project page point into the build
            assertNotNull(projectPage.getAnchorByHref("1/artifact/report.xml"));
            assertNotNull(projectPage.getAnchorByHref("https://www.jenkins.io/"));
        }
    }

    @Test
    void cardIsRenderedOnBuildAndProjectPages() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "card",
                "<section name=\"CardSection\">"
                        + "<card title=\"Test Card\">"
                        + "<field name=\"Card Field\" value=\"Card Content\"/>"
                        + "</card>"
                        + "</section>",
                true);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            wc.getOptions().setJavaScriptEnabled(false);
            HtmlPage buildPage = wc.getPage(build);
            assertTrue(buildPage.asNormalizedText().contains("Test Card"));
            assertTrue(buildPage.asNormalizedText().contains("Card Content"));

            HtmlPage projectPage = wc.getPage(build.getParent());
            assertTrue(projectPage.asNormalizedText().contains("Test Card"));
            assertTrue(projectPage.asNormalizedText().contains("Card Content"));
        }
    }

    /** The same content as {@link #MALICIOUS_REPORT}, with a link to report.json. */
    private static final String MALICIOUS_JSON_REPORT = """
            {
              "section": {
                "name": "<img src=x onerror=alert(1)>",
                "fontcolor": "red;background:url(https://evil.example/s)",
                "content": [
                  {
                    "type": "field",
                    "name": "f",
                    "value": "click",
                    "href": "javascript:alert('field')",
                    "titlecolor": "red",
                    "detailcolor": "blue\\" onmouseover=\\"alert(1)"
                  },
                  { "type": "field", "name": "rel", "value": "relative", "href": "artifact/report.json" },
                  {
                    "type": "table",
                    "sorttable": "yes",
                    "rows": [
                      [ { "value": "h1" }, { "value": "h2" } ],
                      [
                        {
                          "value": "cell",
                          "href": " JaVaScRiPt:alert('td')",
                          "bgcolor": "#ff0000",
                          "fontcolor": "expression(alert(1))",
                          "width": "100;position:fixed",
                          "align": "left"
                        },
                        { "value": "ok", "href": "https://www.jenkins.io/" }
                      ]
                    ]
                  },
                  {
                    "type": "accordion",
                    "name": "acc",
                    "content": [
                      { "type": "field", "name": "af", "value": "accordion link", "href": "data:text/html,x" }
                    ]
                  },
                  {
                    "type": "tabs",
                    "tabs": [
                      {
                        "name": "<script>alert(1)</script>",
                        "content": [ { "type": "field", "name": "tf", "value": "tab link", "href": "vbscript:x" } ]
                      }
                    ]
                  }
                ]
              }
            }
            """;

    @Test
    void maliciousJsonReportIsRenderedSafely() throws Exception {
        FreeStyleBuild build = buildWithFiles("x'ss json job", "report.json", MALICIOUS_JSON_REPORT);
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertTrue(action.getFileError().isEmpty(), action.getFileError().toString());
        // the values reach the model as they are written; they are made safe when they are rendered
        Section section = action.getReport().getSection().get(0);
        assertEquals("<img src=x onerror=alert(1)>", section.getSectionName());
        assertEquals(
                "blue\" onmouseover=\"alert(1)",
                ((Field) section.getObjectList().get(0)).getDetailColor());

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            // fails on any JavaScript error, so this also checks summary_report.js
            HtmlPage buildPage = wc.getPage(build);
            assertTrue(buildPage.asNormalizedText().contains("<img src=x onerror=alert(1)>"));
            assertNoUnsafeMarkup(buildPage);
            assertNotNull(buildPage.getAnchorByHref("artifact/report.json"));
            assertNotNull(buildPage.getAnchorByHref("https://www.jenkins.io/"));

            HtmlPage projectPage = wc.getPage(build.getParent());
            assertTrue(projectPage.asNormalizedText().contains("Result of build #1"));
            assertNoUnsafeMarkup(projectPage);
            assertNotNull(projectPage.getAnchorByHref("1/artifact/report.json"));
            assertNotNull(projectPage.getAnchorByHref("https://www.jenkins.io/"));
        }
    }

    @Test
    void tableHeaderDoesNotEnableSorting() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "header",
                "<section name=\"s\"><table header=\"true\">"
                        + "<tr><td value=\"Module\"/></tr>"
                        + "<tr><td value=\"core\"/></tr>"
                        + "</table></section>",
                true);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(build);
            String table = "//table[@class='summary_report_table']";

            List<DomElement> headers = page.getByXPath(table + "/thead/tr/th");
            assertEquals(1, headers.size());
            assertEquals("Module", headers.get(0).asNormalizedText().trim());

            List<DomElement> cells = page.getByXPath(table + "/tbody/tr/td");
            assertEquals(1, cells.size());
            assertEquals("core", cells.get(0).asNormalizedText().trim());

            assertTrue(page.getByXPath(table + "//a[@class='sortheader']").isEmpty());
        }
    }

    @Test
    void sortableTableHeadersAreClickable() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "sortable",
                "<section name=\"s\"><table sorttable=\"yes\">"
                        + "<tr><td value=\"Module\"/><td value=\"Tests\"/></tr>"
                        + "<tr><td value=\"core\"/><td value=\"412\"/></tr>"
                        + "<tr><td value=\"api\"/><td value=\"137\"/></tr>"
                        + "<tr><td value=\"ui\"/><td value=\"58\"/></tr>"
                        + "</table></section>",
                true);
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(build);
            List<HtmlAnchor> headers =
                    page.getByXPath("//table[contains(@class,'sortable')]//thead//a[@class='sortheader']");
            assertEquals(2, headers.size());
            // Jenkins core wraps the header content in its own link: the caption must end up inside it
            assertEquals("Module", headers.get(0).asNormalizedText().trim());
            headers.get(0).click();
            wc.waitForBackgroundJavaScript(1000);
            List<?> firstColumn = page.getByXPath("//table[contains(@class,'sortable')]/tbody/tr/td[1]");
            StringBuilder order = new StringBuilder();
            for (Object cell : firstColumn) {
                order.append(((DomElement) cell).asNormalizedText().trim()).append(',');
            }
            // first click sorts descending in Jenkins core
            assertEquals("ui,core,api,", order.toString());
        }
    }

    @Test
    void statusShowsTheCoreStatusIcon() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "status",
                "<section name=\"s\">"
                        + "<field name=\"Build\" value=\"PASSED\" status=\"success\"/>"
                        + "<field name=\"Deploy\" value=\"FAILED\" status=\"FAILURE\" detailcolor=\"#123456\"/>"
                        + "<field name=\"Other\" value=\"done\" status=\"passed\"/>"
                        + "<field name=\"Docs\" status=\"NOT_BUILT\"/>"
                        + "<table sorttable=\"yes\"><tr><td value=\"Module\"/><td value=\"Result\"/></tr>"
                        + "<tr><td value=\"UNSTABLE\" status=\"unstable\"/><td status=\"aborted\"/></tr>"
                        + "<tr><td value=\"ui\"/><td value=\"412\" status=\"failure\"/></tr></table>"
                        + "</section>",
                true);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(build);
            // the test war keeps the symbols under WEB-INF/classes, so core draws its placeholder icon; the
            // tooltip is the description of the core status, so it tells which status was chosen
            List<String> statuses = List.of("Success", "Failed", "Not built", "Unstable", "Aborted", "Failed");
            assertEquals(statuses, statusTooltips(page));
            assertEquals(statuses, statusTooltips(wc.getPage(build.getParent())));
            // screen readers get every status from the label, also next to a value
            List<String> labels = new ArrayList<>();
            for (Object icon : page.getByXPath("//span[@role='img'][.//*[contains(@class,'summary_report_status')]]")) {
                labels.add(((DomElement) icon).getAttribute("aria-label"));
            }
            assertEquals(statuses, labels);

            List<DomElement> values = page.getByXPath("//div[@class='summary_report_field']/span[2]");
            assertEquals(4, values.size());
            // the status does not change the color of the value
            assertEquals("color:;", values.get(0).getAttribute("style"));
            assertEquals("color:#123456;", values.get(1).getAttribute("style"));
            // a value shows the status in words, so the icon adds no hidden text to it
            assertEquals("PASSED", values.get(0).asNormalizedText().trim());
            assertEquals("FAILED", values.get(1).asNormalizedText().trim());
            // a status alone is read out
            assertEquals("Not built", values.get(3).asNormalizedText().trim());

            List<DomElement> cells = page.getByXPath("//table[contains(@class,'summary_report_table')]/tbody/tr/td");
            assertEquals(4, cells.size());
            assertEquals("UNSTABLE", cells.get(0).asNormalizedText().trim());
            assertEquals(
                    "color:; font-weight:;",
                    ((DomElement) cells.get(0).getFirstByXPath("span[@style]")).getAttribute("style"));
            assertEquals("Aborted", cells.get(1).asNormalizedText().trim());
            // the label is not text, so the value alone is copied and sorted
            assertEquals("412", cells.get(3).asNormalizedText().trim());
            // the icon comes before the value
            for (DomElement holder :
                    List.of(values.get(0), values.get(1), values.get(3), cells.get(0), cells.get(1), cells.get(3))) {
                assertEquals("img", holder.getFirstElementChild().getAttribute("role"));
            }
        }
    }

    @Test
    void statusNextToTextAddsNoHiddenText() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "statusText",
                "<section name=\"s\">"
                        + "<field name=\"Log\" status=\"failure\"><![CDATA[3 tests failed]]></field>"
                        + "<table><tr><td status=\"failure\"><![CDATA[3 tests failed]]></td></tr></table>"
                        + "</section>",
                true);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(build);
            // the text says what failed, so the status is only in the label and is not copied with it
            DomElement value = page.getFirstByXPath("//div[@class='summary_report_field']/span[2]");
            assertEquals("", value.asNormalizedText().trim());
            DomElement cell = page.getFirstByXPath("//table[contains(@class,'summary_report_table')]//td");
            assertEquals("3 tests failed", cell.asNormalizedText().trim());
            assertEquals(
                    2,
                    page.getByXPath("//span[@role='img'][@aria-label='Failed']").size());
        }
    }

    @Test
    void statusIconOfACellWithATitleHasNoTooltip() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "statusTitle",
                "<section name=\"s\"><table>"
                        + "<tr><td value=\"FAILED\" status=\"failure\" title=\"3 tests failed\"/></tr>"
                        + "</table></section>",
                true);

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(build);
            // the cell shows its own title, so a second tooltip on the icon would show over it
            assertEquals(List.of(""), statusTooltips(page));
            assertEquals(1, page.getByXPath("//td[@title='3 tests failed']").size());
            // screen readers still get the status
            assertEquals(
                    1,
                    page.getByXPath("//span[@role='img'][@aria-label='Failed']").size());
        }
    }

    /** The tooltips of the status icons of the page, in page order. */
    private static List<String> statusTooltips(HtmlPage page) {
        List<String> tooltips = new ArrayList<>();
        for (Object icon : page.getByXPath("//*[contains(@class,'summary_report_status')]")) {
            tooltips.add(((DomElement) icon).getAttribute("tooltip"));
        }
        return tooltips;
    }

    @Test
    void freestyleReportOptionsRoundTripAndApplyToBuilds() throws Exception {
        FreeStyleProject project = buildWithReport("options", "<section>", true).getParent();
        SummaryReportPublisher publisher = project.getPublishersList().get(SummaryReportPublisher.class);
        publisher.setAllowEmpty(false);
        publisher.setFailOnError(SummaryReportPublisher.ErrorBehavior.unstable);
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(project, "configure");
            List<DomElement> options = page.getByXPath("//select[@name='failOnError']/option");
            assertEquals(
                    List.of("none", "unstable", "failure"),
                    options.stream().map(DomElement::asNormalizedText).toList());
        }
        j.configRoundtrip(project);
        SummaryReportPublisher saved = project.getPublishersList().get(SummaryReportPublisher.class);
        assertFalse(saved.isAllowEmpty());
        assertEquals(SummaryReportPublisher.ErrorBehavior.unstable, saved.getFailOnError());
        j.assertBuildStatus(Result.UNSTABLE, project.scheduleBuild2(0));
    }

    @Test
    void freestyleProjectPageShowsSummaryOnceAndConfigRoundTrips() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "roundtrip", "<section name=\"Freestyle summary\"><field name=\"f\" value=\"v\"/></section>", true);
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            String text = wc.getPage(build.getParent()).asNormalizedText();
            assertEquals(1, text.split("Freestyle summary", -1).length - 1, text);
        }
        FreeStyleProject project = build.getParent();
        SummaryReportPublisher before = project.getPublishersList().get(SummaryReportPublisher.class);
        j.configRoundtrip(project);
        j.assertEqualDataBoundBeans(before, project.getPublishersList().get(SummaryReportPublisher.class));
    }

    @Test
    void stepAndFieldsHaveHelp() throws Exception {
        assertEquals(
                "Publish Summary Reports",
                j.jenkins.getDescriptorByType(SummaryReportDescriptor.class).getDisplayName());
        String helpUrl = "descriptorByName/hudson.plugins.summary_report.SummaryReportPublisher/help";
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            assertTrue(help(wc, helpUrl).contains("archived artifacts"));
            assertTrue(help(wc, helpUrl + "/name").contains("Ant-style patterns"));
            assertTrue(help(wc, helpUrl + "/shownOnProjectPage").contains("always shown on the build page"));
        }
    }

    private static String help(JenkinsRule.WebClient wc, String url) throws Exception {
        return wc.goTo(url).getWebResponse().getContentAsString();
    }

    @Test
    void configPageShowsHelpButtons() throws Exception {
        FreeStyleProject project = j.createFreeStyleProject("help");
        project.getPublishersList().add(new SummaryReportPublisher("*.xml"));
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(project, "configure");
            String html = page.asXml();
            assertTrue(html.contains("SummaryReportPublisher/help/name"), "no help for Files to parse");
            assertTrue(
                    html.contains("SummaryReportPublisher/help/shownOnProjectPage"),
                    "no help for Show on Project Page");
        }
    }

    @Test
    void publisherMessagesUseResourceBundlesAndKeepEnumValues() throws Exception {
        Locale locale = Locale.forLanguageTag("en-XA");
        assertEquals(
                "Localized publisher",
                Messages._SummaryReportDescriptor_DisplayName().toString(locale));
        assertEquals(
                "Localized none",
                Messages._SummaryReportPublisher_ErrorBehavior_None().toString(locale));
        assertEquals(
                "Localized unstable",
                Messages._SummaryReportPublisher_ErrorBehavior_Unstable().toString(locale));
        assertEquals(
                "Localized failure",
                Messages._SummaryReportPublisher_ErrorBehavior_Failure().toString(locale));

        FreeStyleProject project = j.createFreeStyleProject("localized");
        project.getPublishersList().add(new SummaryReportPublisher("*.xml"));
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(project, "configure");
            String text = page.asNormalizedText();
            assertTrue(text.contains("Publish Summary Reports"), text);
            assertTrue(text.contains("Files to parse"), text);
            List<DomElement> options = page.getByXPath("//select[@name='failOnError']/option");
            assertEquals(
                    List.of("none", "unstable", "failure"),
                    options.stream().map(DomElement::asNormalizedText).toList());
            assertEquals(
                    List.of("none", "unstable", "failure"),
                    options.stream().map(option -> option.getAttribute("value")).toList());
        }
    }

    @Test
    void publishingTwiceInOneBuildDoesNotDuplicate() throws Exception {
        FreeStyleBuild build =
                buildWithReport("twice", "<section name=\"Once\"><field name=\"f\" value=\"v\"/></section>", true);
        new SummaryReportPublisher("*.xml", true).perform(build, build.getWorkspace(), null, j.createTaskListener());
        assertEquals(1, build.getActions(SummaryReportBuildAction.class).size());
        assertEquals(
                1,
                build.getAction(SummaryReportBuildAction.class)
                        .getReport()
                        .getSection()
                        .size());
    }

    @Test
    void projectPageLooksBackALimitedNumberOfBuilds() throws Exception {
        FreeStyleBuild first =
                buildWithReport("limit", "<section name=\"Old\"><field name=\"f\" value=\"v\"/></section>", true);
        FreeStyleProject project = first.getParent();
        project.getPublishersList().clear();
        for (int i = 1; i < SummaryReportProjectAction.MAX_BUILDS_TO_INSPECT; i++) {
            j.buildAndAssertSuccess(project);
        }
        // the build with a summary is exactly the last one inspected
        assertEquals(first, SummaryReportProjectAction.findLastFinishedBuild(project));
        j.buildAndAssertSuccess(project);
        // one more build pushes it out of the window
        assertEquals(null, SummaryReportProjectAction.findLastFinishedBuild(project));
    }

    @Test
    void selectedTabAndOpenAccordionAreRemembered() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "state",
                "<section name=\"s\"><tabs>"
                        + "<tab name=\"First\"><field name=\"a\" value=\"1\"/></tab>"
                        + "<tab name=\"Second\"><field name=\"b\" value=\"2\"/></tab>"
                        + "</tabs><accordion name=\"Acc\"><field name=\"c\" value=\"3\"/></accordion></section>",
                true);
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(build);
            List<DomElement> tabs = page.getByXPath("//button[contains(@class,'summary_report_tab')]");
            assertEquals(2, tabs.size());
            assertTrue(tabs.get(0).getAttribute("class").contains("summary_report_tab--active"));
            tabs.get(1).click();
            // HtmlUnit does not implement <summary> clicks; do what a browser does on toggle
            page.executeJavaScript("var d = document.querySelector('details.summary_report_accordion');"
                    + " d.open = true; d.dispatchEvent(new Event('toggle'));");
            wc.waitForBackgroundJavaScript(1000);

            HtmlPage reloaded = wc.getPage(build);
            List<DomElement> tabsAfter = reloaded.getByXPath("//button[contains(@class,'summary_report_tab')]");
            assertTrue(tabsAfter.get(1).getAttribute("class").contains("summary_report_tab--active"));
            List<DomElement> panels = reloaded.getByXPath("//div[contains(@class,'summary_report_tab_panel')]");
            assertTrue(panels.get(0).hasAttribute("hidden"));
            assertFalse(panels.get(1).hasAttribute("hidden"));
            DomElement details = reloaded.getFirstByXPath("//details[contains(@class,'summary_report_accordion')]");
            assertTrue(details.hasAttribute("open"), details.asXml());
        }
    }

    private static final String ACCORDIONS = "//details[contains(@class,'summary_report_accordion')]";

    @Test
    void accordionWithOpenIsRenderedOpen() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "open",
                "<section name=\"s\"><accordion name=\"Shown\" open=\"yes\"><field name=\"a\" value=\"1\"/></accordion>"
                        + "<accordion name=\"Hidden\"><field name=\"b\" value=\"2\"/></accordion></section>",
                true);
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            // the markup as the server sends it, before summary_report.js could change it
            wc.getOptions().setJavaScriptEnabled(false);
            List<DomElement> accordions = wc.getPage(build).getByXPath(ACCORDIONS);
            assertEquals(2, accordions.size());
            assertEquals(
                    "open",
                    accordions.get(0).getAttribute("open"),
                    accordions.get(0).asXml());
            assertFalse(
                    accordions.get(1).hasAttribute("open"), accordions.get(1).asXml());
            assertEquals("accordion:open:report.xml:0", accordions.get(0).getAttribute("data-summary-report-key"));
            assertEquals("accordion:open:report.xml:1", accordions.get(1).getAttribute("data-summary-report-key"));
        }
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            // and with the script, which has nothing saved for them
            List<DomElement> accordions = wc.getPage(build).getByXPath(ACCORDIONS);
            assertEquals(2, accordions.size());
            assertTrue(accordions.get(0).hasAttribute("open"), accordions.get(0).asXml());
            assertFalse(
                    accordions.get(1).hasAttribute("open"), accordions.get(1).asXml());
        }
    }

    @Test
    void closedAccordionThatStartsOpenStaysClosedAfterReload() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "closed",
                "<section name=\"s\"><accordion name=\"Acc\" open=\"yes\"><field name=\"a\" value=\"1\"/></accordion>"
                        + "</section>",
                true);
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(build);
            DomElement details = page.getFirstByXPath(ACCORDIONS);
            assertTrue(details.hasAttribute("open"), details.asXml());
            // HtmlUnit does not implement <summary> clicks; do what a browser does on toggle
            page.executeJavaScript("var d = document.querySelector('details.summary_report_accordion');"
                    + " d.open = false; d.dispatchEvent(new Event('toggle'));");
            wc.waitForBackgroundJavaScript(1000);

            DomElement closed = wc.getPage(build).getFirstByXPath(ACCORDIONS);
            assertFalse(closed.hasAttribute("open"), closed.asXml());

            // opening it again is remembered too
            HtmlPage again = wc.getPage(build);
            again.executeJavaScript("var d = document.querySelector('details.summary_report_accordion');"
                    + " d.open = true; d.dispatchEvent(new Event('toggle'));");
            wc.waitForBackgroundJavaScript(1000);
            DomElement reopened = wc.getPage(build).getFirstByXPath(ACCORDIONS);
            assertTrue(reopened.hasAttribute("open"), reopened.asXml());
        }
    }

    @Test
    void openSavedByAnOlderVersionStillOpensTheAccordion() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "legacy",
                "<section name=\"s\"><accordion name=\"Acc\"><field name=\"a\" value=\"1\"/></accordion></section>",
                true);
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.getPage(build);
            DomElement details = page.getFirstByXPath(ACCORDIONS);
            assertFalse(details.hasAttribute("open"), details.asXml());
            // what the script saved for an open accordion before it knew "closed"
            page.executeJavaScript(
                    "window.localStorage.setItem('jenkins.summary_report:accordion:legacy:report.xml:0', 'open');");

            DomElement opened = wc.getPage(build).getFirstByXPath(ACCORDIONS);
            assertTrue(opened.hasAttribute("open"), opened.asXml());
        }
    }

    @Test
    void rememberedStateIsKeyedByFullJobName() throws Exception {
        org.jvnet.hudson.test.MockFolder folder = j.createFolder("team");
        FreeStyleProject project = folder.createProject(FreeStyleProject.class, "demo");
        project.getBuildersList().add(new TestBuilder() {
            @Override
            public boolean perform(AbstractBuild<?, ?> build, Launcher launcher, BuildListener listener)
                    throws InterruptedException, java.io.IOException {
                build.getWorkspace()
                        .child("r.xml")
                        .write(
                                "<section name=\"s\"><accordion name=\"a\"><field name=\"f\" value=\"v\"/>"
                                        + "</accordion></section>",
                                StandardCharsets.UTF_8.name());
                return true;
            }
        });
        project.getPublishersList().add(new ArtifactArchiver("*.xml", "", true));
        project.getPublishersList().add(new SummaryReportPublisher("*.xml", true));
        FreeStyleBuild build = j.buildAndAssertSuccess(project);
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            DomElement details = wc.getPage(build).getFirstByXPath("//details[@data-summary-report-key]");
            assertEquals("accordion:team/demo:r.xml:0", details.getAttribute("data-summary-report-key"));
        }
    }

    private static String section(String name) {
        return "<section name=\"" + name + "\"><field name=\"f\" value=\"v\"/></section>";
    }

    /**
     * A job with a {@code REPORT} parameter that archives {@code wanted.xml} and {@code other.xml}, and
     * also writes {@code outside.xml} next to (not inside) the archived artifacts.
     */
    private FreeStyleBuild buildWithPattern(String name, String pattern, String parameterValue) throws Exception {
        FreeStyleProject project = j.createFreeStyleProject(name);
        project.addProperty(new ParametersDefinitionProperty(new StringParameterDefinition("REPORT", "other")));
        project.getBuildersList().add(new TestBuilder() {
            @Override
            public boolean perform(AbstractBuild<?, ?> build, Launcher launcher, BuildListener listener)
                    throws InterruptedException, java.io.IOException {
                build.getWorkspace().child("wanted.xml").write(section("Wanted"), StandardCharsets.UTF_8.name());
                build.getWorkspace().child("other.xml").write(section("Other"), StandardCharsets.UTF_8.name());
                Files.writeString(new File(build.getRootDir(), "outside.xml").toPath(), section("Outside"));
                return true;
            }
        });
        project.getPublishersList().add(new ArtifactArchiver("*.xml", "", true));
        project.getPublishersList().add(new SummaryReportPublisher(pattern, true));
        return j.assertBuildStatusSuccess(
                project.scheduleBuild2(0, new ParametersAction(new StringParameterValue("REPORT", parameterValue))));
    }

    /** Reads build.xml again and attaches the action to the build, as Jenkins does when it loads a build. */
    private static void reloadFromDisk(FreeStyleBuild build) throws java.io.IOException {
        build.reload();
        build.getAction(SummaryReportBuildAction.class).onLoad(build);
    }

    private static List<String> sectionNames(FreeStyleBuild build) {
        List<String> names = new ArrayList<>();
        for (Section s :
                build.getAction(SummaryReportBuildAction.class).getReport().getSection()) {
            names.add(s.getSectionName());
        }
        return names;
    }

    @Test
    void parameterInPatternIsExpanded() throws Exception {
        FreeStyleBuild build = buildWithPattern("expand", "${REPORT}.xml", "wanted");
        assertEquals(List.of("Wanted"), sectionNames(build));
        assertTrue(
                build.getAction(SummaryReportBuildAction.class).getFileError().isEmpty());
        // the configuration keeps the pattern as it was entered
        assertEquals(
                "${REPORT}.xml",
                build.getParent()
                        .getPublishersList()
                        .get(SummaryReportPublisher.class)
                        .getName());
    }

    @Test
    void patternWithoutVariablesIsUsedAsIs() throws Exception {
        FreeStyleBuild build = buildWithPattern("literal", "wanted.xml", "other");
        assertEquals(List.of("Wanted"), sectionNames(build));
    }

    @Test
    void expandedPatternCannotLeaveTheArchivedArtifacts() throws Exception {
        FreeStyleBuild build = buildWithPattern("escape", "${REPORT}.xml", "../outside");
        assertTrue(new File(build.getRootDir(), "outside.xml").isFile());
        assertEquals(List.of(), sectionNames(build));
        assertTrue(
                build.getAction(SummaryReportBuildAction.class).getFileError().isEmpty());
    }

    @Test
    void reportCanBeHiddenFromProjectPage() throws Exception {
        FreeStyleBuild build = buildWithReport(
                "hidden", "<section name=\"OnlyOnBuildPage\"><field name=\"f\" value=\"v\"/></section>", false);
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            assertTrue(wc.getPage(build).asNormalizedText().contains("OnlyOnBuildPage"));
            assertFalse(wc.getPage(build.getParent()).asNormalizedText().contains("OnlyOnBuildPage"));
        }
    }

    private static final String API_REPORT = "<section name=\"ApiSection\" fontcolor=\"#111111\">"
            + "<field name=\"Status\" value=\"passed\" status=\"failure\" href=\"artifact/log.txt\""
            + " titlecolor=\"#222222\" detailcolor=\"#333333\">details</field>"
            + "<field name=\"Unsafe\" value=\"link\" href=\"javascript:alert(1)\"/>"
            + "<table sorttable=\"yes\"><tr><td value=\"Module\"/><td value=\"Tests\"/></tr>"
            + "<tr><td value=\"core\" title=\"all passed\" status=\"failure\" bgcolor=\"#444444\""
            + " fontcolor=\"#555555\" fontattribute=\"bold\" align=\"center\" width=\"200\"/>"
            + "<td value=\"412\"/></tr></table>"
            + "<tabs><tab name=\"Tab1\"><field name=\"InTab\" value=\"t\"/></tab></tabs>"
            + "<accordion name=\"Acc1\" open=\"yes\"><field name=\"InAccordion\" value=\"a\"/></accordion>"
            + "</section>";

    private static JSONObject summaryAction(JSONObject build) {
        for (Object action : build.getJSONArray("actions")) {
            JSONObject a = (JSONObject) action;
            if (SummaryReportBuildAction.class.getName().equals(a.optString("_class"))) {
                return a;
            }
        }
        throw new AssertionError("no summary action in " + build);
    }

    @Test
    void reportIsExportedInRestApi() throws Exception {
        FreeStyleBuild build = buildWithReport("api", API_REPORT, true);

        // the report is in the build's api/json from depth 1
        assertFalse(summaryAction(j.getJSON(build.getUrl() + "api/json").getJSONObject())
                .has("report"));
        JSONObject report = summaryAction(
                        j.getJSON(build.getUrl() + "api/json?depth=1").getJSONObject())
                .getJSONObject("report");

        JSONObject section = report.getJSONArray("sections").getJSONObject(0);
        assertEquals("ApiSection", section.getString("name"));
        JSONArray content = section.getJSONArray("content");

        JSONObject field = content.getJSONObject(0);
        assertEquals(Field.class.getName(), field.getString("_class"));
        assertEquals("field", field.getString("type"));
        assertEquals("Status", field.getString("name"));
        assertEquals("passed", field.getString("value"));
        assertEquals("artifact/log.txt", field.getString("href"));
        assertEquals("details", field.getString("text"));
        // an unsafe link is left out, as on the build page
        assertTrue(content.getJSONObject(1).getJSONObject("href").isNullObject());

        JSONObject table = content.getJSONObject(2);
        assertEquals("table", table.getString("type"));
        assertTrue(table.getBoolean("header"));
        JSONObject cell = table.getJSONArray("rows")
                .getJSONObject(1)
                .getJSONArray("cells")
                .getJSONObject(0);
        assertEquals("core", cell.getString("value"));
        assertEquals("all passed", cell.getString("title"));

        assertEquals("tabs", content.getJSONObject(3).getString("type"));
        JSONObject tab = content.getJSONObject(3).getJSONArray("tabs").getJSONObject(0);
        assertEquals("Tab1", tab.getString("name"));
        assertEquals("InTab", tab.getJSONArray("content").getJSONObject(0).getString("name"));

        JSONObject accordion = content.getJSONObject(4);
        assertEquals("accordion", accordion.getString("type"));
        assertEquals("Acc1", accordion.getString("name"));
        assertEquals(
                "InAccordion",
                accordion.getJSONArray("content").getJSONObject(0).getString("name"));

        // styling and the status are not exported
        String exported = report.toString();
        for (String styling : List.of(
                "#", "color", "bold", "center", "width", "sorttable", "status", "failure", "open", "javascript")) {
            assertFalse(exported.contains(styling), styling + " in " + exported);
        }

        // a job's api/json?depth=1 does not hold the reports of its builds, depth=2 does
        assertFalse(j.getJSON(build.getParent().getUrl() + "api/json?depth=1")
                .getContentAsString()
                .contains("ApiSection"));
        assertTrue(j.getJSON(build.getParent().getUrl() + "api/json?depth=2")
                .getContentAsString()
                .contains("ApiSection"));

        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            XmlPage xml = wc.goToXml(build.getUrl() + "api/xml?depth=1");
            j.assertXPathValue(xml, "//report/section/name", "ApiSection");
            j.assertXPathValue(xml, "//report/section/content[1]/name", "Status");
            j.assertXPathValue(xml, "//report/section/content[1]/value", "passed");
            j.assertXPathValue(xml, "//report/section/content[3]/row[2]/cell[1]/value", "core");
            assertFalse(xml.getWebResponse().getContentAsString().contains("#444444"));
        }
    }
}

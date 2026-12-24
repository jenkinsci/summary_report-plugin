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
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.model.FreeStyleBuild;
import hudson.model.FreeStyleProject;
import hudson.plugins.summary_report.report.Section;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;
import org.jvnet.hudson.test.recipes.LocalData;

/**
 * Jobs and builds saved while the classes were still called {@code ACIPlugin*} keep loading.
 */
@WithJenkins
class SummaryReportCompatibilityTest {

    /**
     * The job and build 1 were saved by the plugin before the rename. Build 2 has the layout of the versions
     * that kept the parsed report and its errors in {@code build.xml}.
     */
    @Test
    @LocalData
    void oldClassNamesAreLoaded(JenkinsRule j) throws Exception {
        FreeStyleProject project = j.jenkins.getItemByFullName("old-names", FreeStyleProject.class);
        assertNotNull(project, "job was not loaded");

        SummaryReportPublisher publisher = project.getPublishersList().get(SummaryReportPublisher.class);
        assertNotNull(publisher, "publisher saved as ACIPluginPublisher was not loaded");
        assertEquals("*.xml", publisher.getName());
        assertFalse(publisher.isShownOnProjectPage());
        assertFalse(publisher.isAllowEmpty());
        assertEquals(SummaryReportPublisher.ErrorBehavior.unstable, publisher.getFailOnError());

        FreeStyleBuild build = project.getBuildByNumber(1);
        assertNotNull(build, "build 1 was not loaded");
        SummaryReportBuildAction action = build.getAction(SummaryReportBuildAction.class);
        assertNotNull(action, "action saved as ACIPluginBuildAction was not loaded");
        assertEquals(Boolean.FALSE, action.getShownOnProjectPage());
        List<Section> sections = action.getReport().getSection();
        assertEquals(1, sections.size());
        assertEquals("Session1", sections.get(0).getSectionName());
        assertEquals(1, action.getFileError().size());
        assertEquals("broken.xml", action.getFileError().get(0).getFileName());

        FreeStyleBuild olderBuild = project.getBuildByNumber(2);
        assertNotNull(olderBuild, "build 2 was not loaded");
        SummaryReportBuildAction olderAction = olderBuild.getAction(SummaryReportBuildAction.class);
        assertNotNull(olderAction, "action with a stored report was not loaded");
        assertTrue(olderAction.getReport().getSection().isEmpty());
        assertEquals(1, olderAction.getFileError().size());
        assertEquals("broken.xml", olderAction.getFileError().get(0).getFileName());
        assertEquals(
                "Cause : old parse error", olderAction.getFileError().get(0).getMessage());

        // Saving again writes the new names.
        project.save();
        String config = Files.readString(project.getConfigFile().getFile().toPath());
        assertTrue(config.contains("<hudson.plugins.summary__report.SummaryReportPublisher>"), config);
        assertFalse(config.contains("ACIPlugin"), config);
        olderBuild.save();
        String buildXml = Files.readString(olderBuild.getRootDir().toPath().resolve("build.xml"));
        assertTrue(buildXml.contains("<hudson.plugins.summary__report.SummaryReportBuildAction>"), buildXml);
        assertFalse(buildXml.contains("ACIPlugin"), buildXml);
    }
}

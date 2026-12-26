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

import hudson.AbortException;
import hudson.EnvVars;
import hudson.FilePath;
import hudson.Launcher;
import hudson.model.AbstractProject;
import hudson.model.Action;
import hudson.model.Result;
import hudson.model.Run;
import hudson.model.TaskListener;
import hudson.tasks.BuildStepMonitor;
import hudson.tasks.Recorder;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import jenkins.tasks.SimpleBuildStep;
import org.apache.tools.ant.Project;
import org.apache.tools.ant.types.FileSet;
import org.jvnet.localizer.Localizable;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;

/**
 * SummaryReportPublisher Is the main class for
 * publishing data over build and project page.
 */
@SuppressWarnings("unchecked")
public class SummaryReportPublisher extends Recorder implements SimpleBuildStep {

    /* The list name of the files to parse */
    private String name;

    /**
     * Whether the reports are shown on the project page or not.
     * By default, the reports are shown on the project page as
     * well as on the results page. When the reports are very long
     * the user can chose to display them only on the results page.
     */
    private boolean shownOnProjectPage = true;

    // Jobs saved before these options existed have neither field.
    private Boolean allowEmpty;
    private ErrorBehavior failOnError;

    public enum ErrorBehavior {
        none(Messages._SummaryReportPublisher_ErrorBehavior_None()),
        unstable(Messages._SummaryReportPublisher_ErrorBehavior_Unstable()),
        failure(Messages._SummaryReportPublisher_ErrorBehavior_Failure());

        private final Localizable displayName;

        ErrorBehavior(Localizable displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName.toString();
        }
    }

    public boolean isAllowEmpty() {
        return !Boolean.FALSE.equals(allowEmpty);
    }

    @DataBoundSetter
    public void setAllowEmpty(boolean allowEmpty) {
        this.allowEmpty = allowEmpty;
    }

    public ErrorBehavior getFailOnError() {
        return failOnError == null ? ErrorBehavior.none : failOnError;
    }

    @DataBoundSetter
    public void setFailOnError(ErrorBehavior failOnError) {
        this.failOnError = failOnError;
    }

    /**
     * Create the publisher.
     * @param name
     * 		Comma separated Ant patterns of the report files, relative to the archived artifacts
     */
    @DataBoundConstructor
    public SummaryReportPublisher(final String name) {
        this.name = name;
    }

    /**
     * Create the publisher.
     * @param name
     * 		Comma separated Ant patterns of the report files, relative to the archived artifacts
     * @param shownOnProjectPage
     * 		Whether or not to display the report on the Project page
     */
    public SummaryReportPublisher(final String name, final boolean shownOnProjectPage) {
        this.name = name;
        this.shownOnProjectPage = shownOnProjectPage;
    }

    /**
     * Set whether to display the report on the Project page (default {@code true}).
     * @param shownOnProjectPage
     * 		Whether or not to display the report on the Project page
     */
    @DataBoundSetter
    public void setShownOnProjectPage(final boolean shownOnProjectPage) {
        this.shownOnProjectPage = shownOnProjectPage;
    }

    /**
     * Get the name of the publisher.
     * @return string
     * 		The name of the published report
     */
    public String getName() {
        return name;
    }

    /**
     * Get whether or not to display the report on the Project page.
     * @return boolean
     *      Whether or not to display the report on the Project page
     */
    public boolean isShownOnProjectPage() {
        return shownOnProjectPage;
    }

    /**
     * Get the action associated to the publisher.
     * @param project
     * 		Project on which to apply publication
     */
    @Override
    public Action getProjectAction(final AbstractProject<?, ?> project) {
        return new SummaryReportProjectAction(project);
    }

    /**
     * Perform the publication.
     * @param build
     * 		Build on which to apply publication
     * @param workspacePath
     *      Unused
     * @param env
     *      Environment of the build, used to expand variables such as <code>${VAR}</code> in the pattern
     * @param launcher
     * 		Unused
     * @param listener
     * 		Unused
     * @throws IOException
     * 		In case of file IO mismatch
     * @throws InterruptedException
     * 		In case of interuption
     */
    @Override
    public void perform(
            final Run<?, ?> build,
            final FilePath workspacePath,
            final EnvVars env,
            final Launcher launcher,
            final TaskListener listener)
            throws InterruptedException, IOException {

        // The configured pattern is kept as entered; variables are only expanded for this build.
        String pattern = env.expand(name);

        /**
         * Define if we must parse multiple file by searching for ','
         * in the name var.
         */
        String[] files = pattern.split(",");

        ArrayList<String> filesToParse = new ArrayList<String>();
        for (int i = 0; i < files.length; i++) {
            FileSet fileSet = new FileSet();
            File workspace = build.getArtifactsDir();
            fileSet.setDir(workspace);
            fileSet.setIncludes(files[i].trim());
            Project antProject = new Project();
            fileSet.setProject(antProject);
            String[] tmpFiles;
            try {
                tmpFiles = fileSet.getDirectoryScanner(antProject).getIncludedFiles();
            } catch (Exception ex) {
                listener.getLogger().println(ex.toString());
                throw new AbortException(ex.getMessage());
            }
            for (int j = 0; j < tmpFiles.length; j++) {
                filesToParse.add(tmpFiles[j]);
            }
        }

        if (filesToParse.isEmpty()) {
            listener.getLogger().println(Messages.SummaryReportPublisher_NoMatchingArtifact(pattern));
            if (!isAllowEmpty()) {
                build.setResult(Result.FAILURE);
            }
        }

        // One summary per build: later calls (e.g. other Pipeline stages) append to it.
        // Only the lookup/creation is locked, on this build, so unrelated builds never wait.
        SummaryReportBuildAction buildAction;
        synchronized (build) {
            buildAction = build.getAction(SummaryReportBuildAction.class);
            if (buildAction == null) {
                buildAction = new SummaryReportBuildAction(build, new ArrayList<String>());
                build.addAction(buildAction);
            }
        }
        // Parallel Pipeline calls share this action. Count only errors from this publication.
        List<String> skippedFiles;
        boolean parseFailed;
        synchronized (buildAction) {
            int previousErrors = buildAction.getParseErrorCount();
            skippedFiles = buildAction.addFiles(filesToParse);
            parseFailed = buildAction.getParseErrorCount() > previousErrors;
        }
        for (String skipped : skippedFiles) {
            listener.getLogger().println(Messages.SummaryReportPublisher_SkippingDuplicateReport(skipped));
        }
        buildAction.setShownOnProjectPage(shownOnProjectPage);
        if (parseFailed && getFailOnError() != ErrorBehavior.none) {
            Result result = getFailOnError() == ErrorBehavior.failure ? Result.FAILURE : Result.UNSTABLE;
            listener.getLogger().println(Messages.SummaryReportPublisher_ReportParsingFailed(result));
            build.setResult(result);
        }
    }

    /**
     * Method that returns the status of the service required.
     */
    public BuildStepMonitor getRequiredMonitorService() {
        return BuildStepMonitor.NONE;
    }
}

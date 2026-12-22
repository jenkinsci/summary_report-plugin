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

import edu.umd.cs.findbugs.annotations.CheckForNull;
import hudson.model.AbstractProject;
import hudson.model.Action;
import hudson.model.Job;
import hudson.model.Run;
import hudson.plugins.summary_report.report.Report;
import java.util.ArrayList;

/**
 * Action to perform at project page: shows the summary of the last completed build that has one.
 */
public class ACIPluginProjectAction implements Action {

    /**
     * Name of the URL where results are available.
     */
    public static final String URL_NAME = "aciResult";

    /**
     * How many completed builds are inspected, newest first, to find one with a summary.
     * Bounded so that job pages stay fast for jobs with a long history.
     */
    static final int MAX_BUILDS_TO_INSPECT = 25;

    private final transient Job<?, ?> project;

    /**
     * Assign project.
     *
     * @param project
     * 		Assign the current project
     */
    public ACIPluginProjectAction(final Job<?, ?> project) {
        this.project = project;
    }

    /**
     * Assign project.
     *
     * @param project
     * 		Assign the current project
     */
    public ACIPluginProjectAction(final AbstractProject<?, ?> project) {
        this((Job<?, ?>) project);
    }

    /**
     * Not shown in the side panel.
     *
     * @return null
     */
    public String getIconFileName() {
        return null;
    }

    /**
     * Not shown in the side panel.
     *
     * @return null
     */
    public String getDisplayName() {
        return null;
    }

    /**
     * Not shown in the side panel.
     *
     * @return null
     */
    public String getUrlName() {
        return null;
    }

    /**
     * Returns the last completed build that has a summary.
     *
     * @return the build, or {@code null} if there is no such build
     */
    @CheckForNull
    public Run<?, ?> getLastFinishedBuild() {
        return findLastFinishedBuild(project);
    }

    @CheckForNull
    static Run<?, ?> findLastFinishedBuild(Job<?, ?> job) {
        Run<?, ?> run = job.getLastCompletedBuild();
        for (int i = 0; run != null && i < MAX_BUILDS_TO_INSPECT; i++) {
            if (!run.isBuilding() && run.getAction(ACIPluginBuildAction.class) != null) {
                return run;
            }
            run = run.getPreviousCompletedBuild();
        }
        return null;
    }

    @CheckForNull
    private ACIPluginBuildAction getLastBuildAction() {
        Run<?, ?> build = getLastFinishedBuild();
        return build == null ? null : build.getAction(ACIPluginBuildAction.class);
    }

    /**
     * This method get the report of the last finished build.
     *
     * @return report
     * 		The last Report
     */
    @CheckForNull
    public Report getReport() {
        ACIPluginBuildAction resultAction = getLastBuildAction();
        return resultAction == null ? null : resultAction.getReport();
    }

    /**
     * This method get the files error of the last finished build.
     *
     * @return fileerror
     * 		The last FileError
     */
    @CheckForNull
    public ArrayList<ACIPluginBuildAction.FileError> getFileError() {
        ACIPluginBuildAction resultAction = getLastBuildAction();
        return resultAction == null ? null : resultAction.getFileError();
    }

    /**
     * Full name of the job, used to keep remembered UI state apart between jobs.
     *
     * @return the full name, including folders
     */
    public String getJobFullName() {
        return project.getFullName();
    }

    /**
     * This method return the name of the project.
     *
     * @return name
     * 		The project name
     */
    public String getProjectName() {
        String str = project.getName();
        str = str.replace(".", "dot");
        return str;
    }

    /**
     * Whether to display the report on the project page.
     * Freestyle jobs follow the publisher configuration; Pipeline jobs, which have no publisher
     * configuration, follow the setting of the last publish call of the build.
     *
     * @return shownOnProjectPage
     */
    public boolean isShownOnProjectPage() {
        if (project instanceof AbstractProject) {
            ACIPluginPublisher publisher =
                    ((AbstractProject<?, ?>) project).getPublishersList().get(ACIPluginPublisher.class);
            if (publisher != null) {
                return publisher.isShownOnProjectPage();
            }
        }
        ACIPluginBuildAction action = getLastBuildAction();
        if (action == null) {
            return false;
        }
        Boolean shown = action.getShownOnProjectPage();
        return shown == null || shown;
    }
}
